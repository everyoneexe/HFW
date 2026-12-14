package dev.hfw.app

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
}
