package dev.hfw.core

import android.content.Context
import android.os.Binder
import android.os.Build
import android.os.Process
import android.os.UserHandle
import dev.hfw.state.HideScope
import org.json.JSONObject
import dev.hfw.state.Overlay
import dev.hfw.state.StateData
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Runs after a state update was persisted and published: decides which launcher signals the change needs
 * (see [Notifier] for the matrix) and which icon overlays must be built or removed, then does it off the Binder thread.
 */
internal object Coordinator {
    /** Serializes a state mutation with enqueueing its side effects; StateStore's own lock only covers the file/snapshot. */
    internal val stateMutationLock = Any()

    @Volatile
    private var removalInProgress = false

    private const val PENDING_REMOVE = "dev.hfw.pending_overlay_remove"
    private const val PENDING_REAPPLY = "dev.hfw.pending_overlay_reapply"
    private const val PENDING_RETRY = "dev.hfw.pending_overlay_retry"

    private val overlays = IconOverlays()

    private fun deferPending(kind: String, uid: Int, pkg: String) {
        val props = System.getProperties()
        synchronized(props) {
            val next = HashMap<String, String>()
            (props[kind] as? Map<*, *>)?.forEach { (k, v) ->
                if (k is String && v is String) next[k] = v
            }
            next["$uid|$pkg"] = "1"
            props[kind] = next
        }
    }

    private fun clearPending(kind: String, uid: Int, pkg: String) {
        val props = System.getProperties()
        synchronized(props) {
            val current = props[kind] as? Map<*, *> ?: return@synchronized
            val next = HashMap<String, String>()
            current.forEach { (k, v) -> if (k is String && v is String && k != "$uid|$pkg") next[k] = v }
            if (next.isEmpty()) props.remove(kind) else props[kind] = next
        }
    }

    private fun drainPending(kind: String): List<Pair<Int, String>> {
        val props = System.getProperties()
        val values = synchronized(props) {
            val current = props.remove(kind) as? Map<*, *> ?: return emptyList()
            current.keys.filterIsInstance<String>()
        }
        return values.mapNotNull { key ->
            val uid = key.substringBefore('|').toIntOrNull() ?: return@mapNotNull null
            val pkg = key.substringAfter('|', "")
            if (pkg.isEmpty()) null else uid to pkg
        }
    }

    /**
     * Everything that registers or removes overlays holds this lock. The probe only ever *tries* it: if an icon job is running
     * that job produces the proof itself (see [syncProbeFromRealOverlay]), so the probe never waits behind a long batch.
     */
    private val overlayLock = ReentrantLock()
    private val resetRetryCounts = java.util.concurrent.ConcurrentHashMap<Pair<Int, String>, Int>()

    private const val PROBE_TIMEOUT_MS = 3000L
    private const val PROBE_ATTEMPTS = 6
    private const val PROBE_RETRY_BASE_MS = 1000L
    private const val PROBE_RETRY_MAX_MS = 8000L
    /** Delay before force-stopping the launcher; long enough for the immediate hide/show callbacks to reach it. */
    private const val RESTART_DELAY_MS = 500L

    /** A conclusive probe result exists for this boot (or the retries ran out). */
    private val bootProbeDone = AtomicBoolean(false)
    private val bootProbeScheduled = AtomicBoolean(false)

    /** Supervisor: runs the attempts and their retries, one at a time. The probe itself runs on [probeWorker] so it can be abandoned on a timeout. */
    // Both pools let their threads die when idle: on a hot reload this object is loaded again by a new class loader, and the old
    // generation's pools must not leave a parked thread behind for every reload (the module is never told to shut them down).
    private val probeScheduler = ScheduledThreadPoolExecutor(1) { r -> Thread(r, "hfw-probe").apply { isDaemon = true } }.apply {
        setKeepAliveTime(20, TimeUnit.SECONDS)
        allowCoreThreadTimeOut(true)
        executeExistingDelayedTasksAfterShutdownPolicy = false
    }
    private val probeWorker = Executors.newCachedThreadPool { r -> Thread(r, "hfw-probe-io").apply { isDaemon = true } }

    @Volatile
    var lastProbe: IconOverlays.ProbeReport? = null
        private set

    val overlaysSupported: Boolean get() = overlays.supported
    val overlaysBlocked: Boolean get() = overlays.blocked
    val overlayLast: Int get() = overlays.lastResult

    fun moduleStatus(): Triple<Boolean, Int, Int> = overlays.readModuleStatus()

    /**
     * Starts the boot-time probe (once per boot). It runs as early as the hook is loaded, i.e. while the system boots and
     * before BOOT_COMPLETED, and retries with a short back-off while the system services it needs are not up yet.
     * Cheap to call repeatedly: it returns at once when a result exists or an attempt is already scheduled.
     */
    fun ensureBootProbeAsync(ctx: Context) {
        if (Build.VERSION.SDK_INT < 34 || StateStore.wiped) return
        if (bootProbeDone.get() || lastProbe?.state == "ok") return
        if (!bootProbeScheduled.compareAndSet(false, true)) return
        probeScheduler.execute { bootProbeAttempt(ctx, 0) }
    }

