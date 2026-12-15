package dev.hfw.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacySettingsRefreshTest {
    @Test fun onlyAppDetailsConsumesTheOneShotRefresh() {
        LegacySettingsRefresh.markDirty()
        assertFalse(LegacySettingsRefresh.consume("com.android.settings.Settings", null))
        assertTrue(LegacySettingsRefresh.consume("com.android.settings.SubSettings", "android.settings.APPLICATION_DETAILS_SETTINGS"))
        assertFalse(LegacySettingsRefresh.consume("com.android.settings.SubSettings", "android.settings.APPLICATION_DETAILS_SETTINGS"))
    }

    @Test fun installedAppDetailsClassIsRecognizedWithoutAnIntentAction() {
        LegacySettingsRefresh.markDirty()
        assertTrue(LegacySettingsRefresh.consume("com.android.settings.applications.InstalledAppDetailsTop", null))
        assertFalse(LegacySettingsRefresh.consume("com.android.settings.applications.InstalledAppDetailsTop", null))
    }

    @Test fun unrelatedSettingsScreensAreNotRecreated() {
        LegacySettingsRefresh.markDirty()
        assertFalse(LegacySettingsRefresh.consume("com.android.settings.Settings", "android.settings.SETTINGS"))
        assertTrue(LegacySettingsRefresh.consume("com.android.settings.applications.InstalledAppDetailsTop", null))
    }
}
