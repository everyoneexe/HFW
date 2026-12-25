package dev.hfw.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Binder
import android.os.Handler
import android.os.IInterface
import android.os.RemoteCallbackList
import android.os.UserHandle
import android.os.UserManager
import dev.hfw.state.HideScope
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** One small daemon thread for overlay builds and delayed notifications. Stopped and restarted around hot reloads. */
internal object Work {
    private var exec: ScheduledThreadPoolExecutor? = null
    private val idleLock = Object()
    private var pending = 0
    private var running = 0
    private var generation = 0L
    private var accepting = true
    private val workerGeneration = ThreadLocal<Long>()

    @Synchronized
    private fun get(): ScheduledThreadPoolExecutor {
        val e = exec
        if (e != null && !e.isShutdown) return e
        return ScheduledThreadPoolExecutor(1) { r -> Thread(r, "hfw-work").apply { isDaemon = true } }
            .also { it.executeExistingDelayedTasksAfterShutdownPolicy = false; exec = it }
    }

    @Synchronized
    fun execute(task: () -> Unit): Boolean {
        val gen = synchronized(idleLock) {
            if (!accepting && workerGeneration.get() != generation) return false
            pending++
            generation
        }
        try {
            get().execute {
                if (begin(gen)) {
                    workerGeneration.set(gen)
                    try {
                        guard(task)
                    } finally {
                        complete()
                        workerGeneration.remove()
                    }
                }
            }
            return true
        } catch (t: Throwable) {
            discard(gen)
            HealthLog.event("work rejected", t)
            return false
        }
    }

    @Synchronized
    fun schedule(delayMs: Long, task: () -> Unit): Boolean {
        val gen = synchronized(idleLock) {
            if (!accepting && workerGeneration.get() != generation) return false
            generation
        }
        val runnable = Runnable {
            if (beginScheduled(gen)) {
                workerGeneration.set(gen)
                try {
                    guard(task)
                } finally {
                    complete()
                    workerGeneration.remove()
                }
            }
        }
        try {
            get().schedule(runnable, delayMs, TimeUnit.MILLISECONDS)
            return true
        } catch (t: Throwable) {
            HealthLog.event("scheduled work rejected", t)
            return false
        }
    }

    private fun begin(gen: Long): Boolean = synchronized(idleLock) {
        if (gen != generation) return false
        running++
        true
    }

    private fun beginScheduled(gen: Long): Boolean = synchronized(idleLock) {
        if (gen != generation) return false
        pending++
        running++
        true
    }

    private fun discard(gen: Long) = synchronized(idleLock) {
        if (gen == generation && pending > 0) {
            pending--
            if (pending == 0) idleLock.notifyAll()
        }
    }

    private fun complete() = synchronized(idleLock) {
        if (running > 0) running--
        if (pending > 0) pending--
        if (pending == 0) idleLock.notifyAll()
    }

    /** Waits for immediate work, including nested jobs. Delayed maintenance is counted once it starts. */
    fun awaitIdle(timeoutMs: Long): Boolean {
        val gen = synchronized(idleLock) { generation }
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        synchronized(idleLock) {
            while (true) {
                if (gen != generation) return false // stop() is cancellation, never proof of idleness
                if (pending == 0) return true
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) return false
                idleLock.wait(remaining / 1_000_000L, (remaining % 1_000_000L).toInt())
            }
        }
    }

    private fun guard(task: () -> Unit) {
        try {
            task()
        } catch (t: Throwable) {
            HealthLog.event("background work failed", t)
        }
    }

    @Synchronized
    fun start() {
        synchronized(idleLock) { accepting = true }
    }

    /** Stops external submissions but lets accepted workers finish and enqueue their nested work. */
    @Synchronized
    fun quiesce() {
        synchronized(idleLock) { accepting = false }
    }

    @Synchronized
    fun stop() {
        synchronized(idleLock) {
            accepting = false
            generation++
            // Queued work is discarded; running work remains accounted until complete().
            pending = running
            idleLock.notifyAll()
        }
        runCatching { exec?.shutdownNow() }
        exec = null
    }
}

