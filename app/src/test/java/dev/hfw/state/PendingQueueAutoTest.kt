package dev.hfw.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingQueueAutoTest {
    @Test fun autoRestartLauncherIsKeptWhenALaterAutoOpDoesNotMentionIt() {
        val ops = PendingQueue.coalesce(listOf(Op.Auto(null, null, autoRestartLauncher = true), Op.Auto(true, null)))
        assertEquals(1, ops.size)
        assertEquals(true, (ops.single() as Op.Auto).autoRestartLauncher)
        assertEquals(true, (ops.single() as Op.Auto).autoHide)
    }

    @Test fun laterFalseOverridesEarlierTrue() {
        val ops = PendingQueue.coalesce(listOf(Op.Auto(null, null, autoRestartLauncher = true), Op.Auto(null, null, autoRestartLauncher = false)))
        assertEquals(false, (ops.single() as Op.Auto).autoRestartLauncher)
    }

    @Test fun unsetAutoRestartStaysUnsetAndIsNotInvented() {
        val ops = PendingQueue.coalesce(listOf(Op.Auto(true, null)))
        assertEquals(null, (ops.single() as Op.Auto).autoRestartLauncher)
        assertFalse((ops.single() as Op.Auto).autoRestartLauncher == true)
        assertTrue((ops.single() as Op.Auto).autoHide == true)
    }
}