    private fun bootProbeAttempt(ctx: Context, attempt: Int) {
        if (bootProbeDone.get() || lastProbe?.state == "ok") return
        val last = attempt + 1 >= PROBE_ATTEMPTS
        val report = runCatching { probeOnce(ctx) }.onFailure { HealthLog.event("icon probe crashed", it) }.getOrNull()
        // ok and a SELinux block are conclusive at once; any other failure may be a half-started system, so it only counts on the last attempt
        val conclusive = report != null && (report.state == "ok" || report.state == "blocked" || last)
        if (conclusive) {
            lastProbe = report
            bootProbeDone.set(true)
            HealthLog.event("icon probe: ${report!!.state} (${report.cause}, attempt ${attempt + 1}, enforcing=${report.enforcing}, marker=${report.markerPresent})" + if (report.detail.isEmpty()) "" else " - ${report.detail}")
            return
        }
        if (!last) {
            val delay = minOf(PROBE_RETRY_BASE_MS shl attempt, PROBE_RETRY_MAX_MS)
            probeScheduler.schedule({ bootProbeAttempt(ctx, attempt + 1) }, delay, TimeUnit.MILLISECONDS)
        } else {
            // never got to run (services missing / icon jobs kept the lock): leave the state unknown and let a later reconciliation try again
            HealthLog.event("icon probe could not run after $PROBE_ATTEMPTS attempts; will retry later")
            bootProbeScheduled.set(false)
        }
    }

