package dev.hfw.state

/**
 * The manager's offline queue. Edits made while the hook cannot be reached are coalesced so the queue stays small and
 * a replay never re-applies outdated intermediate steps: Hide/Name per (user, package), exact duplicate Icons,
 * Auto merged, Forget drops the earlier edits of its package, Replace supersedes everything before it.
 * Non-identical Icon transitions keep their original order; other keys use their last occurrence.
 */
object PendingQueue {
    const val MAX = 512

    fun coalesce(ops: List<Op>): List<Op> {
        val m = LinkedHashMap<String, Op>()
        var iconSerial = 0
        var lastIconKey: String? = null
        var lastIconOp: Op.Icon? = null
        fun put(k: String, op: Op) { m.remove(k); m[k] = op }
        for (op in ops) when (op) {
            is Op.Hide -> put("h:${op.user}:${op.pkg}", op)
            is Op.HideScope -> put("hs:${op.user}:${op.pkg}", op)
            is Op.Name -> put("n:${op.user ?: "*"}:${op.pkg}", op)
            is Op.Icon -> {
                // Icon transitions affect timestamps and whether a profile reset suppresses global fallback.
                // Only an exact duplicate is replay-equivalent; preserve every other transition in order.
                val identity = "${op.user ?: "*"}:${op.pkg}"
                val key = if (op == lastIconOp && lastIconKey != null) {
                    lastIconKey
                } else {
                    "i:${iconSerial++}:$identity"
                }
                put(key, op)
                lastIconKey = key
                lastIconOp = op
            }
            is Op.Auto -> {
                val prev = m["a"] as? Op.Auto
                put("a", Op.Auto(
                    op.autoHide ?: prev?.autoHide,
                    op.autoHideClone ?: prev?.autoHideClone,
                    op.hideIntentChooser ?: prev?.hideIntentChooser,
                    op.hideShortcuts ?: prev?.hideShortcuts,
                    op.hideShortcutConfigs ?: prev?.hideShortcutConfigs,
                    op.hideShareTargets ?: prev?.hideShareTargets,
                    op.hideWidgets ?: prev?.hideWidgets,
                    op.hideNotifications ?: prev?.hideNotifications,
                    op.hideLauncher ?: prev?.hideLauncher,
                    op.hideSuggestions ?: prev?.hideSuggestions,
                    op.hideSearch ?: prev?.hideSearch,
                    op.autoHideCategories ?: prev?.autoHideCategories,
                ))
            }
            is Op.Forget -> {
                val suffix = ":${op.pkg}"
                m.keys.removeAll {
                    ((it.startsWith("h:") || it.startsWith("hs:") || it.startsWith("n:") || it.startsWith("i:")) && it.endsWith(suffix)) ||
                        it == "f:${op.pkg}"
                }
                put("f:${op.pkg}", op)
                lastIconKey = null
                lastIconOp = null
            }
            is Op.Refresh -> {
                val previous = m.entries.filter { it.key == "r" || it.key.startsWith("r:") }
                val force = previous.any { (it.value as Op.Refresh).force } || op.force
                val packages = (previous.flatMap { (it.value as Op.Refresh).pkgs } + op.pkgs).distinct()
                m.keys.removeAll { it == "r" || it.startsWith("r:") }
                packages.chunked(Limits.MAX_OPS).forEachIndexed { index, chunk ->
                    put(if (index == 0) "r" else "r:$index", Op.Refresh(chunk, force))
                }
            }
            is Op.Replace -> {
                m.clear()
                put("x", op)
                lastIconKey = null
                lastIconOp = null
            }
        }
        return m.values.toList()
    }
}