/**
 * Turns state changes into the signals launchers react to (all through LauncherAppsImpl.mListeners, system_server side):
 *  - hide:  onPackageRemoved + onPackagesUnavailable (+ empty shortcut list) so OEM launchers purge icons from their DBs
 *  - show:  onPackageAdded + onPackagesAvailable (no onPackageChanged)
 *  - name/icon of a visible package: onPackageChanged + ACTION_PACKAGE_CHANGED broadcast
 *  - name/icon of a hidden package: nothing
 * A hide/show transition always wins over a simultaneous name change (one op, one signal type).
 */
internal object Notifier {
    private const val RECONCILIATION_DELAY_MS = 2_500L
    private const val RECONCILIATION_COOLDOWN_NANOS = 15_000_000_000L
    private const val UNCONFIRMED_TTL_MS = 10 * 60 * 1000L

    private val generation = AtomicLong()
    private val lastPulseNanos = ConcurrentHashMap<Int, Long>()

    /** name/icon changes a launcher has not asked about yet: (user, package) -> uptime ms of the announcement. */
    private val unconfirmed = ConcurrentHashMap<Pair<Int, String>, Long>()

    /** Like [unconfirmed], for packages that became visible again. Only these may be announced as added a second time. */
    private val unconfirmedShows = ConcurrentHashMap<Pair<Int, String>, Long>()

    /** Every recent name/icon announcement (uptime ms). A launcher that is restarted meanwhile may have missed it. */
    private val announced = ConcurrentHashMap<Pair<Int, String>, Long>()

    /** Announcements to repeat once a restarted launcher has loaded its list; it can still hold old icons in its cache. */
    private val afterRestart: MutableSet<Pair<Int, String>> = ConcurrentHashMap.newKeySet()
    private val profileCheckErrorLogged = AtomicBoolean(false)

    // What the last delivery to the launchers reached. A launcher that is registered but was not reached has not heard
    // about the change: its own app list stays out of date until the launcher is restarted.
    @Volatile private var lastRegistered = 0
    @Volatile private var lastReached = -1
    @Volatile private var lastReachAt = 0L
    @Volatile private var launcherStale = false

    /** Drops all queued work and returns the name/icon notifications (user -> packages) that were still waiting. */
    fun reset(): Map<Int, Set<String>> {
        generation.incrementAndGet()
        lastPulseNanos.clear()
        unconfirmed.clear()
        unconfirmedShows.clear()
        announced.clear()
        val waiting = afterRestart.toList()
        afterRestart.clear()
        profileCheckErrorLogged.set(false)
        launcherStale = false
        lastReached = -1
        synchronized(pendingChanged) {
            val dropped = HashMap<Int, LinkedHashSet<String>>()
            for ((userId, p) in pendingChanged) if (p.pkgs.isNotEmpty()) dropped[userId] = LinkedHashSet(p.pkgs)
            for ((userId, pkg) in waiting) dropped.getOrPut(userId) { LinkedHashSet() }.add(pkg)
            pendingChanged.clear()
            return dropped
        }
    }

    private fun recordReach(reached: Int) {
        lastReached = reached
        lastReachAt = System.currentTimeMillis()
        if (lastRegistered > 0 && reached == 0) launcherStale = true else if (reached > 0) launcherStale = false
    }

    fun launcherSyncJson(): org.json.JSONObject = org.json.JSONObject()
        .put("registered", lastRegistered)
        .put("reached", lastReached)
        .put("at", lastReachAt)
        .put("stale", launcherStale)

    /**
     * Re-enqueues show/change notifications that were lost during a reload that aborted.
     * Must be called after [reset] and after [Runtime.acceptingReload] is cleared.
     */
    fun repostPending(impl: Any, snapshot: Map<Int, Set<String>>, byId: Map<Int, UserHandle>) {
        for ((userId, pkgs) in snapshot) {
            val profile = byId[userId] ?: continue
            changed(impl, profile, pkgs.toList(), intentBroadcast = false)
        }
    }

    // ---- dispatch helpers --------------------------------------------------------------------------------------

