package dev.hfw.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.UserHandle
import dev.hfw.Identity
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * The single package-event source in system_server. One receiver (all users) feeds:
 *  - the caller cache (companion changed / any launcher candidate changed),
 *  - uninstall cleanup (state record, icon file, overlay).
 * Events are handled on their own thread, never on system_server's main thread (cleanup writes and fsyncs).
 */
internal object PackageEvents {
    @Volatile
    var allUsers = false
        private set

    @Volatile
    private var registered = false

    private val scheduled = AtomicBoolean(false)
    private val registrationGeneration = AtomicLong()
    private var thread: HandlerThread? = null
    private var receiver: BroadcastReceiver? = null
    private var registeredOn: Context? = null

    fun ensureRegisteredAsync(context: Context) {
        if (Runtime.isReloadPending() || registered) return
        if (!scheduled.compareAndSet(false, true)) return
        val generation = registrationGeneration.get()
        try {
            Thread({
                val token = Binder.clearCallingIdentity()
                try {
                    register(context, generation)
                } catch (t: Throwable) {
                    HealthLog.event("package event registration failed", t)
                } finally {
                    Binder.restoreCallingIdentity(token)
                    if (generation == registrationGeneration.get() && !registered) scheduled.set(false)
                }
            }, "hfw-events-init").apply { isDaemon = true }.start()
        } catch (t: Throwable) {
            scheduled.set(false)
            HealthLog.event("could not start package event registration", t)
        }
    }