    /** One probe attempt: null when it could not run (system not ready, or an icon job is running). */
    private fun probeOnce(ctx: Context): IconOverlays.ProbeReport? {
        if (!overlayLock.tryLock()) return null
        try {
            val why = overlays.notReadyReason(ctx)
            if (why != null) {
                HealthLog.event("icon probe waiting: $why")
                return null
            }
            val fut = probeWorker.submit<IconOverlays.ProbeReport> { overlays.probe(ctx, 0) }
            return try {
                fut.get(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                fut.cancel(true)
                runCatching { overlays.clearProbe(ctx) }
                overlays.report(ctx, "failed", "other", "Probe timed out")
            } catch (t: ExecutionException) {
                overlays.report(ctx, "failed", "other", (t.cause ?: t).let { it.message ?: it.toString() })
            }
        } finally {
            overlayLock.unlock()
        }
    }

    /** A real overlay attempt is the best proof there is: it updates the probe result without any extra work. */
    private fun syncProbeFromRealOverlay(ctx: Context) {
        if (overlays.lastResult == 1 && lastProbe?.state != "ok") {
            lastProbe = overlays.report(ctx, "ok", "none", "")
            bootProbeDone.set(true)
        } else if (overlays.blocked && lastProbe?.state != "blocked") {
            val r = overlays.report(ctx, "blocked", "selinux", "Icon overlay blocked")
            // permissive SELinux does not block anything: whatever failed, it was not the module
            lastProbe = if (r.enforcing) r else r.copy(cause = "other")
            bootProbeDone.set(true)
        }
    }

    fun afterUpdate(u: StateStore.Update, impl: Any?, requester: UserHandle?) {
        flushPendingWork()
        if (impl == null) {
            // No LauncherAppsImpl captured yet: names and hiding already apply to every query; only the live signal is missing.
            HealthLog.event("update applied (rev ${u.after.rev}) but no LauncherAppsImpl instance to notify yet")
        }
        val be = Runtime.be()
        val ctx = Runtime.contextOf(impl)
        val user = requester ?: Process.myUserHandle()
        val handles = if (impl != null) Notifier.userHandles(impl, user) else listOf(user)
        val byId = LinkedHashMap<Int, UserHandle>()
        for (h in handles) byId[userIdOf(h, be)] = h
        val requesterId = userIdOf(user, be)
        for (uid in u.before.icons.keys + u.after.icons.keys) {
            if (uid !in byId) {
                runCatching { be.callStaticMethod(UserHandle::class.java, "of", uid) as? UserHandle }
                    .getOrNull()?.let { byId[uid] = it }
            }
        }
        val d = u.diff
        val before = u.before
        val after = u.after
        // Loads the persisted verdicts before the transition below reads the detected modules.
        if (after.autoHide && !before.autoHide && ctx != null) ModuleCache.onAutoHideEnabled(ctx, be)

        val moduleVerdicts = HashMap<Pair<Int, String>, Boolean>()
        fun isModule(id: Int, pkg: String, profile: UserHandle) =
            moduleVerdicts.getOrPut(id to pkg) { ModuleCache.isXposedModule(pkg, null, ctx, profile, be) }
        val categoryMasks = HashMap<Pair<Int, String>, Int>()
        fun catMask(id: Int, pkg: String, profile: UserHandle) =
            categoryMasks.getOrPut(id to pkg) { ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be) }

        val hideSupported = android.os.Build.VERSION.SDK_INT >= 30
        val hideShow = LinkedHashMap<Int, MutableList<String>>()
        // Users with a real hide/show change; a mere re-announcement must not trigger the automatic restart.
        val changedUsers = LinkedHashSet<Int>()
        val transitioned = HashSet<Pair<Int, String>>()
        val widgetRefresh = LinkedHashSet<Pair<Int, String>>()
        if (hideSupported) {
            // 1) hide / show transitions (explicit changes, plus every detected module or category match when auto-hide flipped)
            val candidates = LinkedHashSet<Pair<Int, String>>(d.hide)
            if (d.autoChanged) {
                for (pkg in ModuleCache.getDetectedModulePackages()) for (id in byId.keys) {
                    // A user without the app has nothing to update, and must not get their launcher restarted.
                    if (Notifier.installedIn(ctx, pkg, id)) candidates.add(id to pkg)
                }
            }
            if (before.hideWidgets != after.hideWidgets) {
                for ((uid, pkgs) in after.hide) for (pkg in pkgs.keys) candidates.add(uid to pkg)
                for ((uid, pkgs) in after.hideScopes) for (pkg in pkgs.keys) candidates.add(uid to pkg)
            }
            val needModule = before.autoHide || after.autoHide
            for ((id, pkg) in candidates) {
                val profile = byId[id] ?: continue
                val mod = if (needModule) isModule(id, pkg, profile) else false
                val cat = catMask(id, pkg, profile)
                if (before.shouldHideScope(pkg, id, mod, HideScope.LAUNCHER, cat) != after.shouldHideScope(pkg, id, mod, HideScope.LAUNCHER, cat)) {
                    hideShow.getOrPut(id) { ArrayList() }.add(pkg)
                    transitioned.add(id to pkg)
                    changedUsers.add(id)
                } else if (before.shouldHideScope(pkg, id, mod, HideScope.WIDGETS, cat) != after.shouldHideScope(pkg, id, mod, HideScope.WIDGETS, cat)) {
                    widgetRefresh.add(id to pkg)
                }
            }

            // 2) explicit refresh requests repeat the removal of hidden packages. Visible ones only get a change signal
            //    (steps 3 and 4): onPackageAdded looks like a new install, and launchers that add new apps to the home
            //    screen would then put every customized app there. A lost entry comes back with the launcher restart.
            for (pkg in u.refresh) for ((id, profile) in byId) {
                if (id != requesterId && !Notifier.installedIn(ctx, pkg, id)) continue
                if (!after.shouldHideScope(pkg, id, isModule(id, pkg, profile), HideScope.LAUNCHER, catMask(id, pkg, profile))) continue
                hideShow.getOrPut(id) { ArrayList() }.add(pkg)
                transitioned.add(id to pkg)
            }
        }

        // 3) icon work first: the overlay must exist before launchers are told
        val iconWork = LinkedHashSet<String>()
        for (pkg in d.icons) if ((after.apps[pkg]?.iconRev ?: 0L) > 0L) iconWork.add(pkg)
        if (u.force) for (pkg in u.refresh) if ((after.apps[pkg]?.iconRev ?: 0L) > 0L) iconWork.add(pkg)
        val removals = u.overlayRemove + LegacyIconTransitions.globalResets(before, after, d.icons)

        val userIconWork = LinkedHashSet<Pair<Int, String>>()
        for ((uid, pkg) in d.iconUsers) if ((after.icons[uid]?.get(pkg)?.iconRev ?: 0L) > 0L) userIconWork.add(uid to pkg)
        if (u.force) for (pkg in u.refresh) for ((uid, m) in after.icons) if ((m[pkg]?.iconRev ?: 0L) > 0L) userIconWork.add(uid to pkg)
        val userRemovals = u.overlayRemoveUsers + LegacyIconTransitions.profileResets(before, after, d.iconUsers)

        // 4) name signals for visible packages that need no overlay work (hide/show transitions win)
        val nameCandidates = LinkedHashSet<String>()
        nameCandidates.addAll(d.names)
        nameCandidates.addAll(d.icons)
        nameCandidates.addAll(u.refresh)
        val nameSignals = LinkedHashMap<Int, MutableList<String>>()
        for (pkg in nameCandidates) {
            if (pkg in iconWork || pkg in removals) continue
            for ((id, profile) in byId) {
                if ((id to pkg) in transitioned || (id to pkg) in userIconWork || (id to pkg) in userRemovals) continue
                if (id != requesterId && !Notifier.installedIn(ctx, pkg, id)) continue
                if (hideSupported && after.shouldHideScope(pkg, id, isModule(id, pkg, profile), HideScope.LAUNCHER, catMask(id, pkg, profile))) continue
                if (after.apps[pkg] == null && after.labelOf(pkg, id) == null && pkg !in u.refresh) continue
                nameSignals.getOrPut(id) { ArrayList() }.add(pkg)
            }
        }
        for ((id, pkg) in d.nameUsers) {
            if (pkg in iconWork || pkg in removals || (id to pkg) in transitioned || (id to pkg) in userIconWork || (id to pkg) in userRemovals) continue
            val profile = byId[id] ?: continue
            if (id != requesterId && !Notifier.installedIn(ctx, pkg, id)) continue
            if (hideSupported && after.shouldHideScope(pkg, id, isModule(id, pkg, profile), HideScope.LAUNCHER, catMask(id, pkg, profile))) continue
            val list = nameSignals.getOrPut(id) { ArrayList() }
            if (pkg !in list) list.add(pkg)
        }
        // Re-announce packages whose WIDGETS scope flipped without a LAUNCHER transition so launchers drop cached widgets.
        // Defer packages with pending overlay work until after runOverlayJob finishes.
        val deferredWidgetSignals = LinkedHashSet<Pair<Int, String>>()
        for ((id, pkg) in widgetRefresh) {
            if ((id to pkg) in transitioned) continue
            val profile = byId[id] ?: continue
            if (id != requesterId && !Notifier.installedIn(ctx, pkg, id)) continue
            if (after.shouldHideScope(pkg, id, isModule(id, pkg, profile), HideScope.LAUNCHER, catMask(id, pkg, profile))) {
                hideShow.getOrPut(id) { ArrayList() }.add(pkg)
                transitioned.add(id to pkg)
                changedUsers.add(id)
            } else if (pkg in iconWork || pkg in removals || (id to pkg) in userIconWork || (id to pkg) in userRemovals) {
                deferredWidgetSignals.add(id to pkg)
            } else {
                val list = nameSignals.getOrPut(id) { ArrayList() }
                if (pkg !in list) list.add(pkg)
            }
        }

        if (impl != null) {
            for ((id, pkgs) in hideShow) byId[id]?.let { profile ->
                val immediate = pkgs.filterTo(ArrayList()) { pkg ->
                    !hasOverlayWork(id, pkg, iconWork, removals, userIconWork, userRemovals)
                }
                if (immediate.isNotEmpty()) Notifier.hideShow(impl, profile, immediate)
            }
            for ((id, pkgs) in nameSignals) byId[id]?.let { Notifier.changed(impl, it, pkgs) }
        }
        // Auto-restart launcher after user-initiated hide/show changes, or when explicitly requested.
        val requestedUsers = if (u.restartLauncher) u.restartUsers.ifEmpty { setOf(requesterId) } else emptySet()
        if (impl != null) scheduleRestart(impl, requestedUsers, after.autoRestartLauncher, changedUsers.toList())
        val deferredHideShow = LinkedHashMap<Int, List<String>>()
        if (impl != null) {
            for ((id, pkgs) in hideShow) {
                val deferred = pkgs.filter { hasOverlayWork(id, it, iconWork, removals, userIconWork, userRemovals) }
                if (deferred.isNotEmpty()) deferredHideShow[id] = deferred
            }
        }
        if (iconWork.isNotEmpty() || removals.isNotEmpty() || userIconWork.isNotEmpty() || userRemovals.isNotEmpty()) {
            Work.execute {
                runOverlayJob(u, impl, user, byId, requesterId, iconWork.toList(), removals, userIconWork.toList(), userRemovals, u.force, transitioned, deferredWidgetSignals)
            }
            if (deferredHideShow.isNotEmpty() && impl != null) {
                Work.execute {
                    for ((id, pkgs) in deferredHideShow) byId[id]?.let { Notifier.hideShow(impl, it, pkgs) }
                }
            }
        }
        // Category-derived transitions also run after icon work, so a shown launcher never reads the default icon early.
        val catUnion = before.autoHideCategories or after.autoHideCategories
        if (impl != null && hideSupported && d.autoChanged && dev.hfw.state.HideCategory.active(catUnion)) {
            val handledTransitioned = transitioned.toSet()
            val handledWidgets = widgetRefresh.toSet()
            val needModule = before.autoHide || after.autoHide
            Work.execute {
                val catPkgs = ModuleCache.packagesMatchingCategories(catUnion, ctx, byId.keys)
                if (catPkgs.isEmpty()) return@execute
                val catHideShow = LinkedHashMap<Int, MutableList<String>>()
                val catWidgetRefresh = LinkedHashMap<Int, MutableList<String>>()
                for (pkg in catPkgs) {
                    for ((id, profile) in byId) {
                        val key = id to pkg
                        if (key in handledTransitioned || key in handledWidgets) continue
                        // catPkgs is the union over all users
                        if (!Notifier.installedIn(ctx, pkg, id)) continue
                        val mod = if (needModule) ModuleCache.isXposedModule(pkg, null, ctx, profile, be) else false
                        val cat = ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be)
                        if (before.shouldHideScope(pkg, id, mod, HideScope.LAUNCHER, cat) != after.shouldHideScope(pkg, id, mod, HideScope.LAUNCHER, cat)) {
                            catHideShow.getOrPut(id) { ArrayList() }.add(pkg)
                        } else if (before.shouldHideScope(pkg, id, mod, HideScope.WIDGETS, cat) != after.shouldHideScope(pkg, id, mod, HideScope.WIDGETS, cat)) {
                            catWidgetRefresh.getOrPut(id) { ArrayList() }.add(pkg)
                        }
                    }
                }
                for ((id, pkgs) in catHideShow) byId[id]?.let { Notifier.hideShow(impl, it, pkgs) }
                for ((id, pkgs) in catWidgetRefresh) byId[id]?.let { Notifier.changed(impl, it, pkgs) }
                // An explicit request was already scheduled above. If that restart ran first, the cooldown skips this one;
                // the launcher then already read the new state, which was published before any of this work.
                scheduleRestart(impl, requestedUsers = emptySet(), after.autoRestartLauncher, catHideShow.keys.toList())
            }
        }
    }

    /**
     * Restarts the launchers that show the apps of [requestedUsers] and, when [auto], of [changedUsers].
     * Runs on the ordered worker, so overlay jobs queued before it are finished by then.
     */
    private fun scheduleRestart(impl: Any, requestedUsers: Set<Int>, auto: Boolean, changedUsers: List<Int>) {
        if (requestedUsers.isEmpty() && (!auto || changedUsers.isEmpty())) return
        Work.schedule(RESTART_DELAY_MS) {
            LauncherRestart.targetUsers(requestedUsers, auto, changedUsers) { Notifier.profileParentOf(impl, it) }
                .forEach { Notifier.restartDefaultLauncher(impl, it, requestedUsers.isNotEmpty()) }
        }
    }

    internal fun hasOverlayWork(
        userId: Int,
        pkg: String,
        globalApply: Set<String>,
        globalRemove: Set<String>,
        userApply: Set<Pair<Int, String>>,
        userRemove: Set<Pair<Int, String>>,
    ): Boolean = pkg in globalApply || pkg in globalRemove || (userId to pkg) in userApply || (userId to pkg) in userRemove

    /** State is published on Binder, but package scans and launcher work stay on the ordered worker. */
    fun afterUpdateAsync(u: StateStore.Update, impl: Any?, requester: UserHandle?): Boolean =
        Work.execute { afterUpdate(u, impl, requester) }

    /**
     * "Remove module": undoes everything this module did and deletes its data. Runs on the caller's Binder thread and
     * answers when it is done, so the manager can tell the user exactly what happened.
     *  1. publishes the neutral state through the normal update path (overlays of known icons are unregistered, launchers are told),
     *  2. waits until that queued work has run,
     *  3. unregisters any `hfw_*` overlay that is still registered,
     *  4. deletes the module's files and blocks further writes (the hook stays loaded and inert until the next boot).
     */
    fun wipeAll(impl: Any?, requester: UserHandle?): JSONObject {
        synchronized(stateMutationLock) {
            removalInProgress = true
            try {
                // Finish previously dispatched update side effects before publishing the neutral state.
                if (!Work.awaitIdle(20_000)) return JSONObject().put("ok", false).put("error", "busy")
                val u = StateStore.neutralize() ?: return JSONObject().put("ok", false).put("error", "state")
                HealthLog.event("removal: neutral state published (rev ${u.after.rev})")
                afterUpdate(u, impl, requester)

                // Work is one ordered queue: the overlay job and launcher signals queued above are now complete.
                val settled = Work.awaitIdle(20_000)

                var sweepFound = 0
                var sweepRemoved = 0
                var checked = false
                var stillRegisteredPlanned = 0
                val ctx = Runtime.contextOf(impl)
                // Only sweep when the worker settled: overlayLock has no deadline, and holding
                // stateMutationLock while waiting on it blocks every Binder mutation call.
                if (ctx != null && settled) {
                    overlayLock.withLock {
                        val targets = LinkedHashSet<String>()
                        targets.addAll(u.before.apps.keys)
                        for (m in u.before.icons.values) targets.addAll(m.keys)
                        // as the system, not as the manager: package visibility filtering must not hide anything from the sweep
                        val token = Binder.clearCallingIdentity()
                        try {
                            runCatching { ctx.packageManager.getInstalledApplications(0).forEach { targets.add(it.packageName) } }
                        } finally {
                            Binder.restoreCallingIdentity(token)
                        }
                        val s = overlays.sweepLeftovers(ctx, targets)
                        sweepFound = s.found
                        sweepRemoved = s.removed
                        checked = s.checked
                        // planned removals the queued job did not manage (it logs and swallows errors): the sweep found them still registered
                        val planned: List<Pair<String, Int?>> = u.overlayRemove.map { it to null } + u.overlayRemoveUsers.map { (uid, pkg) -> pkg to uid }
                        stillRegisteredPlanned = OverlayNames.stillRegistered(planned, s.foundNames)
                    }
                }
                val overlaysLeft = sweepFound - sweepRemoved
                // Confirmed removals: what the ledger planned minus what was still there afterwards, plus what the sweep removed itself.
                // When the overlay list could not be read nothing can be confirmed, so the planned number is reported and the UI says it is unverified.
                val planned = u.overlayRemove.size + u.overlayRemoveUsers.size
                val overlaysRemoved = if (checked) planned - stillRegisteredPlanned + sweepRemoved else planned + sweepRemoved
                val (deleted, filesLeft) = StateStore.wipeFiles()
                HealthLog.event("removal: $overlaysRemoved overlays removed ($overlaysLeft left, listed=$checked), $deleted files deleted ($filesLeft left)")
                return JSONObject()
                    .put("ok", settled && overlaysLeft == 0 && filesLeft == 0)
                    .put("settled", settled)
                    .put("overlays", JSONObject().put("removed", overlaysRemoved).put("left", overlaysLeft).put("checked", checked))
                    .put("files", JSONObject().put("deleted", deleted).put("left", filesLeft))
            } finally {
                removalInProgress = false
            }
        }
    }

    internal fun isStaleRemoval(update: StateStore.Update, current: StateData, pkg: String, userId: Int?): Boolean {
        val expected = if (userId == null) update.after.apps[pkg]?.iconRev else update.after.icons[userId]?.get(pkg)?.iconRev
        val actual = if (userId == null) current.apps[pkg]?.iconRev else current.icons[userId]?.get(pkg)?.iconRev
        return (expected ?: 0L) != (actual ?: 0L)
    }

    fun removeOverlays(pkgs: Set<String>, userId: Int? = null): Boolean {
        if (pkgs.isEmpty()) return true
        val accepted = Work.execute {
            val ctx = Runtime.contextOf(Runtime.impl()) ?: run {
                for (pkg in pkgs) deferPending(PENDING_REMOVE, userId ?: -1, pkg)
                return@execute
            }
            for (pkg in pkgs) {
                val key = (userId ?: -1) to pkg
                val currentRule = if (userId == null) StateStore.snapshot.apps[pkg] else StateStore.snapshot.icons[userId]?.get(pkg)
                if ((currentRule?.iconRev ?: 0L) > 0L) {
                    // A newer update needs this overlay; an old cleanup/retry must not remove it.
                    resetRetryCounts.remove(key)
                    continue
                }
                if (overlays.remove(ctx, pkg, userId)) {
                    StateStore.recordOverlay(pkg, 0L, Overlay.NONE, userId)
                    resetRetryCounts.remove(key)
                    // Announce the reset to launchers so they drop the custom icon.
                    val impl = Runtime.impl()
                    if (impl != null) {
                        val user = android.os.Process.myUserHandle()
                        val profile = if (userId != null) {
                            runCatching { Runtime.be().callStaticMethod(UserHandle::class.java, "of", userId) as? UserHandle }.getOrNull()
                        } else user
                        if (profile != null) Notifier.changed(impl, profile, listOf(pkg))
                    }
                } else {
                    val old = if (userId == null) StateStore.snapshot.apps[pkg] else StateStore.snapshot.icons[userId]?.get(pkg)
                    StateStore.recordOverlay(pkg, old?.overlayRev ?: 0L, Overlay.FAILED, userId)
                    retryReset(key.first, pkg) { removeOverlays(setOf(pkg), userId) }
                }
            }
        }
        if (!accepted) for (pkg in pkgs) deferPending(PENDING_REMOVE, userId ?: -1, pkg)
        return accepted
    }

    /** Re-applies an active icon overlay after a package install or update. */
    fun reapplyOverlay(pkg: String, userId: Int): Boolean {
        val accepted = Work.execute {
            val impl = Runtime.impl()
            val ctx = Runtime.contextOf(impl) ?: run {
                deferPending(PENDING_REAPPLY, userId, pkg)
                return@execute
            }
            val be = Runtime.be()

            val handles = if (impl != null) Notifier.userHandles(impl, null) else emptyList()
            val byId = LinkedHashMap<Int, UserHandle>()
            for (h in handles) byId[userIdOf(h, be)] = h
            val profile = byId[userId] ?: (runCatching { be.callStaticMethod(UserHandle::class.java, "of", userId) as? UserHandle }.getOrNull()) ?: return@execute

            overlayLock.withLock {
                // Read the snapshot inside the lock so a concurrent Ipc.update cannot change the
                // iconRev between the read and the overlay build.
                val snap = StateStore.snapshot
                val userRule = snap.icons[userId]?.get(pkg)
                val globalRule = snap.apps[pkg]
                if ((userRule?.iconRev ?: 0L) <= 0L && (globalRule?.iconRev ?: 0L) <= 0L) return@withLock
                overlays.beginRound()
                if ((userRule?.iconRev ?: 0L) > 0L) {
                    val out = overlays.apply(ctx, pkg, listOf(profile), userId)
                    val ok = out.status == Overlay.OK
                    StateStore.recordOverlay(pkg, if (ok) out.rev else userRule!!.overlayRev, out.status, userId)
                    if (ok && impl != null && !StateStore.snapshot.shouldHideScope(pkg, userId, ModuleCache.isXposedModule(pkg, null, ctx, profile, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be))) {
                        Notifier.changed(impl, profile, listOf(pkg))
                    }
                } else if ((globalRule?.iconRev ?: 0L) > 0L) {
                    val resetTargets = byId.filter { (id, _) ->
                        Notifier.installedIn(ctx, pkg, id) && LegacyIconTransitions.isExplicitReset(snap.icons[id]?.get(pkg))
                    }
                    val targets = byId.filter { (id, _) ->
                        Notifier.installedIn(ctx, pkg, id) && resetTargets[id] == null
                    }.values.toList().ifEmpty { if (resetTargets.isEmpty()) listOf(profile) else emptyList() }
                    if (targets.isEmpty()) {
                        if (overlays.remove(ctx, pkg)) {
                            StateStore.recordOverlay(pkg, 0L, Overlay.NONE)
                            resetRetryCounts.remove(-1 to pkg)
                        } else {
                            StateStore.recordOverlay(pkg, globalRule?.overlayRev ?: 0L, Overlay.FAILED)
                            retryReset(-1, pkg) { reapplyOverlay(pkg, userId) }
                        }
                        return@withLock
                    }
                    val out = overlays.apply(ctx, pkg, targets)
                    var resetDisabled = true
                    for ((uid, prof) in resetTargets) {
                        if (!overlays.setEnabled(ctx, pkg, prof, scopedUserId = null, enabled = false)) resetDisabled = false
                        if (!overlays.remove(ctx, pkg, uid)) resetDisabled = false
                    }
                    val ok = out.status == Overlay.OK && resetDisabled
                    if (!resetDisabled) {
                        for (uid in resetTargets.keys) retryReset(uid, pkg) { reapplyOverlay(pkg, userId) }
                    } else {
                        for (uid in resetTargets.keys) resetRetryCounts.remove(uid to pkg)
                    }
                    StateStore.recordOverlay(pkg, if (ok) out.rev else globalRule!!.overlayRev, if (ok) Overlay.OK else Overlay.FAILED)
                    if (impl != null) {
                        val latest = StateStore.snapshot
                        val notifyIds = if (ok) byId.keys else out.enabledUsers
                        for (id in notifyIds) {
                            val prof = byId[id] ?: continue
                            if (!Notifier.installedIn(ctx, pkg, id)) continue
                            if (latest.shouldHideScope(pkg, id, ModuleCache.isXposedModule(pkg, null, ctx, prof, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, prof, be))) continue
                            Notifier.changed(impl, prof, listOf(pkg))
                        }
                    }
                }
                retryLegacyRemovals()
                syncProbeFromRealOverlay(ctx)
            }
        }
        if (!accepted) deferPending(PENDING_REAPPLY, userId, pkg)
        return accepted
    }

    private fun retryReset(uid: Int, pkg: String, retry: () -> Unit) {
        val key = uid to pkg
        val attempt = resetRetryCounts[key] ?: 0
        if (attempt >= 3) return
        resetRetryCounts[key] = attempt + 1
        deferPending(PENDING_RETRY, uid, pkg)
        val scheduled = Work.schedule(1_500L * (attempt + 1)) {
            if (StateStore.wiped) {
                clearPending(PENDING_RETRY, uid, pkg)
                return@schedule
            }
            if (removalInProgress) return@schedule
            clearPending(PENDING_RETRY, uid, pkg)
            retry()
        }
        if (!scheduled) HealthLog.event("overlay retry deferred for $pkg (user $uid)")
    }

    /** Migrating an overlay to its new name can leave the old one registered; try again a few times without a new icon job. */
    private fun retryLegacyRemovals(attempt: Int = 1) {
        if (attempt > 3 || !overlays.hasLegacyLeftovers) return
        Work.schedule(1_500L * attempt) {
            if (removalInProgress || StateStore.wiped) return@schedule // "remove module" sweeps every overlay itself
            val ctx = Runtime.contextOf(Runtime.impl()) ?: return@schedule
            overlayLock.withLock { overlays.removeLegacyLeftovers(ctx) }
            retryLegacyRemovals(attempt + 1)
        }
    }

    fun flushPendingWork() {
        if (removalInProgress || StateStore.wiped) return
        for ((uid, pkg) in drainPending(PENDING_RETRY)) {
            val globalActive = (StateStore.snapshot.apps[pkg]?.iconRev ?: 0L) > 0L
            val userActive = uid >= 0 && (StateStore.snapshot.icons[uid]?.get(pkg)?.iconRev ?: 0L) > 0L
            if (globalActive || userActive) reapplyOverlay(pkg, uid.coerceAtLeast(0))
            else removeOverlays(setOf(pkg), if (uid < 0) null else uid)
        }
        for ((uid, pkg) in drainPending(PENDING_REMOVE)) removeOverlays(setOf(pkg), if (uid < 0) null else uid)
        for ((uid, pkg) in drainPending(PENDING_REAPPLY)) reapplyOverlay(pkg, uid)
    }

    /** A queued retry re-runs only the failed profile reset, not the whole original update. */
    private fun retryProfileReset(uid: Int, pkg: String, update: StateStore.Update, impl: Any?, user: UserHandle) {
        if ((StateStore.snapshot.icons[uid]?.get(pkg)?.iconRev ?: 0L) > 0L) {
            // A newer icon was applied meanwhile; replaying the old removal would undo it.
            resetRetryCounts.remove(uid to pkg)
            return
        }
        val be = Runtime.be()
        val handles = if (impl != null) Notifier.userHandles(impl, user) else listOf(user)
        val byId = LinkedHashMap<Int, UserHandle>()
        for (h in handles) byId[userIdOf(h, be)] = h
        if (uid !in byId) {
            runCatching { be.callStaticMethod(UserHandle::class.java, "of", uid) as? UserHandle }
                .getOrNull()?.let { byId[uid] = it }
        }
        val requesterId = userIdOf(user, be)
        // Only retry the single failed profile removal — do not replay the whole update.
        runOverlayJob(
            update, impl, user, byId, requesterId,
            apply = emptyList(), removals = emptySet(),
            userApply = emptyList(), userRemovals = setOf(uid to pkg),
            force = true, transitioned = emptySet(),
        )
    }

    private fun runOverlayJob(
        update: StateStore.Update,
        impl: Any?,
        user: UserHandle,
        byId: Map<Int, UserHandle>,
        requesterId: Int,
        apply: List<String>,
        removals: Set<String>,
        userApply: List<Pair<Int, String>>,
        userRemovals: Set<Pair<Int, String>>,
        force: Boolean,
        transitioned: Set<Pair<Int, String>>,
        deferredWidgetSignals: Set<Pair<Int, String>> = emptySet(),
    ) {
        val ctx = Runtime.contextOf(impl) ?: run {
            HealthLog.event("overlay job skipped: no system context")
            return
        }
        val be = Runtime.be()
        val announce = LinkedHashSet<String>()
        val announceUsers = LinkedHashSet<Pair<Int, String>>()
        // Records are committed in batches. The snapshot reads below may lag behind them, which is safe: each
        // (user, package) is processed once, and they depend on icon revisions and resets, which records never change.
        val ledger = OverlayBatch(autoFlush = true)
        fun removeGlobal(pkg: String, guardRevision: Boolean) {
            if (guardRevision && isStaleRemoval(update, StateStore.snapshot, pkg, null)) return
            if (overlays.remove(ctx, pkg)) {
                ledger.add(pkg, 0L, Overlay.NONE)
                resetRetryCounts.remove(-1 to pkg)
                announce.add(pkg)
            } else {
                val old = StateStore.snapshot.apps[pkg]
                ledger.add(pkg, old?.overlayRev ?: 0L, Overlay.FAILED)
                retryReset(-1, pkg) { afterUpdate(update.withoutRestart(), impl, user) }
            }
        }
        overlayLock.withLock {
            // Commit in a finally (finished packages survive a failure) and before launchers are told: they read the ledger.
            try {
                overlays.beginRound()
                for (pkg in removals) {
                    ledger.flushIfDue()
                    removeGlobal(pkg, guardRevision = true)
                }
                for ((uid, pkg) in userRemovals) {
                    ledger.flushIfDue()
                    if (isStaleRemoval(update, StateStore.snapshot, pkg, uid)) continue
                    val profile = byId[uid] ?: if (uid == requesterId) user else null
                    val old = StateStore.snapshot.icons[uid]?.get(pkg)
                    val disabled = if (Build.VERSION.SDK_INT >= 34) {
                        if (profile == null) {
                            false
                        } else if (!LegacyIconTransitions.isExplicitReset(old)) {
                            // Plain removal of the profile override: the profile inherits the global icon, so only the
                            // scoped overlay goes away and the global overlay stays enabled.
                            true
                        } else {
                            val enabled = overlays.isEnabled(ctx, pkg, profile)
                            when (enabled) {
                                false -> true          // confirmed disabled or absent
                                true -> overlays.setEnabled(ctx, pkg, profile, scopedUserId = null, enabled = false)
                                null -> false          // unknown → treat as not disabled, retry later
                            }
                        }
                    } else {
                        true
                    }
                    if (!disabled) {
                        ledger.add(pkg, old?.overlayRev ?: 0L, Overlay.FAILED, uid)
                        retryReset(uid, pkg) { retryProfileReset(uid, pkg, update, impl, user) }
                        continue
                    }
                    if (!overlays.remove(ctx, pkg, uid)) {
                        ledger.add(pkg, old?.overlayRev ?: 0L, Overlay.FAILED, uid)
                        retryReset(uid, pkg) { retryProfileReset(uid, pkg, update, impl, user) }
                        continue
                    }
                    resetRetryCounts.remove(uid to pkg)
                    ledger.add(pkg, 0L, Overlay.NONE, uid)
                    announceUsers.add(uid to pkg)
                }
                for (pkg in apply) {
                    ledger.flushIfDue()
                    val rule = StateStore.snapshot.apps[pkg] ?: continue
                    if (rule.iconRev == 0L) continue
                    if (Build.VERSION.SDK_INT < 34) {
                        // Launcher-process hooks read the manager PNG directly; there is no overlay to verify or build.
                        announce.add(pkg)
                        continue
                    }
                    val snapshot = StateStore.snapshot
                    val resetTargets = byId.filter { (id, _) ->
                        Notifier.installedIn(ctx, pkg, id) && LegacyIconTransitions.isExplicitReset(snapshot.icons[id]?.get(pkg))
                    }
                    val targets = byId.filter { (id, _) ->
                        Notifier.installedIn(ctx, pkg, id) && resetTargets[id] == null
                    }.values.toList().ifEmpty { if (resetTargets.isEmpty()) listOf(user) else emptyList() }
                    if (targets.isEmpty()) {
                        // Every installed profile explicitly reset this package: no global overlay may remain enabled.
                        removeGlobal(pkg, guardRevision = false)
                        continue
                    }
                    if (!force && rule.overlayRev == rule.iconRev && rule.overlayStatus == Overlay.OK &&
                        targets.all { overlays.isEnabled(ctx, pkg, it) == true } && resetTargets.values.all { overlays.isEnabled(ctx, pkg, it) == false }
                    ) {
                        overlays.removeForgottenLegacy(ctx, pkg, targets)
                        continue
                    }
                    val out = overlays.apply(ctx, pkg, targets)
                    var resetDisabled = true
                    for ((uid, profile) in resetTargets) {
                        if (!overlays.setEnabled(ctx, pkg, profile, scopedUserId = null, enabled = false)) resetDisabled = false
                        if (!overlays.remove(ctx, pkg, uid)) resetDisabled = false
                    }
                    val ok = out.status == Overlay.OK && resetDisabled
                    if (!resetDisabled) {
                        for (uid in resetTargets.keys) retryReset(uid, pkg) { retryProfileReset(uid, pkg, update, impl, user) }
                    } else {
                        for (uid in resetTargets.keys) resetRetryCounts.remove(uid to pkg)
                    }
                    ledger.add(pkg, if (ok) out.rev else rule.overlayRev, if (ok) Overlay.OK else Overlay.FAILED)
                    if (ok) {
                        announce.add(pkg)
                    } else {
                        for (uid in out.enabledUsers) announceUsers.add(uid to pkg)
                    }
                }
                for ((uid, pkg) in userApply) {
                    ledger.flushIfDue()
                    val rule = StateStore.snapshot.icons[uid]?.get(pkg) ?: continue
                    if (rule.iconRev == 0L) continue
                    if (Build.VERSION.SDK_INT < 34) {
                        announceUsers.add(uid to pkg)
                        continue
                    }
                    val targetHandle = byId[uid] ?: if (uid == requesterId) user else continue
                    if (!force && rule.overlayRev == rule.iconRev && rule.overlayStatus == Overlay.OK && overlays.isEnabled(ctx, pkg, targetHandle, uid) == true) {
                        overlays.removeForgottenLegacy(ctx, pkg, listOf(targetHandle), uid)
                        continue
                    }
                    val out = overlays.apply(ctx, pkg, listOf(targetHandle), uid)
                    val ok = out.status == Overlay.OK
                    ledger.add(pkg, if (ok) out.rev else rule.overlayRev, out.status, uid)
                    if (ok) announceUsers.add(uid to pkg)
                }
            } finally {
                ledger.close()
                retryLegacyRemovals()
            }
            syncProbeFromRealOverlay(ctx)
        }
        if (impl == null || (announce.isEmpty() && announceUsers.isEmpty() && deferredWidgetSignals.isEmpty())) return
        val snap = StateStore.snapshot
        val perUser = LinkedHashMap<Int, MutableList<String>>()
        for (pkg in announce) for ((id, profile) in byId) {
            if ((id to pkg) in transitioned) continue
            if (id != requesterId && !Notifier.installedIn(ctx, pkg, id)) continue
            if (snap.shouldHideScope(pkg, id, ModuleCache.isXposedModule(pkg, null, ctx, profile, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be))) continue
            perUser.getOrPut(id) { ArrayList() }.add(pkg)
        }
        for ((id, pkg) in announceUsers) {
            if ((id to pkg) in transitioned) continue
            val profile = byId[id] ?: continue
            if (id != requesterId && !Notifier.installedIn(ctx, pkg, id)) continue
            if (snap.shouldHideScope(pkg, id, ModuleCache.isXposedModule(pkg, null, ctx, profile, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be))) continue
            val list = perUser.getOrPut(id) { ArrayList() }
            if (pkg !in list) list.add(pkg)
        }
        for ((id, pkg) in deferredWidgetSignals) {
            if ((id to pkg) in transitioned) continue
            val profile = byId[id] ?: continue
            if (id != requesterId && !Notifier.installedIn(ctx, pkg, id)) continue
            if (snap.shouldHideScope(pkg, id, ModuleCache.isXposedModule(pkg, null, ctx, profile, be), HideScope.LAUNCHER, ModuleCache.categoryMaskOf(pkg, null, ctx, profile, be))) continue
            val list = perUser.getOrPut(id) { ArrayList() }
            if (pkg !in list) list.add(pkg)
        }
        for ((id, pkgs) in perUser) byId[id]?.let { Notifier.changed(impl, it, pkgs) }
    }
}
