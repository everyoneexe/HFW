package dev.hfw.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import dev.hfw.Identity
import dev.hfw.state.IconColors
import dev.hfw.state.Limits
import dev.hfw.state.Pkg
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Read-only PNG endpoint for launcher-process hooks on Android 13 and below. The private [RulesProvider] remains
 * restricted to system_server; this provider exposes only icons and only to launchers and known system consumers.
 */
class LegacyIconProvider : ContentProvider() {
    private enum class Access { DENIED, SYSTEM, LAUNCHER }
    private data class Decision(val access: Access, val at: Long, val packages: Set<String>, val launcherPackage: String? = null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val accessLock = Any()
    private val decisions = HashMap<Int, Decision>()

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        scope.launch {
            Services.get(ctx).store.changes.collect {
                ctx.contentResolver.notifyChange(Uri.parse(Identity.LEGACY_PROVIDER_URI), null)
            }
        }
        return true
    }

    override fun shutdown() {
        scope.cancel()
        super.shutdown()
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (Build.VERSION.SDK_INT >= 34 || (method != Identity.PROVIDER_METHOD_ICON && method != Identity.LEGACY_PROVIDER_PING)) return null
        val decision = callerAccess()
        if (decision.access == Access.DENIED) return null
        val ctx = context ?: return null
        val services = Services.get(ctx)
        val callerUser = Binder.getCallingUid() / PER_USER_RANGE
        val defaultLauncher = if (decision.access == Access.LAUNCHER) {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            runCatching {
                ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            }.getOrNull()
        } else {
            null
        }
        val isDefaultLauncher = decision.launcherPackage != null && decision.launcherPackage == defaultLauncher &&
            callerUser == Process.myUid() / PER_USER_RANGE
        if (decision.access == Access.LAUNCHER && decision.launcherPackage != null) {
            LegacyIconHealth.record(services.prefs, decision.launcherPackage.orEmpty(), callerUser)
        }
        if (method == Identity.LEGACY_PROVIDER_PING) return Bundle().apply { putBoolean("ok", true) }
        val (userId, pkg) = parseLegacyIconRequest(arg) ?: return null
        val associatedProfiles = runCatching {
            ctx.getSystemService(UserManager::class.java)?.let {
                readLegacyAssociatedProfileIds(it, Process.myUid() / PER_USER_RANGE)
            }.orEmpty()
        }.getOrDefault(emptySet())
        if (!LegacyIconAccess.canReadProfile(
                isSystem = decision.access == Access.SYSTEM,
                isDefaultLauncher = isDefaultLauncher,
                callerUser = callerUser,
                requestedUser = userId,
                associatedProfiles = associatedProfiles,
            )
        ) {
            return null
        }
        val store = services.store
        // From here the caller is authorized: "no icon" is an empty bundle, so the client can cache it.
        val (png, rev) = LegacyIconLookup.resolve(store, pkg, userId) ?: return Bundle()
        if (png.isEmpty() || png.size > Limits.MAX_ICON_BYTES || rev <= 0L) return Bundle()
        // The 3x1 colour transport is understood only by the Android 14+ colour-overlay backend.
        if (pkg == Identity.PACKAGE && IconColors.decode(png) != null) return Bundle()
        return Bundle().apply {
            putByteArray(Identity.PROVIDER_EXTRA_PNG, png)
            putLong(Identity.PROVIDER_EXTRA_REV, rev)
        }
    }

    private fun callerAccess(): Decision {
        val now = SystemClock.uptimeMillis()
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid() || uid == Process.SYSTEM_UID) return Decision(Access.SYSTEM, now, emptySet())
        val ctx = context ?: return Decision(Access.DENIED, now, emptySet())
        val pm = ctx.packageManager
        val callerPackages = runCatching { pm.getPackagesForUid(uid)?.toSet().orEmpty() }.getOrDefault(emptySet())
        if (callerPackages.isEmpty()) return Decision(Access.DENIED, now, emptySet())
        synchronized(accessLock) {
            decisions[uid]?.let { if (it.packages == callerPackages && now - it.at < ACCESS_CACHE_MS) return it }
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = runCatching {
            pm.queryIntentActivities(home, 0).mapNotNull { it.activityInfo?.packageName }
        }.getOrDefault(emptyList())
        val launcherPackage = callerPackages.firstOrNull { it in launchers }
        val access = when {
            launcherPackage != null -> Access.LAUNCHER
            LegacyIconAccess.isAllowed(callerPackages, launchers) -> Access.SYSTEM
            else -> Access.DENIED
        }
        synchronized(accessLock) {
            decisions[uid] = Decision(access, now, callerPackages, launcherPackage)
            if (decisions.size > 64) {
                decisions.entries.removeAll { now - it.value.at >= ACCESS_CACHE_MS }
                // Hard cap: if TTL pruning didn't help, evict the oldest entries.
                if (decisions.size > 128) {
                    val oldest = decisions.entries.sortedBy { it.value.at }.take(decisions.size - 64)
                    for (e in oldest) decisions.remove(e.key)
                }
            }
        }
        return Decision(access, now, callerPackages, launcherPackage)
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = 0

    private companion object {
        const val ACCESS_CACHE_MS = 30_000L
        const val PER_USER_RANGE = 100_000
    }
}

/** The legacy client always supplies a profile; a package-only request must not bypass profile authorization. */
internal fun parseLegacyIconRequest(arg: String?): Pair<Int, String>? {
    val value = arg ?: return null
    val sep = value.indexOf(':')
    if (sep <= 0) return null
    val userId = value.substring(0, sep).toIntOrNull()?.takeIf { it in 0..Limits.MAX_USER_ID } ?: return null
    val pkg = value.substring(sep + 1)
    return if (Pkg.isValid(pkg)) userId to pkg else null
}
