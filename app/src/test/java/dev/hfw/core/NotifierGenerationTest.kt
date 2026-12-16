package dev.hfw.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifierGenerationTest {
    @Test fun staleGenerationCannotDeliverAfterReloadResumes() {
        assertFalse(Notifier.shouldDeliverNotification(7L, 8L, reloadPending = false))
    }

    @Test fun currentGenerationStillCannotDeliverDuringReload() {
        assertFalse(Notifier.shouldDeliverNotification(8L, 8L, reloadPending = true))
        assertTrue(Notifier.shouldDeliverNotification(8L, 8L, reloadPending = false))
    }

    @Test fun retiredGenerationCannotDeliverEvenWithCurrentHandlerGeneration() {
        assertFalse(Notifier.shouldDeliverNotification(8L, 8L, reloadPending = false, retired = true))
    }
}
