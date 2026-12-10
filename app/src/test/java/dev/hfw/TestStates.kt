package dev.hfw

import dev.hfw.state.AppRule
import dev.hfw.state.StateData

object TestStates {
    fun large(count: Int = 4_000): StateData {
        val apps = LinkedHashMap<String, AppRule>(count)
        for (i in 0 until count) apps["com.example.application.$i"] = AppRule(label = "App $i " + "x".repeat(80))
        return StateData(apps = apps)
    }
}
