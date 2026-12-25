package dev.hfw.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.UserHandle
import android.provider.Settings
import dev.hfw.Identity
import dev.hfw.data.DurableFiles
import dev.hfw.state.IconColors
import dev.hfw.state.LayeredIcon
import dev.hfw.state.Limits
import dev.hfw.state.Overlay
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * system_server only. Custom icons are FabricatedOverlays (runtime resource overlays) on the target app's launcher
 * icon resource, so every process that loads that resource - launcher, Settings, apps that list installed apps -
 * sees the new icon without being in the module's scope and without any client-side hook.
 *
 * Android 14+ only (FabricatedOverlay values from file descriptors). All platform classes are reached by reflection.
 * The ledger (which overlay is registered at which revision) lives in [StateStore], not here.
 */
internal class IconOverlays {
    class Outcome(val status: Int, val rev: Long, val enabledUsers: Set<Int> = emptySet())

    data class ProbeReport(
        val state: String,
        val cause: String,
        val ts: Long,
        val boot: Int,
        val enforcing: Boolean,
        val detail: String,
        val markerPresent: Boolean = false,
        val markerVersion: Int = 0,
    )

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 34

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        val LAYER_TAGS = listOf("fg", "bg", "mono", "fgc", "fgf")
    }

    /** idmap2d died on our file descriptor (SELinux). Reset per round with [beginRound]; every package would fail alike. */
    @Volatile
    var blocked = false
        private set

    /** Sticky result of the last real overlay attempt: 0 = never tried, 1 = registered fine, 2 = blocked by SELinux. Not reset per round. */
    @Volatile
    var lastResult = 0
        private set

    fun beginRound() {
        blocked = false
    }

    /** Migrated (package, user scope) pairs whose legacy overlay could not be removed yet. */
    private val legacyLeftovers = ConcurrentHashMap.newKeySet<Pair<String, Int?>>()

    val hasLegacyLeftovers: Boolean get() = legacyLeftovers.isNotEmpty()

    /** Tries the failed legacy removals again; what fails once more stays queued. */
    fun removeLegacyLeftovers(ctx: Context) {
        val a = api ?: return
        val om = overlayManager(ctx) ?: return
        val identity = Binder.clearCallingIdentity()
        try {
            for ((pkg, scopedUserId) in legacyLeftovers.toList()) removeMigratedLegacy(ctx, a, om, pkg, scopedUserId)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    /**
     * Removes the legacy overlay of an already migrated package, for a failed removal that a restart made us forget.
     * Does nothing unless the current name is active for all [users]: the others still see the legacy overlay.
     */
    fun removeForgottenLegacy(ctx: Context, pkg: String, users: List<UserHandle>, scopedUserId: Int? = null) {
        if (!OverlayNames.hasSeparateLegacy(pkg)) return
        val a = api ?: return
        val om = overlayManager(ctx) ?: return
        val identity = Binder.clearCallingIdentity()
        try {
            if (users.any { enabledByName(a, om, overlayName(pkg, scopedUserId), it) != true }) return
            if (!removeMigratedLegacy(ctx, a, om, pkg, scopedUserId)) legacyLeftovers.add(pkg to scopedUserId)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    private fun iconDir() = File(StateStore.dir, "icons")

    private class Api(
        val builderCtor: java.lang.reflect.Constructor<*>,
        val setValue: java.lang.reflect.Method,
        val build: java.lang.reflect.Method,
        val getIdentifier: java.lang.reflect.Method,
        val idCtor: java.lang.reflect.Constructor<*>,
        val txBuilderCtor: java.lang.reflect.Constructor<*>,
        val txRegister: java.lang.reflect.Method,
        val txUnregister: java.lang.reflect.Method,
        val txSetEnabled: java.lang.reflect.Method,
        val txBuild: java.lang.reflect.Method,
        val commit: java.lang.reflect.Method,
        val getInfo: java.lang.reflect.Method?,
        val setColor: java.lang.reflect.Method?,
        val isEnabled: java.lang.reflect.Method?,
    )

    private val api: Api? by lazy {
        runCatching {
            val fo = Class.forName("android.content.om.FabricatedOverlay")
            val fb = Class.forName("android.content.om.FabricatedOverlay\$Builder")
            val id = Class.forName("android.content.om.OverlayIdentifier")
            val tx = Class.forName("android.content.om.OverlayManagerTransaction")
            val tb = Class.forName("android.content.om.OverlayManagerTransaction\$Builder")
            val om = Class.forName("android.content.om.OverlayManager")
            val info = runCatching { Class.forName("android.content.om.OverlayInfo") }.getOrNull()
            Api(
                builderCtor = fb.getConstructor(String::class.java, String::class.java, String::class.java),
                setValue = fb.getMethod("setResourceValue", String::class.java, ParcelFileDescriptor::class.java, String::class.java),
                build = fb.getMethod("build"),
                getIdentifier = fo.getMethod("getIdentifier"),
                idCtor = id.getConstructor(String::class.java, String::class.java),
                txBuilderCtor = tb.getConstructor(),
                txRegister = tb.getMethod("registerFabricatedOverlay", fo),
                txUnregister = tb.getMethod("unregisterFabricatedOverlay", id),
                txSetEnabled = tb.getMethod("setEnabled", id, java.lang.Boolean.TYPE, Integer.TYPE),
                txBuild = tb.getMethod("build"),
                commit = om.getMethod("commit", tx),
                setColor = runCatching { fb.getMethod("setResourceValue", String::class.java, Integer.TYPE, Integer.TYPE, String::class.java) }.getOrNull(),
                getInfo = info?.let { runCatching { om.getMethod("getOverlayInfo", id, UserHandle::class.java) }.getOrNull() },
                isEnabled = info?.let { runCatching { it.getMethod("isEnabled") }.getOrNull() },
            )
        }.onFailure { HealthLog.event("overlay API not available on this Android version", it) }.getOrNull()
    }

    /** The name of the overlay registered for [pkg] (per-profile when [scopedUserId] is set). See [OverlayNames]. */
    internal fun overlayName(pkg: String, scopedUserId: Int? = null) = OverlayNames.current(pkg, scopedUserId)

    private fun iconFileName(pkg: String, scopedUserId: Int? = null) =
        if (scopedUserId != null) "${scopedUserId}_$pkg.png" else "$pkg.png"

    /** `<icon file>.fg.png` etc.: the layers of an adaptive custom icon sit next to the flat file. */
    private fun layerFileName(pkg: String, scopedUserId: Int?, tag: String) = iconFileName(pkg, scopedUserId).removeSuffix(".png") + ".$tag.png"

    private fun deleteLayerFiles(pkg: String, scopedUserId: Int?) {
        for (tag in LAYER_TAGS) runCatching { File(iconDir(), layerFileName(pkg, scopedUserId, tag)).delete() }
    }

    /** One resource to override: a file (drawable / mipmap) or a plain colour. */
    private class Entry(val resource: String, val file: File?, val color: Int?)

    private fun overlayManager(ctx: Context): Any? = ctx.getSystemService("overlay")

    /**
     * Returns `true` if the overlay is enabled, `false` if it is confirmed disabled or absent,
     * or `null` when the lookup itself fails (reflection error, service unreachable).
     * A not yet migrated overlay under the legacy name counts, because it is what the user sees.
     */
    fun isEnabled(ctx: Context, pkg: String, user: UserHandle, scopedUserId: Int? = null): Boolean? {
        val a = api ?: return null
        val om = overlayManager(ctx) ?: return null
        if (a.getInfo == null || a.isEnabled == null) return null
        val current = enabledByName(a, om, overlayName(pkg, scopedUserId), user)
        if (current != false || !OverlayNames.hasSeparateLegacy(pkg)) return current
        val legacy = lookupLegacy(a, om, pkg, user, scopedUserId)
        return when (legacy.owner) {
            Owner.NONE -> false
            Owner.THIS -> runCatching { a.isEnabled.invoke(legacy.info) as Boolean }.getOrNull()
            Owner.UNKNOWN -> null
        }
    }

    private fun enabledByName(a: Api, om: Any, name: String, user: UserHandle): Boolean? {
        val gi = a.getInfo ?: return null
        val en = a.isEnabled ?: return null
        return runCatching {
            val id = a.idCtor.newInstance("android", name)
            val info = gi.invoke(om, id, user) ?: return false // absent → confirmed not enabled
            en.invoke(info) as Boolean
        }.getOrNull() // null on exception → unknown
    }

    /** NONE: no legacy overlay, or it belongs to the dotted sibling. UNKNOWN: it must be left alone. */
    private enum class Owner { NONE, THIS, UNKNOWN }

    private class Legacy(val owner: Owner, val info: Any? = null)

    /** Who owns the overlay registered under the legacy name of [pkg]. Only for packages with a separate legacy name. */
    private fun lookupLegacy(a: Api, om: Any, pkg: String, user: UserHandle, scopedUserId: Int?): Legacy = runCatching {
        val gi = a.getInfo ?: throw IllegalStateException("overlay lookup not available")
        val id = a.idCtor.newInstance("android", OverlayNames.legacy(pkg, scopedUserId))
        val info = gi.invoke(om, id, user) ?: return Legacy(Owner.NONE)
        val target = runCatching { info.javaClass.getMethod("getTargetPackageName").invoke(info) as String }
            .getOrElse { info.javaClass.getField("targetPackageName").get(info) as String }
        if (target == pkg) Legacy(Owner.THIS, info) else Legacy(Owner.NONE)
    }.getOrElse {
        HealthLog.event("$pkg: owner of the legacy overlay unknown, leaving it alone: ${root(it)}")
        Legacy(Owner.UNKNOWN)
    }

    /**
     * [removeLegacy] after a migration. A global overlay is unregistered for every user at once, so it stays while any
     * user still sees it, also one that was missing from the targets because looking up the app failed.
     */
    private fun removeMigratedLegacy(ctx: Context, a: Api, om: Any, pkg: String, scopedUserId: Int?): Boolean {
        if (!OverlayNames.hasSeparateLegacy(pkg)) return true
        if (scopedUserId == null) {
            val users = allUsers(ctx) ?: return false
            val inUse = users.any { user ->
                val legacy = lookupLegacy(a, om, pkg, user, null)
                val enabled = when (legacy.owner) {
                    Owner.NONE -> false
                    Owner.THIS -> runCatching { a.isEnabled?.invoke(legacy.info) as? Boolean }.getOrNull()
                    Owner.UNKNOWN -> null
                }
                OverlayNames.legacyInUse(enabled, enabledByName(a, om, overlayName(pkg), user))
            }
            if (inUse) return false
        }
        return removeLegacy(a, om, pkg, scopedUserId)
    }

    private fun allUsers(ctx: Context): List<UserHandle>? = runCatching {
        val be = Runtime.be()
        val um = ctx.getSystemService(Context.USER_SERVICE)!!
        (be.callMethod(um, "getUsers") as List<*>).map { UserHandle.getUserHandleForUid(be.getIntField(it!!, "id") * 100_000) }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** Unregisters the legacy-named overlay if it is this package's. False when it may still be registered for [pkg]. */
    private fun removeLegacy(a: Api, om: Any, pkg: String, scopedUserId: Int?): Boolean {
        if (!OverlayNames.hasSeparateLegacy(pkg)) return true
        val user = if (scopedUserId != null) UserHandle.getUserHandleForUid(scopedUserId * 100_000) else android.os.Process.myUserHandle()
        val removed = when (lookupLegacy(a, om, pkg, user, scopedUserId).owner) {
            Owner.NONE -> true
            Owner.UNKNOWN -> false
            Owner.THIS -> runCatching { unregister(a, om, OverlayNames.legacy(pkg, scopedUserId)) }
                .onFailure { HealthLog.event("removing legacy overlay of $pkg failed: ${root(it)}") }
                .isSuccess
        }
        if (removed) legacyLeftovers.remove(pkg to scopedUserId)
        return removed
    }

    private fun unregister(a: Api, om: Any, ovName: String) {
        val id = a.idCtor.newInstance("android", ovName)
        val tx = a.txBuilderCtor.newInstance()
        a.txUnregister.invoke(tx, id)
        a.commit.invoke(om, a.txBuild.invoke(tx))
    }

    /** Builds (or rebuilds) the overlay for [pkg] from the icon the manager provides. Must run off the binder thread. */
    fun apply(ctx: Context, pkg: String, users: List<UserHandle>, scopedUserId: Int? = null): Outcome {
        if (!supported) return Outcome(Overlay.UNSUPPORTED, 0L)
        val a = api ?: return Outcome(Overlay.UNSUPPORTED, 0L)
        if (blocked) return Outcome(Overlay.BLOCKED, 0L)
        if (StateStore.wiped) return Outcome(Overlay.FAILED, 0L) // the module was removed: never write into its directory again
        val identity = Binder.clearCallingIdentity()
        try {
            val om = overlayManager(ctx) ?: run {
                HealthLog.event("overlay service not available")
                return Outcome(Overlay.FAILED, 0L)
            }
            val fetchArg = if (scopedUserId != null) "$scopedUserId:$pkg" else pkg
            val (png, rev) = fetchIcon(ctx, fetchArg, pkg) ?: return Outcome(Overlay.FAILED, 0L)
            if (pkg == Identity.PACKAGE) {
                IconColors.decode(png)?.let { return applyOwnColors(ctx, a, om, users, scopedUserId, it, rev) }
            }
            val targets = runCatching { iconTargets(ctx, pkg, users) }
                .onFailure { HealthLog.event("$pkg: icon resource lookup failed", it) }.getOrNull()
                ?.takeIf { it.ids.isNotEmpty() } ?: return Outcome(Overlay.FAILED, 0L)
            val dir = iconDir()
            dir.mkdirs()
            dir.setExecutable(true, false)
            val file = File(dir, iconFileName(pkg, scopedUserId))
            DurableFiles.writeAtomically(file.path, png, worldReadable = true)

            val layers = LayeredIcon.read(png)
            val layerFiles = HashMap<String, File>()
            if (layers != null) {
                for ((tag, bytes) in listOf("fg" to layers.fg, "bg" to layers.bg, "mono" to layers.mono)) {
                    if (bytes == null) continue
                    val f = File(dir, layerFileName(pkg, scopedUserId, tag))
                    DurableFiles.writeAtomically(f.path, bytes, worldReadable = true)
                    layerFiles[tag] = f
                }
            }
            for (tag in LAYER_TAGS) if (tag !in layerFiles) runCatching { File(dir, layerFileName(pkg, scopedUserId, tag)).delete() }
            val composedFg = File(dir, layerFileName(pkg, scopedUserId, "fgc"))
            val insetFlat = File(dir, layerFileName(pkg, scopedUserId, "fgf"))
            val (entries, how) = buildPlan(pkg, targets, file, layers, layerFiles, a.setColor != null, composedFg, insetFlat)
            if (entries.isEmpty()) return Outcome(Overlay.FAILED, 0L)

            val sdk = Build.VERSION.SDK_INT
            // every density with the current SDK qualifier: beats whatever variant the app ships (mdpi..xxxhdpi, anydpi-v26)
            val full = listOf("ldpi", "mdpi", "tvdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi", "anydpi", "nodpi").map { "$it-v$sdk" }
            val ovName = overlayName(pkg, scopedUserId)

            var id: Any?
            try {
                id = register(a, om, pkg, ovName, entries, full)
            } catch (t: Throwable) {
                HealthLog.event("overlay register failed for $pkg (${full.size} configs): ${root(t)}")
                if (root(t).contains("DeadObject")) {
                    // idmap2d is killed on the fd by SELinux; every package would fail the same way
                    blocked = true
                    lastResult = 2
                    HealthLog.event("SELinux blocks icon overlays: install the ${Identity.APP_NAME} SELinux module")
                    return Outcome(Overlay.BLOCKED, 0L)
                }
                try {
                    id = register(a, om, pkg, ovName, entries, listOf(null))
                    HealthLog.event("overlay for $pkg works with a single unqualified entry only")
                } catch (t2: Throwable) {
                    HealthLog.event("overlay register failed for $pkg even with one entry: ${root(t2)}")
                    if (root(t2).contains("DeadObject")) {
                        // same SELinux block as above, just seen on the fallback attempt
                        blocked = true
                        lastResult = 2
                        HealthLog.event("SELinux blocks icon overlays: install the ${Identity.APP_NAME} SELinux module")
                        return Outcome(Overlay.BLOCKED, 0L)
                    }
                    return Outcome(Overlay.FAILED, 0L)
                }
            }
            return enableEverywhere(ctx, a, om, pkg, users, scopedUserId, id, rev, how)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    /** Enables or disables an overlay for one profile without unregistering it for the others. */
    fun setEnabled(ctx: Context, pkg: String, user: UserHandle, scopedUserId: Int?, enabled: Boolean): Boolean {
        if (!supported) return false
        val a = api ?: return false
        val om = overlayManager(ctx) ?: return false
        fun commit(name: String) = runCatching {
            val id = a.idCtor.newInstance("android", name)
            val tx = a.txBuilderCtor.newInstance()
            a.txSetEnabled.invoke(tx, id, enabled, userIdOf(user, Runtime.be()))
            a.commit.invoke(om, a.txBuild.invoke(tx))
        }.onFailure { HealthLog.event("overlay enabled=$enabled failed for $pkg: ${root(it)}") }.isSuccess

        val name = overlayName(pkg, scopedUserId)
        if (!OverlayNames.hasSeparateLegacy(pkg)) return commit(name)
        val legacy = lookupLegacy(a, om, pkg, user, scopedUserId).owner
        // a transaction on an absent overlay fails, so skip the current name while only the legacy overlay exists
        val onlyLegacy = legacy == Owner.THIS && a.getInfo != null &&
            runCatching { a.getInfo.invoke(om, a.idCtor.newInstance("android", name), user) == null }.getOrDefault(false)
        var ok = onlyLegacy || commit(name)
        if (legacy == Owner.THIS) ok = commit(OverlayNames.legacy(pkg, scopedUserId)) && ok
        return ok && legacy != Owner.UNKNOWN
    }

    private fun enableEverywhere(ctx: Context, a: Api, om: Any, pkg: String, users: List<UserHandle>, scopedUserId: Int?, id: Any?, rev: Long, desc: String, recordVerification: Boolean = true): Outcome {
        // the overlay is registered once for everybody; enabling is per user (personal profile, work profile, clones)
        val be = Runtime.be()
        val targets = LinkedHashMap<Int, UserHandle>()
        for (user in users) targets[userIdOf(user, be)] = user
        val enabledUsers = LinkedHashSet<Int>()
        for ((uid, user) in targets) {
            try {
                val tx = a.txBuilderCtor.newInstance()
                a.txSetEnabled.invoke(tx, id, true, uid)
                a.commit.invoke(om, a.txBuild.invoke(tx))
                // the current name only: an enabled legacy overlay must not vouch for the new one
                if (a.getInfo != null && a.isEnabled != null && enabledByName(a, om, overlayName(pkg, scopedUserId), user) != true) {
                    HealthLog.event("overlay not active for $pkg in user $uid (no idmap)")
                } else {
                    enabledUsers.add(uid)
                }
            } catch (t: Throwable) {
                HealthLog.event("overlay enable failed for $pkg in user $uid: ${root(t)}")
            }
        }
        // Users the new overlay did not reach may still see the legacy one, so an earlier queued removal must not run.
        if (enabledUsers.size != targets.size) legacyLeftovers.remove(pkg to scopedUserId)
        if (enabledUsers.isEmpty()) {
            removeOverlay(ctx, pkg, scopedUserId, withLegacy = false) // a legacy overlay keeps working
            return Outcome(Overlay.FAILED, 0L)
        }
        if (recordVerification) lastResult = 1
        if (enabledUsers.size != targets.size) {
            HealthLog.event("icon overlay only enabled for ${enabledUsers.size}/${targets.size} user(s): $pkg")
            return Outcome(Overlay.FAILED, 0L, enabledUsers)
        }
        // migrated; the coordinator retries a failed removal
        if (!removeMigratedLegacy(ctx, a, om, pkg, scopedUserId)) legacyLeftovers.add(pkg to scopedUserId)
        HealthLog.event("icon overlay applied: $pkg -> $desc (rev $rev, ${enabledUsers.size} user(s))")
        return Outcome(Overlay.OK, rev, enabledUsers)
    }

    /** HFW's own launcher icon: only three colour resources are overlaid, so the icon stays a real adaptive icon (no file, no SELinux fd issue). */
    private fun applyOwnColors(ctx: Context, a: Api, om: Any, users: List<UserHandle>, scopedUserId: Int?, argb: IntArray, rev: Long): Outcome {
        val pkg = Identity.PACKAGE
        val setColor = a.setColor ?: run {
            HealthLog.event("colour overlays not available on this Android version")
            return Outcome(Overlay.UNSUPPORTED, 0L)
        }
        val id = try {
            val builder = a.builderCtor.newInstance("android", overlayName(pkg, scopedUserId), pkg)
            val names = arrayOf("hfw_icon_bg", "hfw_icon_outline", "hfw_icon_fill")
            for (i in names.indices) setColor.invoke(builder, "$pkg:color/${names[i]}", 0x1c /* TYPE_INT_COLOR_ARGB8 */, argb[i], null)
            val overlay = a.build.invoke(builder)
            val tx = a.txBuilderCtor.newInstance()
            a.txRegister.invoke(tx, overlay)
            a.commit.invoke(om, a.txBuild.invoke(tx))
            a.getIdentifier.invoke(overlay)
        } catch (t: Throwable) {
            HealthLog.event("colour overlay register failed: ${root(t)}")
            return Outcome(Overlay.FAILED, 0L)
        }
        return enableEverywhere(ctx, a, om, pkg, users, scopedUserId, id, rev, "launcher icon colours", recordVerification = false)
    }

    fun remove(ctx: Context, pkg: String, scopedUserId: Int? = null): Boolean =
        removeOverlay(ctx, pkg, scopedUserId, withLegacy = true)

    private fun removeOverlay(ctx: Context, pkg: String, scopedUserId: Int?, withLegacy: Boolean): Boolean {
        if (!supported) return true
        val a = api ?: return false
        val om = overlayManager(ctx) ?: return false
        val identity = Binder.clearCallingIdentity()
        var removed = false
        try {
            unregister(a, om, overlayName(pkg, scopedUserId))
            removed = !withLegacy || removeLegacy(a, om, pkg, scopedUserId)
            if (removed) HealthLog.event("icon overlay removed: $pkg${if (scopedUserId != null) " (user $scopedUserId)" else ""}")
        } catch (t: Throwable) {
            HealthLog.event("removing overlay of $pkg failed: ${root(t)}")
        } finally {
            if (removed) {
                runCatching { File(iconDir(), iconFileName(pkg, scopedUserId)).delete() }
                deleteLayerFiles(pkg, scopedUserId)
            }
            Binder.restoreCallingIdentity(identity)
        }
        return removed
    }

    private fun fetchIcon(ctx: Context, arg: String, pkg: String): Pair<ByteArray, Long>? {
        val b = try {
            ctx.contentResolver.call(Uri.parse("content://${Identity.PROVIDER_AUTHORITY}"), Identity.PROVIDER_METHOD_ICON, arg, null)
        } catch (t: Throwable) {
            HealthLog.event("$pkg: icon fetch failed", t)
            return null
        }
        val png = b?.getByteArray(Identity.PROVIDER_EXTRA_PNG)
        if (png == null || png.isEmpty() || png.size > Limits.MAX_ICON_BYTES) {
            HealthLog.event("manager returned no usable icon for $pkg")
            return null
        }
        return png to (b.getLong(Identity.PROVIDER_EXTRA_REV, 0L))
    }

    /** [base] is null when the app has no split APKs. */
    private class Targets(val res: Resources, val base: Resources?, val ids: List<Int>) {
        /**
         * The system maps overlays against the base APK only. A resource that exists solely in a split (Play delivers
         * density-specific drawables that way) cannot be replaced; when nothing else can be, the overlay stays off.
         */
        fun inBase(id: Int): Boolean {
            val b = base ?: return true
            return try { b.getResourceName(id); true } catch (_: Resources.NotFoundException) { false }
        }
    }

    /**
     * A copy of [ai] whose resources load without any overlay. With our own overlay enabled, the icon would otherwise resolve
     * to the PNG we put there: it no longer looks adaptive, and re-applying in another style falls back to a flat picture.
     */
    private fun withoutOverlays(ai: android.content.pm.ApplicationInfo, be: HookBackend): android.content.pm.ApplicationInfo {
        val copy = android.content.pm.ApplicationInfo(ai)
        for (field in listOf("resourceDirs", "overlayPaths")) {
            runCatching { be.setObjectField(copy, field, null) }
                .onFailure { HealthLog.event("${ai.packageName}: $field not cleared, icon plan may see overlays", it) }
        }
        return copy
    }

    private fun baseResources(pm: PackageManager, ai: android.content.pm.ApplicationInfo): Resources? {
        if (ai.splitSourceDirs.isNullOrEmpty() && ai.splitPublicSourceDirs.isNullOrEmpty()) return null
        val baseOnly = android.content.pm.ApplicationInfo(ai).apply {
            splitNames = null
            splitSourceDirs = null
            splitPublicSourceDirs = null
        }
        return runCatching { pm.getResourcesForApplication(baseOnly) }
            .onFailure { HealthLog.event("${ai.packageName}: base resources not readable", it) }.getOrNull()
    }

    /**
     * The app's resources and the ids of every icon the launcher can show for [pkg]: the application icon plus
     * the icon of each enabled launcher entry (activities and aliases often declare their own android:icon).
     */
    private fun iconTargets(ctx: Context, pkg: String, users: List<UserHandle>): Targets {
        val pm = ctx.packageManager
        val be = Runtime.be()
        // the app may exist only in the work profile: ask per user instead of assuming user 0
        var ai: android.content.pm.ApplicationInfo? = null
        for (u in users) {
            ai = runCatching { be.callMethod(pm, "getApplicationInfoAsUser", pkg, 0, userIdOf(u, be)) as? android.content.pm.ApplicationInfo }.getOrNull()
            if (ai != null) break
        }
        if (ai == null) ai = pm.getApplicationInfo(pkg, 0)
        val plain = withoutOverlays(ai!!, be)
        val res = pm.getResourcesForApplication(plain)
        val ids = LinkedHashSet<Int>()
        if (ai.icon != 0) ids.add(ai.icon)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val entries = ArrayList<Pair<android.content.pm.ResolveInfo, Int>>()
        for (u in users) {
            val uid = userIdOf(u, be)
            @Suppress("UNCHECKED_CAST")
            val r = runCatching { be.callMethod(pm, "queryIntentActivitiesAsUser", intent, PackageManager.MATCH_DISABLED_COMPONENTS, uid) as? List<android.content.pm.ResolveInfo> }
                .onFailure { HealthLog.event("$pkg: launcher entry lookup failed", it) }.getOrNull()
            r?.forEach { entries.add(it to uid) }
        }
        for ((ri, uid) in entries) {
            val info = ri.activityInfo ?: continue
            if (info.icon == 0) continue
            // ActivityInfo.enabled is only what the manifest declares. An app that lets the user pick its icon switches
            // aliases at runtime, so the entry the launcher really shows is the one the package manager says is enabled.
            if (effectivelyEnabled(pm, be, info, uid)) ids.add(info.icon)
        }
        if (ids.isEmpty()) HealthLog.event("$pkg has no icon resource; nothing to overlay")
        return Targets(res, baseResources(pm, plain), ids.toList())
    }

    /** Enabled state of a launcher entry for [userId]: the runtime override wins, the manifest value only when there is none. */
    private fun effectivelyEnabled(pm: PackageManager, be: HookBackend, info: android.content.pm.ActivityInfo, userId: Int): Boolean {
        val cn = android.content.ComponentName(info.packageName, info.name)
        val state = runCatching { be.callMethod(pm, "getComponentEnabledSetting", cn, userId) as? Int }.getOrNull()
            ?: runCatching { pm.getComponentEnabledSetting(cn) }.getOrNull()
        return when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> info.enabled
        }
    }

    /** Paints the background under the foreground layer into [out]: an opaque foreground that hides whatever the app's own background is. */
    private fun composeFlatLayers(fg: File?, bg: File?, bgColor: Int?, out: File): Boolean {
        if (fg == null) return false
        val fgBmp = BitmapFactory.decodeFile(fg.path) ?: return false
        var bgBmp: Bitmap? = null
        val result = Bitmap.createBitmap(fgBmp.width, fgBmp.height, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(result)
            if (bgColor != null) {
                canvas.drawColor(bgColor)
            } else {
                val loaded = (if (bg != null) BitmapFactory.decodeFile(bg.path) else null) ?: return false
                bgBmp = loaded
                canvas.drawBitmap(loaded, null, Rect(0, 0, result.width, result.height), null)
            }
            canvas.drawBitmap(fgBmp, 0f, 0f, null)
            val bytes = ByteArrayOutputStream()
            result.compress(Bitmap.CompressFormat.PNG, 100, bytes)
            DurableFiles.writeAtomically(out.path, bytes.toByteArray(), worldReadable = true)
            true
        } catch (t: Throwable) {
            HealthLog.event("could not paint the background into the foreground layer: ${root(t)}")
            false
        } finally {
            fgBmp.recycle(); bgBmp?.recycle(); result.recycle()
        }
    }

    /** Paints the flat icon into [out] so that it fills the visible part of an adaptive icon's foreground layer. */
    private fun insetFlatIcon(flat: File, out: File): Boolean {
        val src = BitmapFactory.decodeFile(flat.path) ?: return false
        var result: Bitmap? = null
        return try {
            val box = FlatIconInset.of(src.width, src.height) ?: return false
            val bmp = Bitmap.createBitmap(box.side, box.side, Bitmap.Config.ARGB_8888)
            result = bmp
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            Canvas(bmp).drawBitmap(src, null, Rect(box.left, box.top, box.right, box.bottom), paint)
            val bytes = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bytes)
            DurableFiles.writeAtomically(out.path, bytes.toByteArray(), worldReadable = true)
            true
        } catch (t: Throwable) {
            HealthLog.event("could not fit the icon into the foreground layer: ${root(t)}")
            false
        } finally {
            src.recycle(); result?.recycle()
        }
    }

    private class Slots(val bg: Int, val fg: Int, val mono: Int)

    /**
     * The layer resources of an adaptive icon, read from its `<adaptive-icon>` XML. Null when the icon is not such an XML
     * (a plain PNG). A layer is 0 when the app has none or declares it in a way that cannot be replaced by one file
     * (inline vector, wrapped in an `<inset>`).
     */
    private fun readSlots(res: Resources, id: Int): Slots? {
        val p = try { res.getXml(id) } catch (_: Throwable) { return null }
        try {
            var bg = 0
            var fg = 0
            var mono = 0
            var ev = p.eventType
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    if (p.depth == 1 && p.name != "adaptive-icon") return null
                    if (p.depth == 2) {
                        val ref = p.getAttributeResourceValue(ANDROID_NS, "drawable", 0)
                        when (p.name) {
                            "background" -> bg = ref
                            "foreground" -> fg = ref
                            "monochrome" -> mono = ref
                        }
                    }
                }
                ev = p.next()
            }
            return Slots(bg, fg, mono)
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching { p.close() }
        }
    }

    /**
     * Decides which resources get which file. Plain icons replace the whole icon resource with the flat PNG. Layered icons
     * replace only the layer resources of icons that are adaptive XML, so the app's own mask, insets and shape logic stay;
     * an icon whose layers cannot all be placed falls back to the flat PNG for that icon. Only resources in the base APK can
     * be replaced: when the icon itself is not there, the flat PNG goes into its foreground layer instead.
     */
    private fun buildPlan(
        pkg: String,
        targets: Targets,
        flat: File,
        layers: LayeredIcon.Layers?,
        layerFiles: Map<String, File>,
        canColor: Boolean,
        composedFg: File,
        insetFlat: File,
    ): Pair<List<Entry>, String> {
        val res = targets.res
        val out = LinkedHashMap<String, Entry>()
        val notes = ArrayList<String>()
        fun nameOf(id: Int) = runCatching { res.getResourceName(id) }
            .onFailure { HealthLog.event("$pkg: no name for icon 0x${Integer.toHexString(id)}", it) }.getOrNull()
        fun flatFor(id: Int) {
            val n = nameOf(id) ?: return
            if (!targets.inBase(id)) {
                val fg = readSlots(res, id)?.fg ?: 0
                val fgName = if (fg != 0 && targets.inBase(fg)) nameOf(fg)?.takeIf { it.startsWith("$pkg:") } else null
                if (fgName != null && insetFlatIcon(flat, insetFlat)) {
                    if (fgName !in out) out[fgName] = Entry(fgName, insetFlat, null)
                    notes.add("flat-in-fg($n)")
                    return
                }
                notes.add("not-in-base($n)") // tried anyway: another entry of this plan may still work
            }
            if (n !in out) out[n] = Entry(n, flat, null)
        }
        for (id in targets.ids) {
            if (layers == null) { flatFor(id); continue }
            val slots = readSlots(res, id)
            if (slots == null) {
                // not a layered icon: a flat picture can only come from a foreground; layers alone have nothing to replace
                if (layers.fg == null) { notes.add("skipped(${nameOf(id)}: not layered)"); continue }
                notes.add("flat(${nameOf(id)})"); flatFor(id); continue
            }
            val fgFile = layerFiles["fg"]
            val bgFile = layerFiles["bg"]
            val monoFile = layerFiles["mono"] ?: fgFile // no monochrome of its own: the foreground's silhouette themes fine
            val planned = ArrayList<Entry>()
            var ok = true
            var compose = false
            if (fgFile != null) {
                val n = if (slots.fg != 0 && targets.inBase(slots.fg)) nameOf(slots.fg) else null
                if (n != null) planned.add(Entry(n, fgFile, null)) else ok = false
            }
            if (ok && (bgFile != null || layers.bgColor != null)) {
                val n = if (slots.bg != 0) nameOf(slots.bg) else null
                val isColor = slots.bg != 0 && runCatching { res.getResourceTypeName(slots.bg) == "color" }.getOrDefault(false)
                when {
                    n == null -> ok = false
                    // the app takes its background from another package (e.g. @android:color/black): an overlay on the app
                    // cannot change that, so the background is painted into the foreground layer instead; same when only a split has it
                    !n.startsWith("$pkg:") || !targets.inBase(slots.bg) -> compose = true
                    isColor -> if (layers.bgColor != null && canColor) planned.add(Entry(n, null, layers.bgColor)) else ok = false
                    bgFile != null -> planned.add(Entry(n, bgFile, null))
                    else -> ok = false
                }
            }
            if (ok && compose) {
                val done = composeFlatLayers(fgFile, bgFile, layers.bgColor, composedFg)
                val i = planned.indexOfFirst { it.file == fgFile }
                if (done && i >= 0) {
                    val old = planned[i]
                    planned[i] = Entry(old.resource, composedFg, null)
                    notes.add("bg-in-fg")
                } else ok = false
            }
            if (!ok) {
                if (layers.fg == null) { notes.add("skipped(${nameOf(id)}: layers cannot be placed)"); continue }
                notes.add("flat(${nameOf(id)})")
                flatFor(id)
                continue
            }
            if (slots.mono != 0 && monoFile != null && targets.inBase(slots.mono)) {
                val n = nameOf(slots.mono)
                val isColor = runCatching { res.getResourceTypeName(slots.mono) == "color" }.getOrDefault(false)
                if (n != null && !isColor) {
                    // Many apps point <monochrome> at the very drawable they use as <foreground>. One resource holds one file, so
                    // the foreground (the normal look) wins; the themed icon then uses its shape.
                    val sharedWithFg = slots.fg != 0 && nameOf(slots.fg) == n
                    when {
                        planned.any { it.resource == n } -> notes.add("mono-shared")
                        // only a monochrome file was given and the app uses that drawable for the normal icon too: leave it alone
                        sharedWithFg -> notes.add("mono-shared-skipped")
                        else -> planned.add(Entry(n, monoFile, null))
                    }
                }
            }
            for (e in planned) out[e.resource] = e
            notes.add("layers(${nameOf(id)})")
        }
        return out.values.toList() to out.values.joinToString(" + ") { it.resource } + if (notes.isEmpty()) "" else " [${notes.joinToString(", ")}]"
    }

    /** Builds the overlay from [entries] (one fd per file entry and config) and registers it; returns its OverlayIdentifier. */
    private fun register(a: Api, om: Any, pkg: String, ovName: String, entries: List<Entry>, configs: List<String?>): Any? {
        val fds = ArrayList<ParcelFileDescriptor>()
        try {
            val builder = a.builderCtor.newInstance("android", ovName, pkg)
            for (e in entries) {
                if (e.color != null) {
                    val setColor = a.setColor ?: throw IllegalStateException("colour overlays not available")
                    setColor.invoke(builder, e.resource, 0x1c /* TYPE_INT_COLOR_ARGB8 */, e.color, null)
                    continue
                }
                for (c in configs) {
                    val fd = ParcelFileDescriptor.open(e.file, ParcelFileDescriptor.MODE_READ_ONLY)
                    fds.add(fd)
                    a.setValue.invoke(builder, e.resource, fd, c)
                }
            }
            val overlay = a.build.invoke(builder)
            val tx = a.txBuilderCtor.newInstance()
            a.txRegister.invoke(tx, overlay)
            a.commit.invoke(om, a.txBuild.invoke(tx))
            return a.getIdentifier.invoke(overlay)
        } finally {
            fds.forEach { runCatching { it.close() } }
        }
    }

    /**
     * Checks the SELinux module's boot marker (`/data/system/hfw/sepolicy_ready` vs `/proc/sys/kernel/random/boot_id`)
     * and runs a one-shot file-descriptor FRRO probe against [Identity.PACKAGE]'s `drawable/hfw_probe`.
     */
    fun probe(ctx: Context, userId: Int): ProbeReport {
        val now = System.currentTimeMillis()
        val boot = bootCount(ctx)
        val enforcing = isSELinuxEnforced()
        val (markerPresent, markerVersion) = readModuleMarker()
        if (!supported) return ProbeReport("unknown", "other", now, boot, enforcing, "Android 14+ required", markerPresent, markerVersion)
        val a = api ?: return ProbeReport("failed", "other", now, boot, enforcing, "Overlay API unavailable", markerPresent, markerVersion)
        val om = overlayManager(ctx) ?: return ProbeReport("failed", "other", now, boot, enforcing, "Overlay service unavailable", markerPresent, markerVersion)

        val pkg = Identity.PACKAGE
        val ovName = "hfw_probe"
        val dir = iconDir()
        val file = File(dir, "hfw_probe.png")
        val identity = Binder.clearCallingIdentity()
        try {
            dir.mkdirs()
            dir.setExecutable(true, false)
            val png = probeRedPng()
            DurableFiles.writeAtomically(file.path, png, worldReadable = true)

            val id = register(a, om, pkg, ovName, listOf(Entry("$pkg:drawable/hfw_probe", file, null)), listOf(null))
            val tx = a.txBuilderCtor.newInstance()
            a.txSetEnabled.invoke(tx, id, true, userId)
            a.commit.invoke(om, a.txBuild.invoke(tx))

            val active = if (a.getInfo != null && a.isEnabled != null) {
                val info = a.getInfo.invoke(om, id, UserHandle.getUserHandleForUid(userId * 100_000))
                info != null && (a.isEnabled.invoke(info) as Boolean)
            } else {
                true
            }
            if (!active) {
                val avc = if (enforcing) readAvcSnippet() else null
                val cause = if (avc != null) "selinux" else "other"
                val detail = (avc ?: "Overlay not active (no idmap)").take(200)
                return ProbeReport(if (cause == "selinux") "blocked" else "failed", cause, now, boot, enforcing, detail, markerPresent, markerVersion)
            }
            lastResult = 1
            return ProbeReport("ok", "none", now, boot, enforcing, "", markerPresent, markerVersion)
        } catch (t: Throwable) {
            val err = root(t)
            val sig = isSelinuxSignature(t, err)
            val cause = if (enforcing && sig) "selinux" else "other"
            val avc = if (cause == "selinux") readAvcSnippet() else null
            if (cause == "selinux") lastResult = 2
            val detail = (avc ?: err).take(200)
            return ProbeReport(if (cause == "selinux") "blocked" else "failed", cause, now, boot, enforcing, detail, markerPresent, markerVersion)
        } finally {
            unregisterByName(a, om, ovName)
            runCatching { file.delete() }
            Binder.restoreCallingIdentity(identity)
        }
    }

    /**
     * Null when the services the probe needs exist yet; otherwise why not. The probe runs while the system is still booting,
     * so "not ready" must never be mistaken for "SELinux blocks it".
     */
    fun notReadyReason(ctx: Context): String? {
        if (overlayManager(ctx) == null) return "overlay service not ready"
        return try {
            ctx.packageManager.getApplicationInfo(Identity.PACKAGE, 0)
            null
        } catch (_: PackageManager.NameNotFoundException) {
            "${Identity.APP_NAME} package not scanned yet"
        } catch (t: Throwable) {
            "package manager not ready: ${root(t)}".take(200)
        }
    }

    /** A report with the current boot, SELinux mode and module marker filled in. */
    fun report(ctx: Context, state: String, cause: String, detail: String): ProbeReport {
        val (markerPresent, markerVersion) = readModuleMarker()
        return ProbeReport(state, cause, System.currentTimeMillis(), bootCount(ctx), isSELinuxEnforced(), detail.take(200), markerPresent, markerVersion)
    }

    /** Returns `(presentForCurrentBoot, moduleVersionCode)` from `/data/system/hfw/sepolicy_ready`. */
    fun readModuleMarker(): Pair<Boolean, Int> = readMarkerFile("sepolicy_ready")

    /** Returns `(activePresent, activeVersion, pendingInstallVersion)` for the current boot. */
    fun readModuleStatus(): Triple<Boolean, Int, Int> {
        val (activePresent, activeVersion) = readMarkerFile("sepolicy_ready")
        val (pendingPresent, pendingVersion) = readMarkerFile("sepolicy_installed")
        return Triple(activePresent, activeVersion, if (pendingPresent) pendingVersion else 0)
    }

    private fun readMarkerFile(name: String): Pair<Boolean, Int> = runCatching {
        val marker = File(StateStore.dir, name)
        if (!marker.isFile) return@runCatching false to 0
        val parts = marker.readText().trim().split(':', limit = 2)
        val ver = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val markerBootId = parts.getOrNull(1)?.trim().orEmpty()
        val currentBootId = File("/proc/sys/kernel/random/boot_id").readText().trim()
        (markerBootId.isNotEmpty() && markerBootId == currentBootId) to ver
    }.getOrDefault(false to 0)

    fun clearProbe(ctx: Context) {
        val a = api ?: return
        val om = overlayManager(ctx) ?: return
        val identity = Binder.clearCallingIdentity()
        try {
            unregisterByName(a, om, "hfw_probe")
        } finally {
            runCatching { File(iconDir(), "hfw_probe.png").delete() }
            Binder.restoreCallingIdentity(identity)
        }
    }

    /** [checked] is false when the overlay list could not be read on this Android version (then [found] says nothing). */
    class Sweep(val found: Int, val removed: Int, val checked: Boolean, val foundNames: Set<String> = emptySet())

    /**
     * Removal safety net: unregisters every overlay named `hfw_*` that is still registered for one of [targets], including
     * ones the ledger lost track of. Best effort through the OverlayManager API; never throws.
     */
    fun sweepLeftovers(ctx: Context, targets: Collection<String>): Sweep {
        if (!supported) return Sweep(0, 0, false)
        val a = api ?: return Sweep(0, 0, false)
        val om = overlayManager(ctx) ?: return Sweep(0, 0, false)
        val identity = Binder.clearCallingIdentity()
        try {
            val list = om.javaClass.getMethod("getOverlayInfosForTarget", String::class.java, UserHandle::class.java)
            val infoClass = Class.forName("android.content.om.OverlayInfo")
            val getId = infoClass.getMethod("getOverlayIdentifier")
            val user = android.os.Process.myUserHandle()
            val found = LinkedHashMap<String, String>() // overlay name -> owning package
            var listingFailures = 0 // a target or entry that could not be read: the listing is then partial
            for (target in targets) {
                val infos = runCatching { list.invoke(om, target, user) as? List<*> }.getOrNull()
                if (infos == null) { listingFailures++; continue }
                for (info in infos) {
                    if (info == null) continue
                    val id = runCatching { getId.invoke(info) }.getOrNull()
                    if (id == null) { listingFailures++; continue }
                    val nameResult = runCatching { id.javaClass.getMethod("getOverlayName").invoke(id) as? String }
                    if (nameResult.isFailure) { listingFailures++; continue }
                    // Static/legacy overlays may legitimately have no name; they cannot be fabricated hfw_* overlays.
                    val name = nameResult.getOrNull() ?: continue
                    if (!name.startsWith("hfw_")) continue
                    val pkgResult = runCatching { id.javaClass.getMethod("getPackageName").invoke(id) as? String }
                    val pkg = pkgResult.getOrNull()
                    if (pkgResult.isFailure || pkg == null) { listingFailures++; continue }
                    found[name] = pkg
                }
            }
            var removed = 0
            for ((name, pkg) in found) {
                val ok = runCatching {
                    val id = a.idCtor.newInstance(pkg, name)
                    val tx = a.txBuilderCtor.newInstance()
                    a.txUnregister.invoke(tx, id)
                    a.commit.invoke(om, a.txBuild.invoke(tx))
                }.isSuccess
                if (ok) removed++
            }
            // A partial listing proves nothing about what is gone, so it must not count as "checked".
            if (listingFailures > 0) HealthLog.event("overlay sweep: $listingFailures query/entry failure(s), listing is incomplete")
            return Sweep(found.size, removed, listingFailures == 0, found.keys.toSet())
        } catch (t: Throwable) {
            HealthLog.event("overlay sweep unavailable: ${root(t)}")
            return Sweep(0, 0, false)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    private fun unregisterByName(a: Api, om: Any, ovName: String) {
        runCatching { unregister(a, om, ovName) }
    }

    private fun probeRedPng(): ByteArray {
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.RED)
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray()
        }
    }

    private fun bootCount(ctx: Context): Int =
        runCatching { Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0) }.getOrDefault(0)

    private fun isSELinuxEnforced(): Boolean =
        runCatching { Class.forName("android.os.SELinux").getMethod("isSELinuxEnforced").invoke(null) as Boolean }.getOrDefault(true)

    private fun isSelinuxSignature(t: Throwable, rootMsg: String): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is android.os.DeadObjectException || cur is SecurityException) return true
            cur = cur.cause.takeIf { it !== cur }
        }
        val lower = rootMsg.lowercase()
        return "deadobject" in lower || "unable to open" in lower || "commit failed" in lower ||
            "securityexception" in lower || "permission denied" in lower || "idmap" in lower
    }

    /** Best-effort diagnostic snippet from recent audit logs; never affects classification if unreadable. */
    private fun readAvcSnippet(): String? = runCatching {
        val proc = ProcessBuilder("logcat", "-d", "-t", "40", "-b", "main,system,kernel", "auditd:I", "*:S")
            .redirectErrorStream(true)
            .start()
        if (!proc.waitFor(300, TimeUnit.MILLISECONDS)) {
            proc.destroyForcibly()
            return@runCatching null
        }
        val lines = proc.inputStream.bufferedReader().readLines()
        lines.lastOrNull { line ->
            "avc:" in line && ("idmap" in line || "fabricated" in line || Identity.STATE_DIR in line)
        }?.substringAfter("avc:")?.trim()?.let { "avc: $it" }?.take(200)
    }.getOrNull()

    private fun root(t: Throwable): String {
        var c: Throwable = t
        while (c.cause != null && c.cause !== c) c = c.cause!!
        return c.toString()
    }
}
