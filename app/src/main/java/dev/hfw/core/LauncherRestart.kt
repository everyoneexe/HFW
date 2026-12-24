package dev.hfw.core

import dev.hfw.Identity

/** Pure decisions behind launcher force-stops; the framework calls stay in [Notifier]. */
internal object LauncherRestart {
    const val COOLDOWN_NANOS = 60_000_000_000L // 1 minute

    /** Home candidates that are not launchers: the resolver, ourselves, and the Settings apps that host FallbackHome. */
    private val neverStop = setOf("android", Identity.PACKAGE, "com.android.settings", "com.android.tv.settings")

    fun mayForceStop(pkg: String?, activity: String?): Boolean =
        !pkg.isNullOrEmpty() && pkg !in neverStop && activity?.endsWith("FallbackHome") != true

    /**
     * Users whose launcher has to be restarted after an update, each listed once. A profile's apps are shown by its
     * parent's launcher, so every affected user is mapped through [launcherUserOf].
     */
    fun targetUsers(
        requested: Boolean,
        requesterId: Int,
        auto: Boolean,
        changedUsers: Collection<Int>,
        parentOf: (Int) -> Int?,
    ): Set<Int> {
        val affected = LinkedHashSet<Int>()
        if (requested) affected.add(requesterId)
        if (auto) affected.addAll(changedUsers)
        return affected.mapTo(LinkedHashSet()) { launcherUserOf(it, parentOf) }
    }

    /** The user whose launcher shows the apps of [userId]; a null or failed [parentOf] means the user itself. */
    fun launcherUserOf(userId: Int, parentOf: (Int) -> Int?): Int =
        runCatching { parentOf(userId) }.getOrNull() ?: userId

    /** Those of [users] whose apps are shown by the launcher of [launcherUser]: itself and its profiles. */
    fun usersShownBy(launcherUser: Int, users: Collection<Int>, parentOf: (Int) -> Int?): Set<Int> =
        users.toSet().filterTo(LinkedHashSet()) { launcherUserOf(it, parentOf) == launcherUser }

    /** [lastNanos] is null when nothing was restarted yet: nanoTime() has an arbitrary origin, so 0 is not "long ago". */
    fun coolingDown(lastNanos: Long?, nowNanos: Long): Boolean =
        lastNanos != null && nowNanos - lastNanos < COOLDOWN_NANOS
}