    internal fun shouldDeliverNotification(
        taskGeneration: Long,
        currentGeneration: Long,
        reloadPending: Boolean,
        retired: Boolean = false,
    ): Boolean = taskGeneration == currentGeneration && !reloadPending && !retired

    /** Runs [task] on LauncherAppsImpl's own callback handler (serialized with the framework's broadcasts). */
    private fun post(impl: Any, delayMs: Long, task: () -> Unit) {
        val taskGeneration = generation.get()
        val handler = runCatching { Runtime.be().getObjectField(impl, "mCallbackHandler") as? Handler }.getOrNull()
        val run = Runnable {
            if (!shouldDeliverNotification(taskGeneration, generation.get(), Runtime.acceptingReload, Runtime.retired)) return@Runnable
            try {
                task()
            } catch (t: Throwable) {
                HealthLog.event("notification task failed", t)
            }
        }
        when {
            handler != null && delayMs <= 0 -> handler.post(run)
            handler != null -> handler.postDelayed(run, delayMs)
            delayMs <= 0 -> Work.execute { run.run() }
            else -> Work.schedule(delayMs) { run.run() }
        }
    }

    fun userHandles(impl: Any, fallback: UserHandle?): List<UserHandle> {
        val be = Runtime.be()
        val handles = LinkedHashSet<UserHandle>()
        if (fallback != null) handles.add(fallback)
        val token = Binder.clearCallingIdentity()
        try {
            try {
                val umInternal = be.getObjectField(impl, "mUserManagerInternal")
                val ids = if (umInternal != null) be.callMethod(umInternal, "getUserIds") as? IntArray else null
                if (ids != null) for (id in ids) (be.callStaticMethod(UserHandle::class.java, "of", id) as? UserHandle)?.let { handles.add(it) }
            } catch (_: Throwable) {
            }
            try {
                val um = be.getObjectField(impl, "mUm") as? UserManager
                if (um != null) {
                    (be.callMethod(um, "getUsers") as? List<*>)?.forEach { u ->
                        if (u == null) return@forEach
                        val id = be.getIntField(u, "id")
                        (be.callStaticMethod(UserHandle::class.java, "of", id) as? UserHandle)?.let { handles.add(it) }
                    }
                    um.userProfiles?.let { handles.addAll(it) }
                }
            } catch (_: Throwable) {
            }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
        return handles.toList()
    }

    /** Best effort: is [pkg] installed for [userId]? Unknown counts as "no", the requester's own user is handled by the caller. */
    fun installedIn(ctx: Context?, pkg: String, userId: Int): Boolean {
        if (ctx == null) return false
        val token = Binder.clearCallingIdentity()
        return try {
            Runtime.be().callMethod(ctx.packageManager, "getApplicationInfoAsUser", pkg, 0, userId) != null
        } catch (_: Throwable) {
            false
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    // ---- public signals ----------------------------------------------------------------------------------------

    /** Hide/show signals for [pkgs] in [profile]; direction is decided at send time from the current state. Sent twice for reliability. */
    fun hideShow(impl: Any, profile: UserHandle, pkgs: List<String>) {
        if (pkgs.isEmpty()) return
        post(impl, 0) { deliverHideShow(impl, profile, pkgs) }
        post(impl, RECONCILIATION_DELAY_MS) { deliverHideShow(impl, profile, pkgs) }
    }

    /** Like the other overload, for several profiles at once. [onDelivery] runs only if the first delivery is not dropped by a reload. */
    fun hideShow(impl: Any, changes: List<Pair<UserHandle, List<String>>>, onDelivery: () -> Unit) {
        post(impl, 0) {
            onDelivery()
            for ((profile, pkgs) in changes) deliverHideShow(impl, profile, pkgs)
        }
        post(impl, RECONCILIATION_DELAY_MS) { for ((profile, pkgs) in changes) deliverHideShow(impl, profile, pkgs) }
    }

    /** onPackageChanged (+ ACTION_PACKAGE_CHANGED) for visible packages whose name or icon changed. */
    fun changed(impl: Any, profile: UserHandle, pkgs: List<String>, intentBroadcast: Boolean = true) {
        if (pkgs.isEmpty()) return
        val now = android.os.SystemClock.uptimeMillis()
        val userId = userIdOf(profile, Runtime.be())
        // Only a custom name needs the launcher's answer: the launcher asks the framework for it and the hook gives it. An icon
        // changed through an overlay (Android 14+) reaches the launcher by itself, so waiting for an answer that never comes
        // only slowed the groups down and made every pulse announce the same packages again.
        val snap = StateStore.snapshot
        pkgs.forEach { if (android.os.Build.VERSION.SDK_INT < 34 || snap.labelOf(it, userId) != null) unconfirmed[userId to it] = now }
        pkgs.forEach { announced[userId to it] = now }
        val schedule: Boolean
        synchronized(pendingChanged) {
            val p = pendingChanged.getOrPut(userId) { Pending() }
            p.pkgs.addAll(pkgs)
            if (intentBroadcast) p.intent = true
            // a chain that stopped without a word (its task was dropped during a reload) is started again after a while
            schedule = !p.scheduled || now - p.since > STALE_CHAIN_MS
            p.scheduled = true
            p.since = now
        }
        // Packages wait here and go out in small groups. A package that changes again before its group is sent is still
        // one entry: the launcher reads the state when it handles the call, so only the final state matters.
        if (schedule) post(impl, SETTLE_MS) { sendNextGroup(impl, profile, userId) }
    }

    private class Pending { val pkgs = LinkedHashSet<String>(); var intent = false; var scheduled = false; var since = 0L }
    private val pendingChanged = HashMap<Int, Pending>()

    /** Sends one group, then the next one after [GROUP_GAP_MS], until nothing is left. */
    private fun sendNextGroup(impl: Any, profile: UserHandle, userId: Int) {
        val group: List<String>
        val intent: Boolean
        synchronized(pendingChanged) {
            val p = pendingChanged[userId] ?: return
            group = p.pkgs.take(GROUP_SIZE)
            if (group.isEmpty()) { p.scheduled = false; p.intent = false; return }
            p.pkgs.removeAll(group.toSet())
            // Consume the intent flag atomically: once true, every group sends the broadcast.
            intent = p.intent
            // Keep intent=true for subsequent groups so they also broadcast; only clear when the queue drains (above).
            p.since = android.os.SystemClock.uptimeMillis()
        }
        deliverChanged(impl, profile, group)
        if (intent) Work.execute { packageChangedIntent(group, profile) }
        // The next group follows after a fixed short gap. Waiting for the launcher to ask about the packages made a big batch
        // (an icon pack applied or removed in bulk) take several seconds per group, because a launcher often never asks.
        post(impl, GROUP_GAP_MS) { sendNextGroup(impl, profile, userId) }
    }

    /** A launcher asked about [pkg] itself: it has seen the change. */
    fun confirm(userId: Int, pkg: String) {
        unconfirmed.remove(userId to pkg)
        unconfirmedShows.remove(userId to pkg)
    }

    /**
     * A non-exempt caller asked for the full launcher list. After a short delay (so the launcher has finished loading)
     * re-announce hidden packages (reconciliation pulse) and name/icon changes nobody asked about yet.
     */
    fun pulse(impl: Any?, profile: UserHandle?, userId: Int) {
        if (impl == null || profile == null || Runtime.acceptingReload) return
        val now = System.nanoTime()
        val last = lastPulseNanos[userId] ?: 0L
        if (now - last < RECONCILIATION_COOLDOWN_NANOS) return
        lastPulseNanos[userId] = now
        post(impl, RECONCILIATION_DELAY_MS) {
            val snap = StateStore.snapshot
            val ctx = Runtime.contextOf(impl)
            if (ctx != null) Coordinator.ensureBootProbeAsync(ctx)
            val be = Runtime.be()
            val hideSupported = android.os.Build.VERSION.SDK_INT >= 30
            if (hideSupported) {
                val catPkgs = ModuleCache.packagesMatchingCategories(snap.autoHideCategories, ctx, listOf(userId))
                val hidden = snap.hiddenFor(userId, ModuleCache.getDetectedModulePackages(), catPkgs).filter { pkg ->
                    snap.shouldHideScope(pkg, userId, ModuleCache.isXposedModule(pkg, null, ctx, profile, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be))
                }
                if (hidden.isNotEmpty()) {
                    HealthLog.event("reconciliation pulse for user $userId (${hidden.size} hidden)")
                    deliverHideShow(impl, profile, hidden)
                }
            }
            val cutoff = android.os.SystemClock.uptimeMillis() - UNCONFIRMED_TTL_MS
            // Snapshot expired keys and their timestamps, then CAS-remove each so a concurrent
            // changed() that updated the timestamp after the snapshot is not removed.
            for (map in listOf(unconfirmed, unconfirmedShows, announced)) {
                val expired = map.entries.mapNotNull { e -> if (e.value < cutoff) e.key to e.value else null }
                for ((key, ts) in expired) map.remove(key, ts)
            }
            // Resets may intentionally leave no current rule at all. Retry those too, while the package is still installed.
            // Only a package that really became visible is announced as added again (Android 11+, where hiding exists).
            // For the others that would look like a new install, and the launcher could add them to the home screen.
            fun stillVisible(keys: Collection<Pair<Int, String>>) = keys.filter { (id, pkg) ->
                id == userId && installedIn(ctx, pkg, userId) &&
                    (!hideSupported || !snap.shouldHideScope(pkg, userId, ModuleCache.isXposedModule(pkg, null, ctx, profile, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be)))
            }.map { it.second }
            val shows = if (hideSupported) stillVisible(unconfirmedShows.keys) else emptyList()
            val changes = stillVisible(unconfirmed.keys) - shows.toSet()
            if (shows.isNotEmpty() || changes.isNotEmpty()) {
                HealthLog.event("re-announcing ${shows.size} shown and ${changes.size} changed package(s) for user $userId")
                if (shows.isNotEmpty()) deliverHideShow(impl, profile, shows)
                if (changes.isNotEmpty()) deliverChanged(impl, profile, changes)
            }
            repeatAfterRestart(impl, profile, userId, ::stillVisible)
        }
    }

    /** Repeats what a restarted launcher may have missed, once it listens again; until then the packages stay queued. */
    private fun repeatAfterRestart(
        impl: Any,
        profile: UserHandle,
        userId: Int,
        visible: (Collection<Pair<Int, String>>) -> List<String>,
    ) {
        val waiting = afterRestart.filter { it.first == userId }
        if (waiting.isEmpty()) return
        if (forEachListener(impl, profile, "onPackageChanged", launcherOnly = true) {} == 0) {
            lastPulseNanos.remove(userId) // another app asked for the list first: let the launcher's own query pulse again
            return
        }
        afterRestart.removeAll(waiting.toSet())
        val pkgs = visible(waiting)
        if (pkgs.isEmpty()) return
        HealthLog.event("repeating ${pkgs.size} change(s) for the restarted launcher (user $userId)")
        changed(impl, profile, pkgs, intentBroadcast = false)
    }

    // ---- delivery ----------------------------------------------------------------------------------------------

    private fun listenersOf(impl: Any): RemoteCallbackList<*>? =
        runCatching { Runtime.be().getObjectField(impl, "mListeners") as? RemoteCallbackList<*> }.getOrNull()

    /** Android 15 changed isEnabledProfileOf from (listeningUser, target, debug) to (cookie, target, debug). */
    internal fun profileCheckArguments(
        sdk: Int,
        cookie: Any,
        listeningUser: Any?,
        target: Any,
        callbackName: String,
    ): Array<Any?>? = when {
        sdk >= 35 -> arrayOf(cookie, target, callbackName)
        // SDK 28–34: (listeningUser, target, debugMsg)
        sdk >= 28 && listeningUser != null -> arrayOf(listeningUser, target, callbackName)
        // SDK 26–27: (target, listeningUser, debugMsg) — the platform reversed these arguments
        listeningUser != null -> arrayOf(target, listeningUser, callbackName)
        else -> null
    }

    /** The listener's own user: the cookie is a BroadcastCookie with a `user` field (a bare UserHandle on old releases). */
    private fun cookieUser(be: HookBackend, cookie: Any): UserHandle? =
        (cookie as? UserHandle) ?: runCatching { be.getObjectField(cookie, "user") as? UserHandle }.getOrNull()

    /**
     * The rule the framework applies, done here instead of calling its private isEnabledProfileOf (which fails on some
     * releases): a listener gets the callback when it runs in the same user, or in the same profile group, as [profile].
     */
    private fun sameProfileGroup(be: HookBackend, impl: Any, cookie: Any, profile: UserHandle): Boolean? {
        val listenerUser = cookieUser(be, cookie) ?: return null
        val listenerId = userIdOf(listenerUser, be)
        val targetId = userIdOf(profile, be)
        if (listenerId == targetId) return true
        val um = Runtime.contextOf(impl)?.getSystemService(UserManager::class.java) ?: return null
        return runCatching { be.callMethod(um, "isSameProfileGroup", listenerId, targetId) as? Boolean }.getOrNull()
    }

    private fun isEnabledProfile(be: HookBackend, impl: Any, cookie: Any, profile: UserHandle, callbackName: String): Boolean? {
        sameProfileGroup(be, impl, cookie, profile)?.let { return it }
        // Second opinion from the framework itself, for the case where the cookie's user could not be read.
        val listeningUser = if (android.os.Build.VERSION.SDK_INT < 35) cookieUser(be, cookie) else null
        val args = profileCheckArguments(android.os.Build.VERSION.SDK_INT, cookie, listeningUser, profile, callbackName)
        if (args == null) {
            profileCheckFailed("cookie ${cookie.javaClass.name} has no readable user")
            return null
        }
        val result = runCatching { be.callMethod(impl, "isEnabledProfileOf", *args) as? Boolean }
        result.exceptionOrNull()?.let { profileCheckFailed("isEnabledProfileOf threw ${it.javaClass.simpleName}: ${it.message}") }
        return result.getOrNull()
    }

    private fun profileCheckFailed(detail: String) {
        if (profileCheckErrorLogged.compareAndSet(false, true)) {
            HealthLog.event("launcher listener profile check unavailable ($detail); affected notifications are skipped")
        }
    }

    /** Runs [action] for every launcher listener the callback is meant for; returns how many it ran for. */
    private inline fun forEachListener(impl: Any, profile: UserHandle, callbackName: String, launcherOnly: Boolean = false, action: (IInterface) -> Unit): Int {
        val listeners = listenersOf(impl) ?: run {
            HealthLog.event("LauncherAppsImpl.mListeners not found")
            return 0
        }
        val be = Runtime.be()
        var reached = 0
        // The framework iterates mListeners under synchronized(mListeners); beginBroadcast() twice at once throws.
        synchronized(listeners) {
            val count = listeners.beginBroadcast()
            lastRegistered = count
            try {
                for (i in 0 until count) {
                    val listener = listeners.getBroadcastItem(i) as? IInterface ?: continue
                    val cookie = runCatching { listeners.getBroadcastCookie(i) }.getOrNull()
                    if (cookie == null) {
                        profileCheckFailed("listener cookie missing")
                        continue
                    }
                    val allowed = isEnabledProfile(be, impl, cookie, profile, callbackName)
                    if (allowed != true) {
                        if (allowed == null) profileCheckFailed("check gave no answer")
                        continue
                    }
                    // Hide/show signals send fake package add/remove events that only launchers understand.
                    // Other apps (package managers, app-ops tools) may crash on them.
                    if (launcherOnly) {
                        val uid = listenerUid(be, cookie)
                        if (uid == null || !Callers.isLauncher(uid)) continue
                    }
                    action(listener)
                    reached++
                }
            } finally {
                listeners.finishBroadcast()
            }
        }
        return reached
    }

    /** Extracts the calling uid from a LauncherAppsImpl listener cookie (PackageCallbackGroup). */
    private fun listenerUid(be: HookBackend, cookie: Any): Int? =
        runCatching { be.getIntField(cookie, "mCallingUid") }.getOrNull()
            ?: runCatching { be.getIntField(cookie, "callingUid") }.getOrNull()

    private fun deliverHideShow(impl: Any, profile: UserHandle, pkgs: List<String>) {
        val be = Runtime.be()
        val ctx = Runtime.contextOf(impl)
        val userId = userIdOf(profile, be)
        val snap = StateStore.snapshot
        val (hidden, shown) = pkgs.distinct().partition { pkg ->
            snap.shouldHideScope(pkg, userId, ModuleCache.isXposedModule(pkg, null, ctx, profile, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be))
        }
        val emptySlice = if (hidden.isNotEmpty()) runCatching {
            be.callStaticMethod(Class.forName("android.content.pm.ParceledListSlice"), "emptyList")
        }.getOrNull() else null
        // Register shown packages for retry BEFORE dispatching callbacks so a concurrent
        // confirm() from LauncherHook does not get overwritten. putIfAbsent preserves the
        // original timestamp: a retry that re-delivers must not renew its own TTL.
        if (shown.isNotEmpty()) {
            val now = android.os.SystemClock.uptimeMillis()
            for (pkg in shown) unconfirmedShows.putIfAbsent(userId to pkg, now)
        }
        val reached = forEachListener(impl, profile, "onPackageChanged", launcherOnly = true) { listener ->
            if (hidden.isNotEmpty()) {
                for (pkg in hidden) {
                    runCatching { be.callMethod(listener, "onPackageRemoved", profile, pkg) }
                        .onFailure { HealthLog.event("onPackageRemoved($pkg) failed: ${it.message}") }
                    if (emptySlice != null) runCatching { be.callMethod(listener, "onShortcutChanged", profile, pkg, emptySlice) }
                }
                runCatching { be.callMethod(listener, "onPackagesUnavailable", profile, hidden.toTypedArray(), false) }
                    .onFailure { HealthLog.event("onPackagesUnavailable failed: ${it.message}") }
            }
            if (shown.isNotEmpty()) {
                for (pkg in shown) {
                    runCatching { be.callMethod(listener, "onPackageAdded", profile, pkg) }
                        .onFailure { HealthLog.event("onPackageAdded($pkg) failed: ${it.message}") }
                }
                runCatching { be.callMethod(listener, "onPackagesAvailable", profile, shown.toTypedArray(), false) }
                    .onFailure { HealthLog.event("onPackagesAvailable failed: ${it.message}") }
            }
        }
        // Steady-state pulses that only repeat "still hidden" stay quiet; anything new, or nobody reached, is logged.
        if (shown.isNotEmpty() || reached == 0) {
            HealthLog.event("hide/show: ${hidden.size} hidden, ${shown.size} shown, $reached listener(s) reached")
        }
        recordReach(reached)
    }

    private fun deliverChanged(impl: Any, profile: UserHandle, pkgs: List<String>) {
        val be = Runtime.be()
        var delivered = 0
        val began = android.os.SystemClock.uptimeMillis()
        val reached = forEachListener(impl, profile, "onPackageChanged") { listener ->
            for (pkg in pkgs) {
                runCatching { be.callMethod(listener, "onPackageChanged", profile, pkg) }
                    .onSuccess { delivered++ }
                    .onFailure { HealthLog.event("onPackageChanged($pkg) failed: ${it.message}") }
            }
        }
        HealthLog.event("onPackageChanged: ${pkgs.size} package(s), $delivered call(s), ${android.os.SystemClock.uptimeMillis() - began} ms")
        recordReach(reached)
    }

    /** What PackageManagerService sends after a component/app change; Settings and many apps reload their lists on it. */
    @SuppressLint("WrongConstant") // Hidden framework flag required for background launcher delivery.
    private fun packageChangedIntent(pkgs: List<String>, profile: UserHandle) {
        val ctx = Runtime.contextOf(null) ?: return
        val be = Runtime.be()
        val userId = userIdOf(profile, be)
        val pm = ctx.packageManager
        var sent = 0
        for (pkg in pkgs) {
            val ai = runCatching { be.callMethod(pm, "getApplicationInfoAsUser", pkg, 0, userId) as? ApplicationInfo }.getOrNull()
                ?: if (userId == 0) runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() else null
            val uid = ai?.uid ?: continue
            val intent = Intent(Intent.ACTION_PACKAGE_CHANGED, Uri.fromParts("package", pkg, null))
                .putExtra(Intent.EXTRA_UID, uid)
                .putExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST, arrayOf(pkg))
                .putExtra(Intent.EXTRA_DONT_KILL_APP, true)
                .addFlags(0x01000000) // FLAG_RECEIVER_INCLUDE_BACKGROUND (hidden constant)
            runCatching { be.callMethod(ctx, "sendBroadcastAsUser", intent, profile) }
                .onSuccess { sent++ }
                .onFailure { HealthLog.event("ACTION_PACKAGE_CHANGED for $pkg failed: ${it.message}") }
        }
        HealthLog.event("ACTION_PACKAGE_CHANGED broadcast for $sent package(s)")
    }

    // ---- launcher restart --------------------------------------------------------------------------------------------

    private val lastRestartNanos = ConcurrentHashMap<Int, Long>()

    /** The user whose launcher shows the apps of [userId]: the profile parent, or null when there is none or it is unknown. */
    fun profileParentOf(impl: Any, userId: Int): Int? {
        val be = Runtime.be()
        val ctx = Runtime.contextOf(impl) ?: return null
        val token = Binder.clearCallingIdentity()
        return try {
            val um = ctx.getSystemService(Context.USER_SERVICE) as? UserManager
            um?.let { be.callMethod(it, "getProfileParent", userId) }?.let { be.getIntField(it, "id") }
        } catch (_: Throwable) {
            null
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    /**
     * Force-stops the default launcher of [userId] so it restarts and reads fresh data from the hook.
     * Automatic restarts are limited to one per minute per user to prevent restart loops; one that was [requested] always runs.
     * Returns true when the launcher was actually restarted.
     */
    fun restartDefaultLauncher(impl: Any, userId: Int, requested: Boolean): Boolean {
        val be = Runtime.be()
        val now = System.nanoTime()
        if (!requested && LauncherRestart.coolingDown(lastRestartNanos[userId], now)) {
            HealthLog.event("launcher restart skipped (cooldown, user $userId)")
            return false
        }
        val ctx = Runtime.contextOf(impl) ?: return false
        val launcherPkg = resolveDefaultLauncherPkg(ctx, userId, be) ?: return false
        val token = android.os.Binder.clearCallingIdentity()
        return try {
            val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE)
            be.callMethod(am, "forceStopPackageAsUser", launcherPkg, userId)
            lastRestartNanos[userId] = now
            launcherRestarted(impl, userId)
            HealthLog.event("launcher restarted: $launcherPkg (user $userId)")
            true
        } catch (t: Throwable) {
            HealthLog.event("launcher restart failed: ${t.message}")
            false
        } finally {
            android.os.Binder.restoreCallingIdentity(token)
        }
    }

    /** The new launcher process reads the live list by itself, but not the changes announced while it was down. */
    private fun launcherRestarted(impl: Any, launcherUser: Int) {
        launcherStale = false
        val users = (announced.keys + unconfirmedShows.keys).map { it.first }
        val shown = LauncherRestart.usersShownBy(launcherUser, users) { profileParentOf(impl, it) }
        unconfirmedShows.keys.removeAll { it.first in shown }
        for (key in announced.keys) if (key.first in shown && announced.remove(key) != null) afterRestart.add(key)
        for (userId in shown) lastPulseNanos.remove(userId)
    }

    private fun resolveDefaultLauncherPkg(ctx: android.content.Context, userId: Int, be: HookBackend): String? {
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        val token = android.os.Binder.clearCallingIdentity()
        return try {
            val ri = be.callMethod(ctx.packageManager, "resolveActivityAsUser", home, 0, userId) as? android.content.pm.ResolveInfo
            ri?.activityInfo?.takeIf { LauncherRestart.mayForceStop(it.packageName, it.name) }?.packageName
        } catch (_: Throwable) {
            null
        } finally {
            android.os.Binder.restoreCallingIdentity(token)
        }
    }

    private const val SETTLE_MS = 1_200L
    private const val GROUP_SIZE = 20
    private const val GROUP_GAP_MS = 300L
    private const val STALE_CHAIN_MS = 30_000L
}
