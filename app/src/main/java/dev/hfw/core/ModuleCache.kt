package dev.hfw.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Process
import android.os.UserHandle
import dev.hfw.data.DurableFiles
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Universal O(1) Xposed Module Detector.
 *
 * Detects all 3 generations of Xposed modules across Android 11–17 (including split APKs
 * and disguised package names such as `com.android.hmal`):
 * 1. Manifest Meta-Data (`xposedmodule`, `xposedminversion`, `xposeddescription`, `xposedscope`)
 * 2. Classic Xposed API (`assets/xposed_init` inside base or split APK)
 * 3. Modern LibXposed API 100 (`META-INF/xposed/module.prop`, `java_init.list`, `scope.list`)
 *
 * Keyed by `packageName|sourceDir` so package updates automatically invalidate stale entries.
 *
 * Hook callbacks only read the in-memory verdicts ([cachedModuleVerdict]); APKs and the persisted
 * cache are read on the "hfw-modcache" thread or by background workers ([isXposedModule]).
 */
object ModuleCache {
    private const val TAG = dev.hfw.Identity.TAG

    // Key: "packageName|sourceDir" -> Value: true if Xposed module, false otherwise
    private const val MAX_CACHE_ENTRIES = 2048

    // Lock-free reads on Binder threads; bounded to MAX_CACHE_ENTRIES.
    private val apkModuleCache = ConcurrentHashMap<String, Boolean>(256)
    private val pkgVerdictCache = ConcurrentHashMap<String, Boolean>(256)
    private val pkgCategoryCache = ConcurrentHashMap<String, Int>(256)
    private val pkgCategoryGen = ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicLong>(256)
    private val globalCategoryGen = java.util.concurrent.atomic.AtomicLong(0L)
    private val asyncWarmups = ConcurrentHashMap.newKeySet<String>()
    private val asyncCategoryWarmups = ConcurrentHashMap.newKeySet<String>()
    private val asyncWarmupRejections = AtomicLong()
    private val asyncRejectionLogged = AtomicBoolean(false)

    // Verdicts that differ from what a launcher may already have been told are announced together.
    private const val SIGNAL_DELAY_MS = 1_000L
    private val pendingSignals = ConcurrentHashMap.newKeySet<String>()
    private val signalScheduled = AtomicBoolean(false)
    private val prescanRunning = AtomicBoolean(false)

    // Verdicts are persisted to disk so each boot does not re-open every APK.
    // Writes are debounced so the burst of first-boot detections lands in a single file write.
    private const val PERSIST_DELAY_MS = 5_000L

    @Volatile
    private var persistedLoaded = false
    private val persistLock = Any()
    private val persistScheduled = AtomicBoolean(false)
    private var persistExecutor: ScheduledExecutorService = newPersistExecutor()

    private fun isSystemServer(): Boolean = Process.myUid() == Process.SYSTEM_UID

    @Volatile
    private var backend: HookBackend? = null
    private val lifecycleLock = Any()

    @Volatile
    private var acceptingReload = false

    fun resumeAfterHotReload() = resumeExecutor()

    private fun resumeExecutor() {
        synchronized(lifecycleLock) {
            acceptingReload = false
            if (persistExecutor.isShutdown) persistExecutor = newPersistExecutor()
        }
        persistScheduled.set(false)
        // shutdownNow() drops queued tasks without running their finally blocks; let every package warm up again.
        asyncWarmups.clear()
        asyncCategoryWarmups.clear()
        asyncRejectionLogged.set(false)
        prescanRunning.set(false)
        signalScheduled.set(false)
        if (pendingSignals.isNotEmpty()) scheduleSignal()
    }

    private fun asyncWarmupRejected(error: Throwable) {
        asyncWarmupRejections.incrementAndGet()
        if (asyncRejectionLogged.compareAndSet(false, true)) {
            HealthLog.event("async module/category warm-up rejected; a later query will retry", error)
        }
    }

