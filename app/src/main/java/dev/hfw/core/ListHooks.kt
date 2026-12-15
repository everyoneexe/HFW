package dev.hfw.core

import android.os.Binder
import android.os.Process
import dev.hfw.state.HideScope
import dev.hfw.state.StateData
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicInteger

/**
 * Filters hidden packages out of the installed-app lists (getInstalledApplications / getInstalledPackages) for the
 * system's settings search only, following the Search scope. Every other caller gets the original result.
 *
 * Hooked at the Binder entry of the package manager, where the calling uid is the real caller:
 * Android 13+: IPackageManagerBase / PackageManagerService$IPackageManagerImpl, Android 11-12: PackageManagerService.
 * Single-package lookups are not touched, so the app info page itself still opens.
 *
 * Safety net: if filtering fails [MAX_FAILURES] times in a row, the filter switches itself off until the module is
 * reloaded; until then, and always for the failing call itself, the caller gets the original list.
 */
internal object ListHooks {
    private const val MAX_FAILURES = 5
    private val gate = FailureGate(MAX_FAILURES)
    private val INT = Int::class.javaPrimitiveType!!
    private val LONG = Long::class.javaPrimitiveType!!

    private val TARGETS = listOf(
        "com.android.server.pm.IPackageManagerBase",
        "com.android.server.pm.PackageManagerService\$IPackageManagerImpl",
        "com.android.server.pm.PackageManagerService"
    )

    fun install(cl: ClassLoader): Int {
        val be = Runtime.be()
        val classes = TARGETS.mapNotNull { be.findClassIfExists(it, cl) }
        var total = 0
        for (name in arrayOf("getInstalledApplications", "getInstalledPackages")) {
            var n = 0
            for (cls in classes) {
                val m = cls.declaredMethods.firstOrNull { isBinderList(it, name) } ?: continue
                try {
                    be.hookMethod(m, callback(name))
                    n++
                } catch (t: Throwable) {
                    HealthLog.event("hook failed: ${m.declaringClass.name}.${m.name}", t)
                }
            }
            HealthLog.hook("Lists.$name", if (n > 0) HealthLog.OK else HealthLog.MISSING)
            total += n
        }
        HealthLog.event("app list hooks: $total methods")
        return total
    }

    /** (flags: int|long, userId: int) returning a ParceledListSlice or a List. */
    private fun isBinderList(m: Method, name: String): Boolean {
        if (m.name != name || m.isSynthetic || m.isBridge) return false
        if (Modifier.isAbstract(m.modifiers) || Modifier.isStatic(m.modifiers)) return false
        val t = m.parameterTypes
        if (t.size != 2 || (t[0] != INT && t[0] != LONG) || t[1] != INT) return false
        return m.returnType.name == "android.content.pm.ParceledListSlice" || List::class.java.isAssignableFrom(m.returnType)
    }

    private fun StateData.mayHideAnything(): Boolean =
        autoHide || dev.hfw.state.HideCategory.active(autoHideCategories) || hide.values.any { it.containsValue(true) } || hideScopes.values.any { it.values.any { m -> m != 0 } }

    private fun callback(method: String): HookCallback = object : HookCallback() {
        override fun after(param: HookParam) {
            if (gate.tripped) return
            try {
                val result = param.result ?: return
                val uid = Binder.getCallingUid()
                if (uid % 100_000 < Process.FIRST_APPLICATION_UID) return
                // Cheapest checks first: this runs for every app that asks for a package list.
                if (!SearchCallers.isSearchCaller(uid)) {
                    SearchCallers.note(uid, method)
                    return
                }
                val snap = StateStore.snapshot
                if (!snap.mayHideAnything()) return
                filter(param, result, uid, snap)
                gate.succeeded()
            } catch (t: Throwable) {
                // The original result is still in place: the caller gets an unfiltered, intact list.
                val tripped = gate.failed()
                if (gate.failures == 1) HealthLog.event("app list hook failed", t)
                if (tripped) HealthLog.event("app list filter switched off after $MAX_FAILURES failures in a row")
            }
        }
    }

    private fun filter(param: HookParam, result: Any, uid: Int, snap: StateData) {
        val list = Slices.list(result) ?: return
        if (list.isEmpty()) return
        val userId = (param.args[1] as? Int)?.takeIf { it >= 0 } ?: (uid / 100_000)
        val be = Runtime.be()
        val ctx = Runtime.contextOf(null)
        var kept: ArrayList<Any>? = null
        for (i in list.indices) {
            val item = list[i] ?: continue
            val pkg = packageOf(item)
            // The same matcher as every other scope (modules and categories, autoHide honoured). Cache only: an app seen for
            // the first time is detected in the background, so a binder thread never reads APKs here.
            val hidden = pkg != null && snap.shouldHideScope(pkg, userId, HideScope.SEARCH) {
                ModuleCache.matchesAutoHide(pkg, appInfoOf(item), ctx, null, be, snap, userId, asyncOnly = true)
            }
            if (hidden) {
                if (kept == null) kept = ArrayList<Any>(list.size).apply {
                    for (j in 0 until i) list[j]?.let { add(it) }
                }
                continue
            }
            kept?.add(item)
        }
        if (kept != null) param.setResult(Slices.rebuild(result, kept))
    }

    private fun packageOf(item: Any): String? = when (item) {
        is android.content.pm.ApplicationInfo -> item.packageName
        is android.content.pm.PackageInfo -> item.packageName
        else -> null
    }

    private fun appInfoOf(item: Any): android.content.pm.ApplicationInfo? = when (item) {
        is android.content.pm.ApplicationInfo -> item
        is android.content.pm.PackageInfo -> item.applicationInfo
        else -> null
    }
}

/** Counts failures in a row; after [max] of them it stays tripped (until the module is reloaded). */
internal class FailureGate(private val max: Int) {
    private val count = AtomicInteger(0)

    @Volatile
    var tripped = false
        private set

    val failures: Int get() = count.get()

    fun succeeded() {
        if (count.get() != 0) count.set(0)
    }

    /** Returns true only for the failure that trips the gate. */
    fun failed(): Boolean {
        val n = count.incrementAndGet()
        if (n >= max && !tripped) {
            tripped = true
            return true
        }
        return false
    }
}
