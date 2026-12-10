package dev.hfw.core

import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class WorkTest {
    @After fun tearDown() = Work.stop()

    @Test fun awaitIdleIncludesJobsNestedInsideOtherJobs() {
        val parentStarted = CountDownLatch(1)
        val nestedRan = AtomicBoolean(false)
        Work.execute {
            parentStarted.countDown()
            Work.execute { nestedRan.set(true) }
        }

        assertTrue(parentStarted.await(2, TimeUnit.SECONDS))
        assertTrue(Work.awaitIdle(2_000))
        assertTrue(nestedRan.get())
    }
}
