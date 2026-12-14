package dev.hfw.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyIconAccessTest {
    private val launchers = setOf("com.miui.home", "com.teslacoilsw.launcher")

    @Test fun launcherAndSystemConsumersCanReadIcons() {
        assertTrue(LegacyIconAccess.isAllowed(listOf("com.miui.home"), launchers))
        assertTrue(LegacyIconAccess.isAllowed(listOf("com.teslacoilsw.launcher"), launchers))
        assertTrue(LegacyIconAccess.isAllowed(listOf("com.android.settings"), launchers))
        assertTrue(LegacyIconAccess.isAllowed(listOf("com.android.systemui"), launchers))
        assertTrue(LegacyIconAccess.isAllowed(listOf("android"), launchers))
    }

    @Test fun arbitraryAppsAndEmptyCallersAreDenied() {
        assertFalse(LegacyIconAccess.isAllowed(listOf("com.example.viewer"), launchers))
        assertFalse(LegacyIconAccess.isAllowed(emptyList(), launchers))
    }

    @Test fun sharedUidNeedsAtLeastOneAllowedPackage() {
        assertTrue(LegacyIconAccess.isAllowed(listOf("com.example.component", "com.android.systemui"), launchers))
        assertFalse(LegacyIconAccess.isAllowed(listOf("com.example.one", "com.example.two"), launchers))
    }

    @Test fun crossProfileReadsRequireDefaultOrSystemLauncher() {
        val associated = setOf(0, 10)
        assertFalse(LegacyIconAccess.canReadProfile(false, false, callerUser = 0, requestedUser = 10, associatedProfiles = associated))
        assertTrue(LegacyIconAccess.canReadProfile(false, true, callerUser = 0, requestedUser = 10, associatedProfiles = associated))
        assertFalse(LegacyIconAccess.canReadProfile(false, true, callerUser = 0, requestedUser = 20, associatedProfiles = associated))
        assertTrue(LegacyIconAccess.canReadProfile(true, false, callerUser = 0, requestedUser = 20, associatedProfiles = associated))
        assertTrue(LegacyIconAccess.canReadProfile(false, false, callerUser = 10, requestedUser = 10, associatedProfiles = associated))
    }
}
