package dev.hfw.app

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** Per-launcher, per-profile heartbeat evidence. One launcher cannot hide another launcher's health. */
object LegacyIconHealth {
    const val ACTIVE_WINDOW_MS = 180_000L
    private const val RECORD_INTERVAL_MS = 15_000L

    data class Snapshot(val at: Long = 0L, val launcher: String = "", val bootId: String = "", val userId: Int = -1)

    private val _heartbeats = MutableStateFlow<Map<Pair<Int, String>, Snapshot>>(emptyMap())
    val heartbeats: StateFlow<Map<Pair<Int, String>, Snapshot>> get() = _heartbeats

    fun restore(prefs: Prefs) {
        val boot = currentBootId()
        if (!bootMatches(prefs.legacyIconBoot, boot)) {
            prefs.clearLegacyIconHeartbeats()
            _heartbeats.value = emptyMap()
            return
        }
        val restored = LinkedHashMap<Pair<Int, String>, Snapshot>()
        for ((key, at) in prefs.legacyIconHeartbeats) {
            val parts = key.removePrefix("legacyIconHeartbeat_").split('_', limit = 2)
            val userId = parts.getOrNull(0)?.toIntOrNull() ?: continue
            val launcher = parts.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: continue
            restored[userId to launcher] = Snapshot(at, launcher, boot, userId)
        }
        _heartbeats.value = restored
    }

    fun record(prefs: Prefs, launcher: String, userId: Int) {
        if (launcher.isEmpty() || userId < 0) return
        val now = SystemClock.elapsedRealtime()
        val key = userId to launcher
        val current = _heartbeats.value[key]
        if (current != null && now - current.at in 0 until RECORD_INTERVAL_MS) return
        val boot = currentBootId()
        if (boot.isEmpty()) return
        prefs.setLegacyIconHeartbeat(userId, launcher, now, boot)
        _heartbeats.update { currentMap -> currentMap + (key to Snapshot(now, launcher, boot, userId)) }
    }

    fun isLauncherActive(
        heartbeats: Map<Pair<Int, String>, Snapshot>,
        currentLauncher: String?,
        managerUser: Int,
        now: Long,
    ): Boolean {
        val snapshot = currentLauncher?.let { heartbeats[managerUser to it] } ?: return false
        return isActive(snapshot.at, now)
    }

    /** New profiles need an immediate HOME query even while the other cached answers are still fresh. */
    fun requiredLauncherQueries(users: Set<Int>, cachedUsers: Set<Int>, cacheExpired: Boolean): Set<Int> =
        if (cacheExpired) users else users.filterTo(LinkedHashSet()) { it !in cachedUsers }

    /**
     * A managed profile's HOME intent can resolve to the framework's ForwardIntentToParent activity. In that case the
     * parent-user launcher is the process that actually renders the icon and produces the heartbeat. A missing HOME
     * answer stays inactive instead of borrowing an unrelated parent launcher's health.
     */
    fun isProfileIconActive(
        heartbeats: Map<Pair<Int, String>, Snapshot>,
        profileUser: Int,
        profileLauncher: String?,
        parentUser: Int,
        parentLauncher: String?,
        now: Long,
    ): Boolean {
        val forwarded = profileLauncher == "android"
        return isLauncherActive(
            heartbeats = heartbeats,
            currentLauncher = if (forwarded) parentLauncher else profileLauncher,
            managerUser = if (forwarded) parentUser else profileUser,
            now = now,
        )
    }

    fun isActive(lastSeen: Long, now: Long): Boolean =
        lastSeen > 0L && now >= lastSeen && now - lastSeen <= ACTIVE_WINDOW_MS

    fun bootMatches(saved: String, current: String): Boolean = saved.isNotEmpty() && saved == current

    private fun currentBootId(): String = runCatching {
        File("/proc/sys/kernel/random/boot_id").readText().trim()
    }.getOrDefault("")
}
