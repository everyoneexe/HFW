package dev.hfw.app

import dev.hfw.state.AppRule
import dev.hfw.state.StateData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyBootRefreshTest {
    @Test fun activeIconsAreRefreshedButResetMarkersAreExcluded() {
        val state = StateData(
            apps = mapOf(
                "com.global" to AppRule(iconRev = 7L),
                "com.reset" to AppRule(iconRev = 0L, changedAt = 100L),
            ),
            icons = mapOf(
                0 to mapOf("com.profile" to AppRule(iconRev = 8L)),
                10 to mapOf("com.profile-reset" to AppRule(iconRev = 0L, changedAt = 100L)),
            ),
        )
        val ops = LegacyBootRefresh.ops(state)
        assertEquals(1, ops.size)
        assertTrue(ops.single().force)
        assertEquals(setOf("com.global", "com.profile"), ops.single().pkgs.toSet())
    }

    @Test fun noActiveIconsMeansNoRefresh() {
        val state = StateData(icons = mapOf(0 to mapOf("com.reset" to AppRule(iconRev = 0L, changedAt = 100L))))
        assertNull(LegacyBootRefresh.ops(state).singleOrNull())
    }

    @Test fun everyPackageIsRefreshedAcrossBoundedOperations() {
        val apps = (0 until 205).associate { index -> "com.app$index" to AppRule(iconRev = 1L) }
        val ops = LegacyBootRefresh.ops(StateData(apps = apps))
        assertEquals(listOf(100, 100, 5), ops.map { it.pkgs.size })
        assertEquals(apps.keys, ops.flatMap { it.pkgs }.toSet())
        assertTrue(ops.all { it.force })
    }
}
