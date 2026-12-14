package dev.hfw.core

import java.util.concurrent.atomic.AtomicBoolean

/** Marks only Android Settings' app-details activity for a one-shot refresh after a rule change. */
internal object LegacySettingsRefresh {
    private val dirty = AtomicBoolean(false)

    fun markDirty() {
        dirty.set(true)
    }

    fun consume(activityClass: String, action: String?): Boolean {
        val isAppDetails = activityClass.contains("InstalledAppDetails") || action == "android.settings.APPLICATION_DETAILS_SETTINGS"
        return isAppDetails && dirty.compareAndSet(true, false)
    }
}
