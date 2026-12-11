package dev.hfw.core

import org.junit.After
import org.junit.Assert.assertFalse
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

    @Test fun stopCancelsIdleWaitWithoutLosingRunningAccounting() {
        val started = CountDownLatch(1)
        val result = AtomicBoolean(true)
        val done = CountDownLatch(1)
        Work.execute {
            started.countDown()
            try {
                CountDownLatch(1).await()
            } catch (_: InterruptedException) {
            }
        }
        assertTrue(started.await(2, TimeUnit.SECONDS))

        val waiter = Thread {
            result.set(Work.awaitIdle(5_000))
            done.countDown()
        }
        waiter.start()
        Thread.sleep(50)
        Work.stop()

        assertTrue(done.await(2, TimeUnit.SECONDS))
        assertFalse(result.get())
        assertTrue(Work.awaitIdle(2_000))
    }
}
