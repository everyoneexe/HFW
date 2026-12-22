package dev.hfw.core

import dev.hfw.state.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OverlayBatchTest {
    private var now = 0L
    private var fail = false
    private val commits = ArrayList<Int>()
    private val batch = OverlayBatch({ records -> commits.add(records.size); !fail }, { now })

    private fun add(n: Int) = repeat(n) { batch.add("com.app$it", 1L, Overlay.OK) }

    @Test fun flushesByCountAndAtTheEnd() {
        add(OverlayBatch.MAX_RECORDS + 3)
        assertEquals(listOf(OverlayBatch.MAX_RECORDS), commits)
        batch.flush()
        batch.flush()
        assertEquals(listOf(OverlayBatch.MAX_RECORDS, 3), commits)
    }

    @Test fun flushesByAge() {
        add(2)
        batch.flushIfDue()
        assertEquals(emptyList<Int>(), commits)
        now = OverlayBatch.MAX_AGE_NANOS
        batch.flushIfDue()
        assertEquals(listOf(2), commits)
    }

    @Test fun keepsRecordsThatCouldNotBePersisted() {
        fail = true
        add(2)
        batch.flush()
        fail = false
        batch.flush()
        batch.flush()
        assertEquals(listOf(2, 2), commits)
    }

    @Test fun theTimerCommitsWhileTheJobIsBusy() {
        val committed = CountDownLatch(1)
        OverlayBatch({ committed.countDown(); true }, autoFlush = true).use {
            it.add("com.app", 1L, Overlay.OK)
            assertTrue(committed.await(10, TimeUnit.SECONDS))
        }
    }

    @Test fun closeCommitsTheRest() {
        add(2)
        batch.close()
        assertEquals(listOf(2), commits)
    }
}
