package dev.hfw.core

import dev.hfw.state.AppRule
import dev.hfw.state.Diff
import dev.hfw.state.StateData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinatorStateOrderingTest {
    private val pkg = "com.example.app"

    private fun update(after: StateData): StateStore.Update {
        val before = StateData()
        return StateStore.Update(before, after, Diff.between(before, after), emptySet(), false, emptySet())
    }

    @Test fun staleGlobalResetDoesNotRemoveNewerIcon() {
        val reset = update(StateData(apps = mapOf(pkg to AppRule(iconRev = 0L, overlayRev = 4L))))
        val current = StateData(apps = mapOf(pkg to AppRule(iconRev = 5L)))

        assertTrue(Coordinator.isStaleRemoval(reset, current, pkg, null))
        assertFalse(Coordinator.isStaleRemoval(reset, reset.after, pkg, null))
    }

    @Test fun profileResetIsIndependentFromGlobalAndOtherProfileIcons() {
        val reset = update(
            StateData(icons = mapOf(10 to mapOf(pkg to AppRule(iconRev = 0L, overlayRev = 4L)))),
        )
        val globalOnly = StateData(apps = mapOf(pkg to AppRule(iconRev = 5L)))
        val otherUserOnly = StateData(icons = mapOf(11 to mapOf(pkg to AppRule(iconRev = 6L))))
        val sameUserNewIcon = StateData(icons = mapOf(10 to mapOf(pkg to AppRule(iconRev = 7L))))

        assertFalse(Coordinator.isStaleRemoval(reset, globalOnly, pkg, 10))
        assertFalse(Coordinator.isStaleRemoval(reset, otherUserOnly, pkg, 10))
        assertTrue(Coordinator.isStaleRemoval(reset, sameUserNewIcon, pkg, 10))
    }

    @Test fun hideShowWaitsForGlobalAndMatchingProfileOverlayWork() {
        val globalApply = setOf(pkg)
        val noPackages = emptySet<String>()
        val scopedApply = setOf(10 to pkg)
        val noScoped = emptySet<Pair<Int, String>>()

        assertTrue(Coordinator.hasOverlayWork(0, pkg, globalApply, noPackages, noScoped, noScoped))
        assertTrue(Coordinator.hasOverlayWork(10, pkg, globalApply, noPackages, noScoped, noScoped))
        assertTrue(Coordinator.hasOverlayWork(10, pkg, noPackages, noPackages, scopedApply, noScoped))
        assertFalse(Coordinator.hasOverlayWork(0, pkg, noPackages, noPackages, scopedApply, noScoped))
        assertTrue(Coordinator.hasOverlayWork(0, pkg, noPackages, globalApply, noScoped, noScoped))
    }
}
