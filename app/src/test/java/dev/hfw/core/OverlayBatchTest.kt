package dev.hfw.core

import dev.hfw.state.Overlay
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
