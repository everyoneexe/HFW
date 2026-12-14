package dev.hfw.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeLifecycleTest {
    @Test fun retiredOrReloadingGenerationRejectsStateUpdates() {
        val oldRetired = Runtime.retired
        val oldAccepting = Runtime.acceptingReload
        try {
            Runtime.retired = false
            Runtime.acceptingReload = false
            assertTrue(Runtime.canAcceptStateUpdate(wiped = false))
            assertFalse(Runtime.canAcceptStateUpdate(wiped = true))
            Runtime.retired = true
            assertFalse(Runtime.canAcceptStateUpdate(wiped = false))
            Runtime.retired = false
            Runtime.acceptingReload = true
            assertFalse(Runtime.canAcceptStateUpdate(wiped = false))
        } finally {
            Runtime.retired = oldRetired
            Runtime.acceptingReload = oldAccepting
        }
    }

    @Test fun retiredGenerationNeverTimesOutBackIntoActiveState() {
        val oldRetired = Runtime.retired
        val oldAccepting = Runtime.acceptingReload
        val oldStart = Runtime.reloadStartNanos
        val oldTimeout = Runtime.onReloadTimeout
        var recoveryCalled = false
        try {
            Runtime.retired = true
            Runtime.acceptingReload = true
            Runtime.reloadStartNanos = System.nanoTime() - Runtime.RELOAD_TIMEOUT_NANOS - 1L
            Runtime.onReloadTimeout = { recoveryCalled = true }

            assertTrue(Runtime.isReloadPending())
            assertFalse(recoveryCalled)
        } finally {
            Runtime.retired = oldRetired
            Runtime.acceptingReload = oldAccepting
            Runtime.reloadStartNanos = oldStart
            Runtime.onReloadTimeout = oldTimeout
        }
    }
}