    fun prepareForHotReload(): Boolean {
        val executor: ScheduledExecutorService
        synchronized(lifecycleLock) {
            acceptingReload = true
            executor = persistExecutor
        }
        persistScheduled.set(false)
        persistNow()
        executor.shutdownNow()
        try {
            if (!executor.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                resumeExecutor()
                return false
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            resumeExecutor()
            return false
        }
        return true
    }

    private fun ensureInitialized(hookBackend: HookBackend) {
        if (backend == null) {
            synchronized(lifecycleLock) {
                if (backend == null) backend = hookBackend
            }
        }
    }

    private fun newPersistExecutor(): ScheduledExecutorService =
        ScheduledThreadPoolExecutor(1) { r ->
            Thread(r, "hfw-modcache").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }.apply {
            executeExistingDelayedTasksAfterShutdownPolicy = false
        }

    private fun ensurePersistedLoaded() {
        if (persistedLoaded) return
        synchronized(persistLock) {
            if (persistedLoaded) return
            try {
                if (!isSystemServer()) return
                val file = File(ModuleCacheFile.PATH)
                if (!file.isFile) return
                if (file.length() > ModuleCacheFile.MAX_FILE_BYTES) return
                val loaded = ModuleCacheFile.decode(file.readText(), ModuleCacheFile.DETECTION_RULES_VERSION, MAX_CACHE_ENTRIES)
                for ((key, isModule) in loaded) {
                    apkModuleCache.putIfAbsent(key, isModule)
                    val sep = key.indexOf('|')
                    if (sep > 0) pkgVerdictCache.putIfAbsent(key.substring(0, sep), isModule)
                }
                backend?.log("[$TAG] Loaded ${loaded.size} persisted module verdicts")
            } catch (t: Throwable) {
                backend?.log("[$TAG] Could not load module cache: ${t.message}")
            } finally {
                persistedLoaded = true
            }
        }
    }

    private fun schedulePersist() {
        if (!isSystemServer()) return
        if (acceptingReload) return
        if (!persistScheduled.compareAndSet(false, true)) return
        try {
            persistExecutor.schedule({
                persistScheduled.set(false)
                persistNow()
            }, PERSIST_DELAY_MS, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            persistScheduled.set(false)
            backend?.log("[$TAG] Could not schedule module cache write: ${t.message}")
        }
    }

    private fun persistNow() {
        if (!persistedLoaded || StateStore.wiped) return
        synchronized(persistLock) {
            try {
                val snapshot = HashMap(apkModuleCache)
                // Drop verdicts for APKs that no longer exist (uninstalled or replaced packages).
                val live = snapshot.filterKeys { File(ModuleCacheFile.sourceDirOf(it)).exists() }
                val bytes = ModuleCacheFile.encode(live, ModuleCacheFile.DETECTION_RULES_VERSION).toByteArray(Charsets.UTF_8)
                if (bytes.size > ModuleCacheFile.MAX_FILE_BYTES) return
                File(ModuleCacheFile.PATH).parentFile?.mkdirs()
                DurableFiles.writeAtomically(ModuleCacheFile.PATH, bytes)
            } catch (t: Throwable) {
                backend?.log("[$TAG] Could not persist module cache: ${t.message}")
            }
        }
    }

    internal fun isXposedModule(
        packageName: String,
        appInfo: ApplicationInfo?,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend
    ): Boolean {
        ensureInitialized(backend)
        if (packageName == "android") {
            return false
        }

        val resolvedAppInfo = (appInfo ?: resolveAppInfoSafely(packageName, context, userHandle, backend)) ?: return false
        val sourceDir = resolvedAppInfo.sourceDir ?: resolvedAppInfo.publicSourceDir ?: return false

        if (isPureRomSystemApp(resolvedAppInfo.flags, sourceDir)) {
            putPackageVerdict(packageName, false)
            return false
        }

        val cacheKey = "$packageName|$sourceDir"
        ensurePersistedLoaded()
        apkModuleCache[cacheKey]?.let {
            putPackageVerdict(packageName, it)
            return it
        }

        // A failed APK read is not a verdict: return the safe default without caching it, so a
        // transient I/O error cannot persist a module as "not a module" across boots.
        val detected = scanModule(packageName, resolvedAppInfo, context, userHandle, backend) ?: return false
        if (apkModuleCache.size >= MAX_CACHE_ENTRIES) {
            // Evict non-module entries first so detected modules stay cached for getDetectedModulePackages().
            apkModuleCache.entries.removeIf { !it.value }
            if (apkModuleCache.size >= MAX_CACHE_ENTRIES) {
                // Still full (all modules): evict the oldest quarter rather than clearing everything,
                // so the next calls don't all trigger full APK scans at once.
                val evictCount = apkModuleCache.size / 4
                val iter = apkModuleCache.entries.iterator()
                var removed = 0
                while (iter.hasNext() && removed < evictCount) { iter.next(); iter.remove(); removed++ }
            }
        }
        apkModuleCache[cacheKey] = detected
        putPackageVerdict(packageName, detected)
        schedulePersist()
        if (detected) {
            backend?.log("[$TAG] Detected Xposed module: $packageName ($sourceDir)")
        }
        return detected
    }

    /**
     * Unmodified built-in ROM partition apps (/system, /product, /system_ext, /vendor, /apex) are never modules.
     * Any user-installed or updated app in /data/ is checked, even if named com.android.*.
     */
    internal fun isPureRomSystemApp(flags: Int, sourceDir: String): Boolean =
        (flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 &&
            !sourceDir.startsWith("/data/")

    internal data class Lookup(val isModule: Boolean, val needsScan: Boolean)

    /**
     * [exact] is the `package|sourceDir` entry, [byPackage] the last verdict for the package name. When the
     * APK path is known but not scanned yet, a positive package verdict keeps an updated module hidden.
     */
    internal fun lookup(hasSourceDir: Boolean, exact: Boolean?, byPackage: Boolean?): Lookup = when {
        exact != null -> Lookup(exact, needsScan = false)
        else -> Lookup(byPackage == true, needsScan = hasSourceDir || byPackage == null)
    }

    /** Users for which the module verdict alone decides whether [packageName] is in the launcher. */
    internal fun usersDecidedByVerdict(snap: dev.hfw.state.StateData, packageName: String, userIds: Collection<Int>): List<Int> =
        userIds.filter {
            val scope = dev.hfw.state.HideScope.LAUNCHER
            snap.shouldHideScope(packageName, it, true, scope) && !snap.shouldHideScope(packageName, it, false, scope)
        }

    /**
     * Non-blocking lookup for hook callbacks: never opens an APK or the persisted cache. On a miss the scan is
     * scheduled and the answer is `false` (original behaviour).
     */
    internal fun cachedModuleVerdict(
        packageName: String,
        appInfo: ApplicationInfo?,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend,
    ): Boolean {
        ensureInitialized(backend)
        if (packageName == "android") return false
        val sourceDir = appInfo?.let { it.sourceDir ?: it.publicSourceDir }
        if (sourceDir != null && isPureRomSystemApp(appInfo.flags, sourceDir)) return false
        val result = lookup(
            sourceDir != null,
            sourceDir?.let { apkModuleCache["$packageName|$it"] },
            pkgVerdictCache[packageName],
        )
        if (result.needsScan && !acceptingReload && asyncWarmups.add(packageName)) {
            val known = appInfo?.takeIf { sourceDir != null }
            val submitted = submit {
                try {
                    // The launcher was given result.isModule above: a different result has to be announced.
                    rescan(packageName, known, context, userHandle, backend, result.isModule)
                } finally {
                    asyncWarmups.remove(packageName)
                }
            }
            if (!submitted) asyncWarmups.remove(packageName)
        }
        return result.isModule
    }

    /** Scans [packageName] and announces it when the verdict is no longer [wasModule]. Background worker only. */
    private fun rescan(
        packageName: String,
        appInfo: ApplicationInfo?,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend,
        wasModule: Boolean,
    ) {
        val isModule = isXposedModule(packageName, appInfo, context, userHandle, backend)
        if (verdictChanged(wasModule, isModule, pkgVerdictCache[packageName])) queueSignal(packageName)
    }

    /**
     * Whether a scan changed what launchers were told. [scanned] is also false when the APK could not be read, so an
     * app only stops being a module when the scan stored that verdict ([stored]).
     */
    internal fun verdictChanged(wasModule: Boolean, scanned: Boolean, stored: Boolean?): Boolean =
        if (wasModule) !scanned && stored == false else scanned

    private fun submit(task: () -> Unit): Boolean = try {
        persistExecutor.execute {
            try {
                task()
            } catch (t: Throwable) {
                backend?.log("[$TAG] Module scan failed: ${t.message}")
            }
        }
        true
    } catch (t: Throwable) {
        asyncWarmupRejected(t)
        false
    }

    private fun putPackageVerdict(packageName: String, isModule: Boolean) {
        if (pkgVerdictCache.size >= MAX_CACHE_ENTRIES && !pkgVerdictCache.containsKey(packageName)) {
            pkgVerdictCache.entries.removeIf { !it.value }
            if (pkgVerdictCache.size >= MAX_CACHE_ENTRIES) return
        }
        pkgVerdictCache[packageName] = isModule
    }

    private fun mayScan(): Boolean = !acceptingReload && !StateStore.wiped && StateStore.snapshot.autoHide

    /** A package was installed or replaced: a negative verdict is stale, a positive one holds until the rescan. */
    internal fun onPackageInstalled(packageName: String, context: Context?, userHandle: UserHandle?, backend: HookBackend) {
        ensureInitialized(backend)
        pkgVerdictCache.remove(packageName, false)
        if (packageName == dev.hfw.Identity.PACKAGE || !mayScan()) return
        submit {
            if (!mayScan()) return@submit
            val wasModule = pkgVerdictCache[packageName] == true
            rescan(packageName, null, context, userHandle, backend, wasModule)
        }
    }

    /** Called while the hooks are installed, so modules known from the last boot are hidden from the first query on. */
    internal fun loadPersisted(backend: HookBackend) {
        ensureInitialized(backend)
        ensurePersistedLoaded()
    }

    /** Background workers only (reads the persisted cache on the calling thread), then pre-scans. */
    internal fun onAutoHideEnabled(context: Context, backend: HookBackend) {
        ensureInitialized(backend)
        ensurePersistedLoaded()
        prescan(context, backend)
    }

    /** Loads the persisted verdicts and scans what they do not cover, one package per task so queries interleave. */
    internal fun prescan(context: Context, backend: HookBackend) {
        ensureInitialized(backend)
        if (!mayScan() || !prescanRunning.compareAndSet(false, true)) return
        val submitted = submit {
            var started = false
            try {
                ensurePersistedLoaded()
                started = prescanNext(unscannedApps(context, backend).iterator(), context, backend)
            } finally {
                if (!started) prescanRunning.set(false)
            }
        }
        if (!submitted) prescanRunning.set(false)
    }

    private fun prescanNext(apps: Iterator<ApplicationInfo>, context: Context, backend: HookBackend): Boolean {
        if (!mayScan() || !apps.hasNext()) return false
        return submit {
            var more = false
            try {
                if (mayScan()) {
                    val ai = apps.next()
                    val wasModule = pkgVerdictCache[ai.packageName] == true
                    val user = UserHandle.getUserHandleForUid(ai.uid)
                    // Resolved again: the app may have been replaced since the list was made.
                    rescan(ai.packageName, null, context, user, backend, wasModule)
                    more = prescanNext(apps, context, backend)
                }
            } finally {
                if (!more) prescanRunning.set(false)
            }
        }
    }

    /** Installed packages of all users that still need a scan, at most [MAX_CACHE_ENTRIES]. */
    private fun unscannedApps(context: Context, backend: HookBackend): List<ApplicationInfo> {
        val token = Binder.clearCallingIdentity()
        return try {
            val pm = context.packageManager
            val userIds = runCatching {
                val um = context.getSystemService(Context.USER_SERVICE)!!
                (backend.callMethod(um, "getUsers") as List<*>).map { backend.getIntField(it!!, "id") }
            }.getOrDefault(listOf(0))
            val out = LinkedHashMap<String, ApplicationInfo>()
            for (userId in userIds) {
                val apps = runCatching {
                    @Suppress("UNCHECKED_CAST")
                    backend.callMethod(pm, "getInstalledApplicationsAsUser", 0, userId) as List<ApplicationInfo>
                }.getOrNull() ?: continue
                for (ai in apps) {
                    if (out.size >= MAX_CACHE_ENTRIES) break
                    val sourceDir = ai.sourceDir ?: continue
                    if (ai.packageName == "android" || ai.packageName == dev.hfw.Identity.PACKAGE) continue
                    if (isPureRomSystemApp(ai.flags, sourceDir)) continue
                    if (apkModuleCache.containsKey("${ai.packageName}|$sourceDir")) continue
                    out.putIfAbsent(ai.packageName, ai)
                }
            }
            out.values.toList()
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun queueSignal(packageName: String) {
        pendingSignals.add(packageName)
        scheduleSignal()
    }

    /** The old generation is retired: its unsent signals, for [announceAgain] of the next one. */
    internal fun takePendingSignals(): Set<String> {
        val packages = pendingSignals.toSet()
        pendingSignals.removeAll(packages)
        return packages
    }

    /** Signals the previous generation did not send. Its verdicts are persisted, so no scan would find the change again. */
    internal fun announceAgain(packages: Set<String>) {
        if (packages.isEmpty()) return
        pendingSignals.addAll(packages)
        scheduleSignal()
    }

    private fun scheduleSignal() {
        if (acceptingReload || !signalScheduled.compareAndSet(false, true)) return
        try {
            persistExecutor.schedule({ sendSignals() }, SIGNAL_DELAY_MS, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            signalScheduled.set(false)
            asyncWarmupRejected(t)
        }
    }

    /**
     * Sends the normal hide/show signal, so launchers drop modules they listed before the verdict was known and list
     * apps again that are no longer modules after an update.
     */
    private fun sendSignals() {
        signalScheduled.set(false)
        // Nothing is delivered during a reload: keep the signals for the resume or the next generation.
        if (acceptingReload || Runtime.acceptingReload) return
        try {
            val packages = pendingSignals.toSet()
            val snap = StateStore.snapshot
            val impl = Runtime.impl()
            val be = backend
            // No instance yet means no launcher has queried, so there is nothing to take back.
            if (packages.isEmpty() || StateStore.wiped || !snap.autoHide || Build.VERSION.SDK_INT < 30 || impl == null || be == null) {
                pendingSignals.removeAll(packages)
                return
            }
            val context = Runtime.contextOf(impl)
            val changes = Notifier.userHandles(impl, null).mapNotNull { profile ->
                val userId = userIdOf(profile, be)
                val affected = packages.filter {
                    usersDecidedByVerdict(snap, it, listOf(userId)).isNotEmpty() && Notifier.installedIn(context, it, userId)
                }
                if (affected.isEmpty()) null else profile to affected
            }
            // Pending until the delivery starts, so a reload that drops the queued callbacks hands the signals over.
            if (changes.isEmpty()) pendingSignals.removeAll(packages)
            else Notifier.hideShow(impl, changes) { pendingSignals.removeAll(packages) }
        } catch (t: Throwable) {
            HealthLog.event("could not announce changed module verdicts", t)
        }
    }

    private fun categoryGenOf(packageName: String): java.util.concurrent.atomic.AtomicLong =
        pkgCategoryGen.computeIfAbsent(packageName) { java.util.concurrent.atomic.AtomicLong(0L) }

    private fun publishCategoryMask(packageName: String, mask: Int, expectedGen: Long) {
        val gen = categoryGenOf(packageName)
        if (gen.get() == expectedGen) {
            pkgCategoryCache[packageName] = mask
            if (gen.get() != expectedGen) {
                pkgCategoryCache.remove(packageName, mask)
            }
        }
    }

    internal fun categoryMaskOf(
        packageName: String,
        appInfo: ApplicationInfo?,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend,
        expectedGen: Long = categoryGenOf(packageName).get(),
    ): Int {
        if (packageName == "android" || packageName == dev.hfw.Identity.PACKAGE) return 0
        if (appInfo == null) {
            pkgCategoryCache[packageName]?.let { return it }
        }
        val ai = appInfo
            ?: resolveAppInfoSafely(packageName, context, userHandle, backend)
            ?: return 0
        val mask = dev.hfw.state.HideCategory.of(ai.category, ai.flags)
        publishCategoryMask(packageName, mask, expectedGen)
        return mask
    }

    internal fun cachedCategoryMask(packageName: String): Int = pkgCategoryCache[packageName] ?: 0

    internal fun invalidateCategory(packageName: String) {
        globalCategoryGen.incrementAndGet()
        categoryGenOf(packageName).incrementAndGet()
        pkgCategoryCache.remove(packageName)
        asyncCategoryWarmups.remove(packageName)
    }

    private fun cachedCategoryMaskOrWarmAsync(
        packageName: String,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend,
    ): Int {
        pkgCategoryCache[packageName]?.let { return it }
        if (!acceptingReload && asyncCategoryWarmups.add(packageName)) {
            val genBefore = categoryGenOf(packageName).get()
            try {
                persistExecutor.execute {
                    try {
                        categoryMaskOf(packageName, null, context, userHandle, backend, genBefore)
                    } catch (_: Throwable) {
                    } finally {
                        asyncCategoryWarmups.remove(packageName)
                    }
                }
            } catch (t: Throwable) {
                asyncCategoryWarmups.remove(packageName)
                asyncWarmupRejected(t)
            }
        }
        return 0
    }

    internal fun packagesMatchingCategories(
        categoryMask: Int,
        context: Context?,
        userIds: Collection<Int> = emptyList(),
    ): Set<String> {
        if (!dev.hfw.state.HideCategory.active(categoryMask) || context == null) return emptySet()
        val globalGenBefore = globalCategoryGen.get()
        val token = Binder.clearCallingIdentity()
        return try {
            val pm = context.packageManager
            val b = backend
            val apps = LinkedHashMap<String, ApplicationInfo>()
            if (userIds.isEmpty() || b == null) {
                for (ai in pm.getInstalledApplications(0)) {
                    apps.putIfAbsent(ai.packageName, ai)
                }
            } else {
                var anyUserQueried = false
                for (uid in userIds) {
                    val userApps = runCatching {
                        @Suppress("UNCHECKED_CAST")
                        b.callMethod(pm, "getInstalledApplicationsAsUser", 0, uid) as? List<ApplicationInfo>
                    }.getOrNull()
                    if (userApps != null) {
                        anyUserQueried = true
                        for (ai in userApps) {
                            apps.putIfAbsent(ai.packageName, ai)
                        }
                    }
                }
                if (!anyUserQueried) {
                    for (ai in pm.getInstalledApplications(0)) {
                        apps.putIfAbsent(ai.packageName, ai)
                    }
                }
            }
            val out = LinkedHashSet<String>()
            for (ai in apps.values) {
                if (ai.packageName == "android" || ai.packageName == dev.hfw.Identity.PACKAGE) continue
                val m = dev.hfw.state.HideCategory.of(ai.category, ai.flags)
                if (globalCategoryGen.get() == globalGenBefore) {
                    pkgCategoryCache[ai.packageName] = m
                    if (globalCategoryGen.get() != globalGenBefore) {
                        pkgCategoryCache.remove(ai.packageName, m)
                    }
                }
                if (dev.hfw.state.HideCategory.matches(m, categoryMask)) out.add(ai.packageName)
            }
            out
        } catch (_: Throwable) {
            emptySet()
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    /** For hook callbacks. [asyncOnly] applies to categories; the module verdict is always cache-only. */
    internal fun matchesAutoHide(
        packageName: String,
        appInfo: ApplicationInfo?,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend,
        snap: dev.hfw.state.StateData,
        userId: Int,
        asyncOnly: Boolean = false,
    ): Boolean {
        if (packageName == "android" || packageName == dev.hfw.Identity.PACKAGE) return false
        if (userId != 0 && !snap.autoHideClone) return false
        if (dev.hfw.state.HideCategory.active(snap.autoHideCategories)) {
            val catMask = if (asyncOnly && appInfo == null) {
                cachedCategoryMaskOrWarmAsync(packageName, context, userHandle, backend)
            } else {
                categoryMaskOf(packageName, appInfo, context, userHandle, backend)
            }
            if (dev.hfw.state.HideCategory.matches(catMask, snap.autoHideCategories)) return true
        }
        if (!snap.autoHide) return false
        return cachedModuleVerdict(packageName, appInfo, context, userHandle, backend)
    }

    private fun resolveAppInfoSafely(
        packageName: String,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend
    ): ApplicationInfo? {
        if (context == null) return null
        val token = Binder.clearCallingIdentity()
        return try {
            val pm = context.packageManager
            if (userHandle != null) {
                try {
                    val userId = userIdOf(userHandle, backend)
                    val info = backend.callMethod(
                        pm,
                        "getApplicationInfoAsUser",
                        packageName,
                        PackageManager.GET_META_DATA,
                        userId
                    ) as? ApplicationInfo
                    if (info != null) return info
                } catch (_: Throwable) {
                }
                // Do not leak User 0 info when resolving for a non-null secondary profile
                null
            } else {
                pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            }
        } catch (_: Throwable) {
            null
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private val XPOSED_META_KEYS = listOf(
        "xposedmodule",
        "xposedminversion",
        "xposeddescription",
        "xposedscope",
        "libxposed",
        "libxposed_minversion",
        "libxposed_api",
        "libxposed_scope",
    )

    internal fun hasXposedMetadata(meta: android.os.Bundle?): Boolean =
        meta != null && XPOSED_META_KEYS.any { meta.containsKey(it) }

    /**
     * Checks base and split APKs in `/data/` for Xposed/LibXposed markers.
     * Returns `true` if found, `false` if none found, or `null` if an APK could not be read.
     */
    internal fun hasXposedArchiveMarkers(appInfo: ApplicationInfo): Boolean? {
        val paths = ArrayList<String>(1 + (appInfo.splitSourceDirs?.size ?: 0))
        (appInfo.sourceDir ?: appInfo.publicSourceDir)?.let { paths.add(it) }
        appInfo.splitSourceDirs?.forEach { if (it != null) paths.add(it) }
        for (path in paths) {
            if (!path.startsWith("/data/")) continue
            try {
                java.util.zip.ZipFile(File(path)).use { zip ->
                    if (zip.getEntry("META-INF/xposed/module.prop") != null ||
                        zip.getEntry("assets/xposed_init") != null
                    ) {
                        return true
                    }
                }
            } catch (_: Throwable) {
                return null
            }
        }
        return false
    }

    /**
     * Returns true/false for a definitive verdict, or null when the APK could not be read
     * (transient I/O error, file replaced mid-scan). Null results must not be cached.
     */
    private fun scanModule(
        packageName: String,
        appInfo: ApplicationInfo,
        context: Context?,
        userHandle: UserHandle?,
        backend: HookBackend
    ): Boolean? {
        // 1. Fast manifest meta-data check (Classic Xposed & Modern LibXposed)
        // Hook-provided ApplicationInfo often lacks metaData. If the GET_META_DATA re-query also
        // fails, absence of metadata is unknown rather than proven, so a negative verdict from the
        // archive check alone must not be persisted.
        var metadataChecked = false
        try {
            val meta = if (appInfo.metaData != null) {
                metadataChecked = true
                appInfo.metaData
            } else {
                val resolved = resolveAppInfoSafely(packageName, context, userHandle, backend)
                if (resolved != null) metadataChecked = true
                resolved?.metaData
            }
            if (hasXposedMetadata(meta)) return true
        } catch (_: Throwable) {
        }

        // 2. Fast APK central directory inspection for modern LibXposed module.prop or classic xposed_init
        val archiveResult = hasXposedArchiveMarkers(appInfo) ?: return null
        if (archiveResult) return true

        // No archive markers, but metadata could not be inspected: report "unknown" so the
        // caller does not cache or persist a possibly false negative.
        if (!metadataChecked) return null
        return false
    }

    fun asyncWarmupRejectionCount(): Long = asyncWarmupRejections.get()

    fun getDetectedModulePackages(): Set<String> {
        val result = mutableSetOf<String>()
        for ((key, isModule) in apkModuleCache) {
            if (isModule) {
                val pkg = key.substringBefore('|')
                if (pkg.isNotEmpty()) {
                    result.add(pkg)
                }
            }
        }
        return result
    }

}
