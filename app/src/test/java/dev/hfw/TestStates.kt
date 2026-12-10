package dev.hfw

import dev.hfw.state.AppRule
import dev.hfw.state.Limits
import dev.hfw.state.StateData

object TestStates {
    fun large(count: Int = 4_000): StateData {
        val apps = LinkedHashMap<String, AppRule>(count)
        for (i in 0 until count) apps["com.example.application.$i"] = AppRule(label = "App $i " + "x".repeat(80))
        return StateData(apps = apps)
    }

    fun oversized(): StateData {
        val hide = LinkedHashMap<String, Boolean>(Limits.MAX_PACKAGES)
        val scopes = LinkedHashMap<String, Int>(Limits.MAX_PACKAGES)
        for (i in 0 until Limits.MAX_PACKAGES) {
            val pkg = "com.example.${"p".repeat(180)}.$i"
            hide[pkg] = true
            scopes[pkg] = 1
        }
        return StateData(hide = mapOf(0 to hide), hideScopes = mapOf(0 to scopes))
    }
}
