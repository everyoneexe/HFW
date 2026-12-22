package dev.hfw.core

import java.lang.ref.WeakReference
import java.util.Properties

/**
 * Keeps the name/icon notifications (user -> packages) that a hot reload interrupted. They are held in memory until this
 * generation resumes, or handed to the replacing one through [props] using JDK types only, plus the unsent module verdict
 * signals and a weak reference to the framework's LauncherAppsImpl, because a fresh generation has not seen it yet.
 * Callers hold [Runtime.lifecycleLock].
 */
internal class PendingNotifications(private val props: Properties = System.getProperties()) {
    private val held = HashMap<Int, LinkedHashSet<String>>()

    fun hold(pending: Map<Int, Set<String>>) {
        for ((userId, pkgs) in pending) if (pkgs.isNotEmpty()) held.getOrPut(userId) { LinkedHashSet() }.addAll(pkgs)
    }

    /** This generation is being retired: move everything to [props]. */
    fun handOff(pending: Map<Int, Set<String>>, impl: Any?) {
        hold(pending)
        synchronized(props) {
            if (impl != null) props[IMPL_KEY] = WeakReference(impl)
            if (held.isEmpty()) return
            val next = HashMap<String, String>()
            (props[PACKAGES_KEY] as? Map<*, *>)?.forEach { (k, v) -> if (k is String && v is String) next[k] = v }
            for ((userId, pkgs) in held) for (pkg in pkgs) next["$userId|$pkg"] = "1"
            props[PACKAGES_KEY] = next
        }
        held.clear()
    }

    /** Hands over packages whose changed module verdict was not announced yet; [ModuleCache] holds them until then. */
    fun handOffVerdicts(packages: Set<String>) {
        if (packages.isEmpty()) return
        synchronized(props) { props[VERDICTS_KEY] = HashSet(handedVerdicts() + packages) }
    }

    /** Returns the verdict signals handed over, once. */
    fun takeVerdicts(): Set<String> = synchronized(props) {
        handedVerdicts().also { props.remove(VERDICTS_KEY) }
    }

    private fun handedVerdicts(): Set<String> =
        (props[VERDICTS_KEY] as? Set<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()

    fun handedImpl(): Any? = (props[IMPL_KEY] as? WeakReference<*>)?.get()

    /** Returns everything held or handed over, once. */
    fun take(): Map<Int, Set<String>> {
        synchronized(props) {
            (props.remove(PACKAGES_KEY) as? Map<*, *>)?.keys?.forEach { key ->
                if (key !is String) return@forEach
                val userId = key.substringBefore('|').toIntOrNull() ?: return@forEach
                val pkg = key.substringAfter('|', "")
                if (pkg.isNotEmpty()) held.getOrPut(userId) { LinkedHashSet() }.add(pkg)
            }
            props.remove(IMPL_KEY)
        }
        val result = HashMap<Int, Set<String>>(held)
        held.clear()
        return result
    }

    private companion object {
        const val PACKAGES_KEY = "dev.hfw.pending_notify"
        const val VERDICTS_KEY = "dev.hfw.pending_verdicts"
        const val IMPL_KEY = "dev.hfw.pending_notify_impl"
    }
}