    private fun register(context: Context, generation: Long) {
        // Never hold the registration lock across Runtime.isReloadPending(): hot reload takes locks in the other order.
        if (generation != registrationGeneration.get() || registered || Runtime.isReloadPending()) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        val ht = HandlerThread("hfw-events").also { it.isDaemon = true; it.start() }
        val handler = Handler(ht.looper)
        this.handler = handler
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                try {
                    handle(intent ?: return)
                } catch (t: Throwable) {
                    HealthLog.event("package event failed", t)
                }
            }
        }
        val be = Runtime.be()
        var registeredAllUsers = false
        try {
            val all = be.getStaticObjectField(UserHandle::class.java, "ALL") as UserHandle
            be.callMethod(context, "registerReceiverAsUser", rcv, all, filter, null, handler)
            registeredAllUsers = true
        } catch (t: Throwable) {
            // A user-scoped receiver still invalidates, but is not enough to cache caller roles.
            HealthLog.event("registerReceiverAsUser failed; roles will not be cached", t)
            try {
                context.registerReceiver(rcv, filter, null, handler)
            } catch (t2: Throwable) {
                ht.quitSafely()
                HealthLog.event("package events unavailable", t2)
                return
            }
        }
        val committed = synchronized(this) {
            if (generation == registrationGeneration.get() && !registered) {
                thread = ht
                receiver = rcv
                registeredOn = context
                allUsers = registeredAllUsers
                registered = true
                true
            } else {
                false
            }
        }
        if (!committed) {
            // stop() won the race before this receiver became visible; clean up our own resources.
            runCatching { context.unregisterReceiver(rcv) }
            ht.quitSafely()
            return
        }
        if (generation != registrationGeneration.get() || !registered) return
        HealthLog.event("package events registered (allUsers=$allUsers)")
        // The icon probe runs now, while the system boots, not after BOOT_COMPLETED: the SELinux module is applied before system_server starts.
        Coordinator.ensureBootProbeAsync(context)
        ModuleCache.prescan(context, be)
    }

    private fun handle(intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        if (intent.action == Intent.ACTION_PACKAGE_ADDED ||
            intent.action == Intent.ACTION_PACKAGE_REPLACED ||
            intent.action == Intent.ACTION_PACKAGE_FULLY_REMOVED ||
            intent.action == Intent.ACTION_PACKAGE_CHANGED
        ) {
            ModuleCache.invalidateCategory(pkg)
        }
        if (intent.action == Intent.ACTION_PACKAGE_ADDED || intent.action == Intent.ACTION_PACKAGE_REPLACED) {
            val uid = intent.getIntExtra(Intent.EXTRA_UID, -1)
            val user = if (uid >= 0) UserHandle.getUserHandleForUid(uid) else null
            ModuleCache.onPackageInstalled(pkg, Runtime.contextOf(null), user, Runtime.be())
        }
        if (pkg == Identity.PACKAGE) {
            Callers.invalidate()
            HealthLog.event("companion package changed (${intent.action})")
        } else if (intent.action != Intent.ACTION_PACKAGE_CHANGED ||
            intent.getStringArrayExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST)?.contains(pkg) == true
        ) {
            Callers.invalidateHome()
        }
        if (intent.action == Intent.ACTION_PACKAGE_FULLY_REMOVED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
            cleanup(pkg, intent)
        } else if (pkg != Identity.PACKAGE && (intent.action == Intent.ACTION_PACKAGE_ADDED || intent.action == Intent.ACTION_PACKAGE_REPLACED)) {
            val uid = intent.getIntExtra(Intent.EXTRA_UID, -1)
            val userId = if (uid >= 0) uid / 100_000 else 0
            val snap = StateStore.snapshot
            if ((snap.icons[userId]?.get(pkg)?.iconRev ?: 0L) > 0L || (snap.apps[pkg]?.iconRev ?: 0L) > 0L) {
                if (!Coordinator.reapplyOverlay(pkg, userId)) HealthLog.event("overlay reapply deferred for $pkg (user $userId)")
            }
        } else if (pkg != Identity.PACKAGE && intent.action == Intent.ACTION_PACKAGE_CHANGED) {
            // An app that enables another launcher alias (a different icon resource) loses the overlay bound to the old one.
            // The whole-package case lists the package itself and is not an alias switch.
            val components = intent.getStringArrayExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST)
            if (components != null && components.any { it != pkg }) {
                val uid = intent.getIntExtra(Intent.EXTRA_UID, -1)
                val userId = if (uid >= 0) uid / 100_000 else 0
                val snap = StateStore.snapshot
                if ((snap.icons[userId]?.get(pkg)?.iconRev ?: 0L) > 0L || (snap.apps[pkg]?.iconRev ?: 0L) > 0L) {
                    scheduleRebind(pkg, userId)
                }
            }
        }
    }

    private val rebindPending: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val lastRebind = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile
    private var handler: Handler? = null

    /** Several component changes in a row (an app flips a few aliases) become one re-bind; our own re-bind does not trigger another. */
    private fun scheduleRebind(pkg: String, userId: Int) {
        val key = "$userId:$pkg"
        val h = handler ?: return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - (lastRebind[key] ?: -REBIND_QUIET_MS) < REBIND_QUIET_MS) return
        if (!rebindPending.add(key)) return
        h.postDelayed({
            rebindPending.remove(key)
            try {
                lastRebind[key] = android.os.SystemClock.uptimeMillis()
                Coordinator.reapplyOverlay(pkg, userId)
            } catch (t: Throwable) {
                HealthLog.event("icon re-bind failed for $pkg", t)
            }
        }, REBIND_DELAY_MS)
    }

    private const val REBIND_DELAY_MS = 1_500L
    private const val REBIND_QUIET_MS = 5_000L

    /** Data was removed with the package: forget its rule, its icon file and its overlay. */
    private fun cleanup(pkg: String, intent: Intent) {
        if (pkg == Identity.PACKAGE) return
        val forAll = intent.getBooleanExtra("android.intent.extra.REMOVED_FOR_ALL_USERS", false)
        val uid = intent.getIntExtra(Intent.EXTRA_UID, -1)
        val userId = if (uid >= 0) uid / 100000 else 0
        synchronized(Coordinator.stateMutationLock) {
            val upd = StateStore.forget(pkg, if (forAll) null else userId) ?: return
            var overlayQueued = true
            if (forAll) {
                // Delete the base icon and adaptive layer files, guarding against name collisions.
                // "com.example.fg.png" could be a layer of "com.example" OR the base icon of "com.example.fg".
                val iconDir = File(StateStore.dir, "icons")
                val activeRules = StateStore.snapshot.apps.keys
                runCatching { File(iconDir, "$pkg.png").delete() }
                for (suffix in listOf(".fg", ".bg", ".mono", ".fgc", ".fgf")) {
                    val candidatePkg = "$pkg$suffix" // package name that would own this file as its base icon
                    if (candidatePkg !in activeRules) {
                        runCatching { File(iconDir, "$candidatePkg.png").delete() }
                    }
                }
                if (upd.overlayRemove.isNotEmpty()) overlayQueued = Coordinator.removeOverlays(upd.overlayRemove) && overlayQueued
                for ((uid, p) in upd.overlayRemoveUsers) overlayQueued = Coordinator.removeOverlays(setOf(p), uid) && overlayQueued
            } else {
                if (upd.overlayRemove.isNotEmpty()) overlayQueued = Coordinator.removeOverlays(upd.overlayRemove) && overlayQueued
                if (upd.overlayRemoveUsers.any { (uid, _) -> uid == userId }) {
                    overlayQueued = Coordinator.removeOverlays(setOf(pkg), userId) && overlayQueued
                }
            }
            HealthLog.event("package state cleaned up $pkg (allUsers=$forAll, user=$userId, overlayQueued=$overlayQueued)")
        }
    }

    fun stop() {
        val resources = synchronized(this) {
            registrationGeneration.incrementAndGet()
            val current = Triple(registeredOn, receiver, thread)
            thread = null
            receiver = null
            registeredOn = null
            allUsers = false
            registered = false
            scheduled.set(false)
            current
        }
        val (ctx, rcv, ht) = resources
        // Binder/looper calls stay outside the lock so an in-flight registration cannot deadlock hot reload.
        if (ctx != null && rcv != null) runCatching { ctx.unregisterReceiver(rcv) }
        ht?.quitSafely()
        handler = null
        rebindPending.clear()
    }
}
