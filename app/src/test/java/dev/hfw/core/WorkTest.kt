package dev.hfw.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class WorkTest {
    @Before fun setUp() = Work.start()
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

    @Test fun stoppedWorkerRejectsOldImmediateAndScheduledTasks() {
        Work.stop()
        val staleRan = CountDownLatch(2)
        assertFalse(Work.execute { staleRan.countDown() })
        assertFalse(Work.schedule(0) { staleRan.countDown() })

        Work.start()
        val restarted = CountDownLatch(1)
        assertTrue(Work.execute { restarted.countDown() })

        assertTrue(restarted.await(2, TimeUnit.SECONDS))
        assertEquals(2L, staleRan.count)
    }

    @Test fun quiesceDrainsAcceptedTasksAndRejectsNewSubmissions() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val queuedRan = AtomicBoolean(false)
        assertTrue(Work.execute {
            started.countDown()
            while (release.count > 0L) {
                try {
                    release.await()
                } catch (_: InterruptedException) {
                }
            }
        })
        assertTrue(started.await(2, TimeUnit.SECONDS))
        assertTrue(Work.execute { queuedRan.set(true) })

        Work.quiesce()
        assertFalse(Work.execute { })
        release.countDown()

        assertTrue(Work.awaitIdle(2_000))
        assertTrue(queuedRan.get())
    }

    @Test fun quiesceAllowsAcceptedParentToQueueNestedWork() {
        val parentStarted = CountDownLatch(1)
        val submitNested = CountDownLatch(1)
        val nestedAccepted = AtomicBoolean(false)
        val nestedRan = AtomicBoolean(false)
        assertTrue(Work.execute {
            parentStarted.countDown()
            submitNested.await()
            nestedAccepted.set(Work.execute { nestedRan.set(true) })
        })
        assertTrue(parentStarted.await(2, TimeUnit.SECONDS))

        Work.quiesce()
        submitNested.countDown()

        assertTrue(Work.awaitIdle(2_000))
        assertTrue(nestedAccepted.get())
        assertTrue(nestedRan.get())
    }

    @Test fun awaitIdleAfterStopIncludesRunningScheduledTask() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        Work.schedule(0) {
            started.countDown()
            while (release.count > 0L) {
                try {
                    release.await()
                } catch (_: InterruptedException) {
                }
            }
        }
        assertTrue(started.await(2, TimeUnit.SECONDS))
        Work.stop()

        val idleReturned = CountDownLatch(1)
        val idleResult = AtomicBoolean(false)
        val waiter = Thread {
            idleResult.set(Work.awaitIdle(2_000))
            idleReturned.countDown()
        }
        waiter.start()
        try {
            assertFalse(idleReturned.await(100, TimeUnit.MILLISECONDS))
            release.countDown()
            assertTrue(idleReturned.await(2, TimeUnit.SECONDS))
            assertTrue(idleResult.get())
        } finally {
            release.countDown()
        }
    }
}
