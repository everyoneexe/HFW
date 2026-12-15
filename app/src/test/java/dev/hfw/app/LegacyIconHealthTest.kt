package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyIconHealthTest {
    @Test fun noHeartbeatOrFutureHeartbeatIsNotActive() {
        assertFalse(LegacyIconHealth.isActive(0L, 1_000L))
        assertFalse(LegacyIconHealth.isActive(2_000L, 1_000L))
    }

    @Test fun heartbeatMustMatchTheCurrentLauncherAndBoot() {
        val snapshot = LegacyIconHealth.Snapshot(at = 100_000L, launcher = "com.launcher.a", bootId = "boot-a", userId = 0)
        val heartbeats = mapOf(0 to "com.launcher.a" to snapshot)
        assertTrue(LegacyIconHealth.isLauncherActive(heartbeats, "com.launcher.a", managerUser = 0, now = 100_000L))
        assertFalse(LegacyIconHealth.isLauncherActive(heartbeats, "com.launcher.b", managerUser = 0, now = 100_000L))
        assertFalse(LegacyIconHealth.isLauncherActive(heartbeats, null, managerUser = 0, now = 100_000L))
        assertTrue(LegacyIconHealth.bootMatches("boot-a", "boot-a"))
        assertFalse(LegacyIconHealth.bootMatches("boot-a", "boot-b"))
        assertFalse(LegacyIconHealth.bootMatches("", ""))
    }

    @Test fun multipleLaunchersDoNotOverwriteEachOthersHealth() {
        val a = LegacyIconHealth.Snapshot(at = 100_000L, launcher = "com.launcher.a", bootId = "boot", userId = 0)
        val b = LegacyIconHealth.Snapshot(at = 110_000L, launcher = "com.launcher.b", bootId = "boot", userId = 10)
        val heartbeats = mapOf(0 to "com.launcher.a" to a, 10 to "com.launcher.b" to b)
        assertTrue(LegacyIconHealth.isLauncherActive(heartbeats, "com.launcher.a", managerUser = 0, now = 110_000L))
        assertTrue(LegacyIconHealth.isLauncherActive(heartbeats, "com.launcher.b", managerUser = 10, now = 110_000L))
    }

    @Test fun recentHeartbeatIsActiveAndExpiredHeartbeatIsNot() {
        val seen = 100_000L
        assertTrue(LegacyIconHealth.isActive(seen, seen))
        assertTrue(LegacyIconHealth.isActive(seen, seen + LegacyIconHealth.ACTIVE_WINDOW_MS))
        assertFalse(LegacyIconHealth.isActive(seen, seen + LegacyIconHealth.ACTIVE_WINDOW_MS + 1L))
    }

    @Test fun newlyDiscoveredProfilesAreQueriedBeforeTheCacheExpires() {
        assertEquals(
            setOf(10, 20),
            LegacyIconHealth.requiredLauncherQueries(users = setOf(0, 10, 20), cachedUsers = setOf(0), cacheExpired = false),
        )
        assertEquals(
            setOf(0, 10, 20),
            LegacyIconHealth.requiredLauncherQueries(users = setOf(0, 10, 20), cachedUsers = setOf(0), cacheExpired = true),
        )
    }

    @Test fun forwardedWorkHomeUsesTheParentLauncherHeartbeat() {
        val parent = LegacyIconHealth.Snapshot(at = 100_000L, launcher = "com.launcher.parent", bootId = "boot", userId = 0)
        val heartbeats = mapOf(0 to "com.launcher.parent" to parent)
        assertTrue(
            LegacyIconHealth.isProfileIconActive(
                heartbeats, profileUser = 10, profileLauncher = "android",
                parentUser = 0, parentLauncher = "com.launcher.parent", now = 110_000L,
            )
        )
        assertFalse(
            LegacyIconHealth.isProfileIconActive(
                heartbeats, profileUser = 10, profileLauncher = "android",
                parentUser = 0, parentLauncher = "com.launcher.other", now = 110_000L,
            )
        )
    }

    @Test fun independentProfileLauncherStillNeedsItsOwnHeartbeat() {
        val parent = LegacyIconHealth.Snapshot(at = 100_000L, launcher = "com.launcher.parent", bootId = "boot", userId = 0)
        val secondary = LegacyIconHealth.Snapshot(at = 100_000L, launcher = "com.launcher.work", bootId = "boot", userId = 10)
        val heartbeats = mapOf(0 to "com.launcher.parent" to parent, 10 to "com.launcher.work" to secondary)
        assertTrue(
            LegacyIconHealth.isProfileIconActive(
                heartbeats, profileUser = 10, profileLauncher = "com.launcher.work",
                parentUser = 0, parentLauncher = "com.launcher.parent", now = 110_000L,
            )
        )
        assertFalse(
            LegacyIconHealth.isProfileIconActive(
                heartbeats - (10 to "com.launcher.work"), profileUser = 10, profileLauncher = "com.launcher.work",
                parentUser = 0, parentLauncher = "com.launcher.parent", now = 110_000L,
            )
        )
    }

    @Test fun missingProfileHomeDoesNotBorrowParentHealth() {
        val parent = LegacyIconHealth.Snapshot(at = 100_000L, launcher = "com.launcher.parent", bootId = "boot", userId = 0)
        val heartbeats = mapOf(0 to "com.launcher.parent" to parent)
        assertFalse(
            LegacyIconHealth.isProfileIconActive(
                heartbeats, profileUser = 20, profileLauncher = null,
                parentUser = 0, parentLauncher = "com.launcher.parent", now = 110_000L,
            )
        )
    }
}
