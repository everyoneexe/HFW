package dev.hfw.ui

import dev.hfw.data.IconHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IconHealthPresentationTest {
    @Test fun moduleWarningRequiresMeasuredFailure() {
        val failures = setOf(IconHealth.MODULE_MISSING, IconHealth.INSTALLED_INEFFECTIVE)
        for (state in IconHealth.entries) {
            assertEquals(state.name, state in failures, state.hasMeasuredModuleFailure())
        }
    }

    @Test fun aggregateStatusOnlyRequiresCustomizedProfiles() {
        val active = mapOf(0 to false, 10 to true)
        assertTrue(legacyHookReadyFor(emptySet(), active))
        assertTrue(legacyHookReadyFor(setOf(10), active))
        assertFalse(legacyHookReadyFor(setOf(0, 10), active))
    }

    @Test fun pickerTargetsRequireEvidenceBeforeTheFirstIcon() {
        assertFalse(legacyHookReadyFor(setOf(0), emptyMap()))
        assertFalse(legacyHookReadyFor(setOf(0, 10), mapOf(0 to true)))
        assertTrue(legacyHookReadyFor(setOf(0, 10), mapOf(0 to true, 10 to true)))
    }

    @Test fun freshLauncherCacheQueriesOnlyNewlyDiscoveredProfiles() {
        assertEquals(
            setOf(10),
            launcherUsersToQuery(currentUsers = setOf(0, 10), cachedUsers = setOf(0), cacheExpired = false),
        )
        assertEquals(
            emptySet<Int>(),
            launcherUsersToQuery(currentUsers = setOf(0), cachedUsers = setOf(0), cacheExpired = false),
        )
    }

    @Test fun expiredLauncherCacheRefreshesEveryCurrentProfile() {
        assertEquals(
            setOf(0, 10),
            launcherUsersToQuery(currentUsers = setOf(0, 10), cachedUsers = setOf(0), cacheExpired = true),
        )
    }
}
