package dev.hfw.ui

import dev.hfw.data.IconHealth

/** Only measured module failures may show the SELinux-module warning; UNKNOWN is still awaiting evidence. */
internal fun IconHealth.hasMeasuredModuleFailure(): Boolean =
    this == IconHealth.MODULE_MISSING || this == IconHealth.INSTALLED_INEFFECTIVE

/** Every profile that needs a launcher hook must have current evidence; an empty aggregate has no launcher requirement. */
internal fun legacyHookReadyFor(userIds: Set<Int>, activeByUser: Map<Int, Boolean>): Boolean =
    userIds.all { activeByUser[it] == true }

/** Fresh cache entries stay throttled, but a newly discovered profile must not wait for the periodic refresh. */
internal fun launcherUsersToQuery(
    currentUsers: Set<Int>,
    cachedUsers: Set<Int>,
    cacheExpired: Boolean,
): Set<Int> = if (cacheExpired) currentUsers else currentUsers - cachedUsers
