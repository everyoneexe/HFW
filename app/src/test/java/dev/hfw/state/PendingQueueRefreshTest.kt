package dev.hfw.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingQueueRefreshTest {
    @Test fun refreshChunksCoverEveryPackageAndRoundTripThroughCodec() {
        val pkgs = (0 until 205).map { "com.app$it" }
        val ops = PendingQueue.coalesce(listOf(Op.Refresh(pkgs, true)))
        assertEquals(listOf(100, 100, 5), ops.map { (it as Op.Refresh).pkgs.size })
        assertEquals(pkgs.toSet(), ops.flatMap { (it as Op.Refresh).pkgs }.toSet())
        assertTrue(ops.all { (it as Op.Refresh).force })

        val decoded = OpCodec.decodeOps(OpCodec.encodeOps(ops))!!
        assertEquals(ops.size, decoded.size)
        assertTrue(decoded.all { (it as Op.Refresh).pkgs.size <= Limits.MAX_OPS })
        assertEquals(pkgs.toSet(), decoded.flatMap { (it as Op.Refresh).pkgs }.toSet())
    }

    @Test fun refreshCoalescingPreservesForceAndDoesNotDuplicateEntries() {
        val first = (0 until 100).map { "com.first$it" }
        val second = (0 until 100).map { "com.second$it" }
        val merged = PendingQueue.coalesce(listOf(Op.Refresh(first, false), Op.Refresh(second, true)))
        assertEquals(2, merged.size)
        assertTrue(merged.all { (it as Op.Refresh).force })

        val again = PendingQueue.coalesce(merged)
        assertEquals(2, again.size)
        assertEquals((first + second).toSet(), again.flatMap { (it as Op.Refresh).pkgs }.toSet())
    }

    @Test fun falseForceFlagIsNotLost() {
        val ops = PendingQueue.coalesce(listOf(Op.Refresh(listOf("com.app"), false)))
        assertFalse((ops.single() as Op.Refresh).force)
    }

    @Test fun restartSurvivesCoalescingAndChunksOnTheLastChunkOnly() {
        val pkgs = (0 until 205).map { "com.app$it" }
        val ops = PendingQueue.coalesce(listOf(Op.Refresh(pkgs, false, restart = true)))
        assertEquals(listOf(100, 100, 5), ops.map { (it as Op.Refresh).pkgs.size })
        assertEquals(listOf(false, false, true), ops.map { (it as Op.Refresh).restart })

        val again = PendingQueue.coalesce(ops)
        assertEquals(listOf(false, false, true), again.map { (it as Op.Refresh).restart })
        assertEquals(pkgs.toSet(), again.flatMap { (it as Op.Refresh).pkgs }.toSet())
    }

    @Test fun restartIsOredAcrossCoalescedRefreshes() {
        val merged = PendingQueue.coalesce(listOf(Op.Refresh(listOf("com.a"), false, restart = true), Op.Refresh(listOf("com.b"), false)))
        assertEquals(1, merged.size)
        assertTrue((merged.single() as Op.Refresh).restart)
        assertEquals(setOf("com.a", "com.b"), (merged.single() as Op.Refresh).pkgs.toSet())
    }

    @Test fun emptyRefreshWithRestartIsKept() {
        val ops = PendingQueue.coalesce(listOf(Op.Refresh(emptyList(), false, restart = true)))
        assertEquals(1, ops.size)
        assertTrue((ops.single() as Op.Refresh).pkgs.isEmpty())
        assertTrue((ops.single() as Op.Refresh).restart)

        val again = PendingQueue.coalesce(ops)
        assertEquals(1, again.size)
        assertTrue((again.single() as Op.Refresh).restart)
    }

    @Test fun restartUsersAreUnitedAndSurviveChunkingCodecAndReducer() {
        val pkgs = (0 until 105).map { "com.app$it" }
        val ops = PendingQueue.coalesce(listOf(
            Op.Refresh(emptyList(), false, restart = true, restartUsers = setOf(12)),
            Op.Refresh(pkgs, false, restart = true, restartUsers = setOf(0)),
        ))
        assertEquals(listOf(emptySet(), setOf(12, 0)), ops.map { (it as Op.Refresh).restartUsers })

        val decoded = OpCodec.decodeOps(OpCodec.encodeOps(ops))!!
        assertEquals(ops, decoded)
        assertEquals(setOf(12, 0), Reducer.reduce(StateData(), decoded, 0L).restartUsers)
    }

    @Test fun emptyRefreshWithoutRestartIsDropped() {
        assertTrue(PendingQueue.coalesce(listOf(Op.Refresh(emptyList(), true))).isEmpty())
    }
}
