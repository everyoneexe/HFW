package dev.hfw.core

import dev.hfw.state.AppRule
import dev.hfw.state.StateData

/** Reset detection that does not depend on an overlay ledger (legacy process hooks never create overlayRev). */
internal object LegacyIconTransitions {
    fun isExplicitReset(rule: AppRule?): Boolean = rule != null && rule.iconRev <= 0L && rule.changedAt > 0L
    fun globalResets(before: StateData, after: StateData, changed: Set<String>): Set<String> =
        changed.filterTo(LinkedHashSet()) { pkg ->
            (before.apps[pkg]?.iconRev ?: 0L) > 0L && (after.apps[pkg]?.iconRev ?: 0L) <= 0L
        }

    fun profileResets(before: StateData, after: StateData, changed: Set<Pair<Int, String>>): Set<Pair<Int, String>> =
        changed.filterTo(LinkedHashSet()) { (uid, pkg) ->
            val afterRule = after.icons[uid]?.get(pkg)
            if (afterRule != null && afterRule.iconRev > 0L) return@filterTo false
            val beforeRule = before.icons[uid]?.get(pkg)
            (beforeRule?.iconRev ?: 0L) > 0L ||
                (beforeRule == null && (before.apps[pkg]?.iconRev ?: 0L) > 0L)
        }
}
