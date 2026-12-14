package dev.hfw.core

import dev.hfw.state.AppRule
import dev.hfw.state.Diff
import dev.hfw.state.StateData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyIconTransitionsTest {
    @Test fun globalResetIsDetectedWithoutOverlayRev() {
        val before = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val after = StateData(apps = mapOf("com.app" to AppRule(iconRev = 0L)))
        assertEquals(setOf("com.app"), LegacyIconTransitions.globalResets(before, after, setOf("com.app")))
    }

    @Test fun profileResetIsDetectedWithoutOverlayRev() {
        val before = StateData(icons = mapOf(10 to mapOf("com.app" to AppRule(iconRev = 7L))))
        val after = StateData(icons = mapOf(10 to mapOf("com.app" to AppRule(iconRev = 0L))))
        assertEquals(setOf(10 to "com.app"), LegacyIconTransitions.profileResets(before, after, setOf(10 to "com.app")))
    }

    @Test fun globalToExplicitProfileResetIsDetectedAndIncludedInDiff() {
        val before = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val after = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 100L))),
        )
        val diff = Diff.between(before, after)
        assertTrue((0 to "com.app") in diff.iconUsers)
        assertEquals(setOf(0 to "com.app"), LegacyIconTransitions.profileResets(before, after, diff.iconUsers))
    }

    @Test fun removedProfileRuleIsAlsoAReset() {
        val before = StateData(icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 7L))))
        val after = StateData()
        val diff = Diff.between(before, after)
        assertEquals(setOf(0 to "com.app"), LegacyIconTransitions.profileResets(before, after, diff.iconUsers))
    }

    @Test fun resetRemovalIsAGlobalIconChange() {
        val before = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 100L))),
        )
        val after = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val diff = Diff.between(before, after)
        assertTrue("com.app" in diff.icons)
        assertTrue((0 to "com.app") in diff.iconUsers)
    }

    @Test fun removalOnlyLedgerDoesNotBlockAnExplicitInheritedReset() {
        val before = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 0L))),
        )
        val after = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 100L))),
        )
        val diff = Diff.between(before, after)
        assertTrue((0 to "com.app") in diff.iconUsers)
        assertEquals(setOf(0 to "com.app"), LegacyIconTransitions.profileResets(before, after, diff.iconUsers))
    }

    @Test fun removalOnlyLedgerDisappearingDoesNotCreateResetWork() {
        val before = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 0L))),
        )
        val after = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val diff = Diff.between(before, after)
        assertTrue(diff.iconUsers.isEmpty())
        assertTrue(LegacyIconTransitions.profileResets(before, after, diff.iconUsers).isEmpty())
    }

    @Test fun explicitResetRemovalRefreshesTheInheritedGlobalIcon() {
        val before = StateData(
            apps = mapOf("com.app" to AppRule(iconRev = 7L)),
            icons = mapOf(0 to mapOf("com.app" to AppRule(iconRev = 0L, changedAt = 100L))),
        )
        val after = StateData(apps = mapOf("com.app" to AppRule(iconRev = 7L)))
        val diff = Diff.between(before, after)
        assertEquals(setOf(0 to "com.app"), LegacyIconTransitions.profileResets(before, after, diff.iconUsers))
    }

    @Test fun explicitResetRequiresAZeroRuleWithTimestamp() {
        assertTrue(LegacyIconTransitions.isExplicitReset(AppRule(iconRev = 0L, changedAt = 1L)))
        assertTrue(!LegacyIconTransitions.isExplicitReset(AppRule(iconRev = 7L, changedAt = 1L)))
        assertTrue(!LegacyIconTransitions.isExplicitReset(AppRule(iconRev = 0L, changedAt = 0L)))
        assertTrue(!LegacyIconTransitions.isExplicitReset(null))
    }

    @Test fun activeAndUnrelatedIconsAreNotResets() {
        val before = StateData(
            apps = mapOf("com.active" to AppRule(iconRev = 7L), "com.reset" to AppRule(iconRev = 3L)),
            icons = mapOf(0 to mapOf("com.active" to AppRule(iconRev = 8L))),
        )
        val after = StateData(
            apps = mapOf("com.active" to AppRule(iconRev = 9L), "com.reset" to AppRule(iconRev = 0L)),
            icons = mapOf(0 to mapOf("com.active" to AppRule(iconRev = 10L))),
        )
        assertTrue(LegacyIconTransitions.globalResets(before, after, setOf("com.active")).isEmpty())
        assertTrue(LegacyIconTransitions.globalResets(before, after, setOf("com.other")).isEmpty())
        assertTrue(LegacyIconTransitions.profileResets(before, after, setOf(0 to "com.active")).isEmpty())
        assertEquals(setOf("com.reset"), LegacyIconTransitions.globalResets(before, after, setOf("com.reset")))
    }
}
