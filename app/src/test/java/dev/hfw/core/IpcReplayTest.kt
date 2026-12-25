package dev.hfw.core

import dev.hfw.state.AppRule
import dev.hfw.state.Diff
import dev.hfw.state.Op
import dev.hfw.state.StateData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpcReplayTest {
    private val pkg = "com.example.app"

    private fun unchanged(after: StateData): StateStore.Update =
        StateStore.Update(after, after, Diff.between(after, after), emptySet(), false, emptySet())

    @Test fun unchangedIconRetryForcesOverlayAndLauncherRefresh() {
        val state = StateData(apps = mapOf(pkg to AppRule(iconRev = 7L)))
        val replay = Ipc.replaySideEffectsIfUnchanged(unchanged(state), listOf(Op.Icon(pkg, 7L)))

        assertTrue(replay.force)
        assertEquals(setOf(pkg), replay.refresh)
        assertTrue(replay.diff.isEmpty)
    }

    @Test fun unchangedResetRetryKeepsOverlayRemovalWork() {
        val state = StateData(apps = mapOf(pkg to AppRule(iconRev = 0L, overlayRev = 7L)))
        val replay = Ipc.replaySideEffectsIfUnchanged(unchanged(state), listOf(Op.Icon(pkg, 0L)))

        assertEquals(setOf(pkg), replay.overlayRemove)
        assertTrue(replay.force)
    }

    @Test fun unchangedVisibleHideRetryRecreatesShowTransition() {
        val state = StateData(hide = mapOf(0 to mapOf(pkg to false)))
        val replay = Ipc.replaySideEffectsIfUnchanged(unchanged(state), listOf(Op.Hide(0, pkg, false)))

        assertTrue(0 to pkg in replay.diff.hide)
        assertTrue(replay.before.shouldHideScope(pkg, 0, false, dev.hfw.state.HideScope.LAUNCHER, 0))
        assertFalse(replay.after.shouldHideScope(pkg, 0, false, dev.hfw.state.HideScope.LAUNCHER, 0))
    }

    @Test fun unchangedAutoRetryRebuildsTransitions() {
        val state = StateData(autoHide = false, autoHideClone = false, autoHideCategories = 0)
        val replay = Ipc.replaySideEffectsIfUnchanged(unchanged(state), listOf(Op.Auto(autoHide = false, autoHideClone = false)))

        assertTrue(replay.diff.autoChanged)
        assertTrue(replay.before.autoHide)
        assertFalse(replay.after.autoHide)
        // autoHideCategories was not in the Op.Auto, so it stays unchanged (no phantom transition).
        assertEquals(0, replay.before.autoHideCategories)
    }

    @Test fun unchangedMixedAutoAndIconRetryReplaysBoth() {
        val state = StateData(
            apps = mapOf(pkg to AppRule(iconRev = 7L)),
            autoHide = false,
            autoHideClone = false,
            autoHideCategories = 0,
        )
        val replay = Ipc.replaySideEffectsIfUnchanged(
            unchanged(state),
            listOf(Op.Auto(autoHide = false, autoHideClone = false), Op.Icon(pkg, 7L)),
        )

        assertTrue(replay.diff.autoChanged)
        assertTrue(replay.before.autoHide)
        assertTrue(replay.force)
        assertEquals(setOf(pkg), replay.refresh)
    }

    @Test fun retryKeepsTheRequestedLauncherRestart() {
        val state = StateData(apps = mapOf(pkg to AppRule(iconRev = 0L, overlayRev = 7L)))
        val update = StateStore.Update(state, state, Diff.between(state, state), emptySet(), false, emptySet(), restartLauncher = true, restartUsers = setOf(12))
        val ops = listOf(Op.Icon(pkg, 0L), Op.Refresh(emptyList(), false, restart = true))

        val replay = Ipc.replaySideEffectsIfUnchanged(update, ops)
        assertTrue(replay.restartLauncher)
        assertEquals(setOf(12), replay.restartUsers)
    }

    @Test fun overlayRetryDoesNotRestartTheLauncherAgain() {
        val state = StateData(apps = mapOf(pkg to AppRule(iconRev = 0L, overlayRev = 7L)))
        val update = StateStore.Update(state, state, Diff.between(state, state), setOf(pkg), true, setOf(pkg), setOf(10 to pkg), true, setOf(12))
        val retry = update.withoutRestart()

        assertFalse(retry.restartLauncher)
        assertTrue(retry.restartUsers.isEmpty())
        assertEquals(setOf(pkg), retry.overlayRemove)
        assertEquals(setOf(10 to pkg), retry.overlayRemoveUsers)
        assertTrue(retry.force)
    }

    @Test fun unchangedReplaceRetriesFromNeutralBaseline() {
        val state = StateData(apps = mapOf(pkg to AppRule(iconRev = 7L)))
        val replay = Ipc.replaySideEffectsIfUnchanged(unchanged(state), listOf(Op.Replace(state)))

        assertTrue(replay.force)
        assertTrue(replay.before.apps.isEmpty())
        assertEquals(setOf(pkg), replay.diff.icons)
    }
}
