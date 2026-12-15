package dev.hfw.app

import org.junit.Assert.assertEquals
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

    @Test fun authorizationSourceUsesUnexpandedEnabledProfiles() {
        val userManager = FakeUserManager()
        val associated = readLegacyAssociatedProfileIds(userManager, managerUserId = 0)

        assertEquals(setOf(0, 10), associated)
        assertEquals(listOf("getEnabledProfiles:0"), userManager.calls)
        assertTrue(LegacyIconAccess.canReadProfile(false, true, 0, 10, associated))
        assertFalse(LegacyIconAccess.canReadProfile(false, true, 0, 20, associated))
    }

    @Test fun unavailableUnmodifiedProfileSourceFailsClosed() {
        val associated = readLegacyAssociatedProfileIds(UserProfilesOnlyManager(), managerUserId = 0)
        assertTrue(associated.isEmpty())
        assertFalse(LegacyIconAccess.canReadProfile(false, true, 0, 10, associated))
    }

    class FakeProfile(@JvmField val id: Int)

    class FakeUserManager {
        val calls = mutableListOf<String>()

        @Suppress("unused")
        fun getEnabledProfiles(userId: Int): List<FakeProfile> {
            calls += "getEnabledProfiles:$userId"
            return listOf(FakeProfile(0), FakeProfile(10))
        }

        @Suppress("unused")
        fun getUserProfiles(): List<FakeProfile> {
            calls += "getUserProfiles"
            return listOf(FakeProfile(0), FakeProfile(10), FakeProfile(20))
        }
    }

    class UserProfilesOnlyManager {
        @Suppress("unused")
        fun getUserProfiles(): List<FakeProfile> = listOf(FakeProfile(0), FakeProfile(10), FakeProfile(20))
    }
}
