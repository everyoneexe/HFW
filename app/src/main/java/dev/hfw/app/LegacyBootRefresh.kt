package dev.hfw.app

import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.StateData

/** Bounded forced refresh operations covering every customized package after boot. */
internal object LegacyBootRefresh {
    fun ops(state: StateData): List<Op.Refresh> {
        val pkgs = LinkedHashSet<String>()
        for ((pkg, rule) in state.apps) if (rule.iconRev > 0L) pkgs += pkg
        for ((_, byPkg) in state.icons) for ((pkg, rule) in byPkg) if (rule.iconRev > 0L) pkgs += pkg
        return pkgs.chunked(Limits.MAX_OPS).map { Op.Refresh(it, force = true) }
    }
}
