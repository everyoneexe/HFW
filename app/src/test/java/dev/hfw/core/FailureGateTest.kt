package dev.hfw.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailureGateTest {
    @Test fun tripsOnlyOnTheFifthFailureInARow() {
        val gate = FailureGate(5)
        repeat(4) { assertFalse(gate.failed()) }
        assertFalse(gate.tripped)
        assertTrue(gate.failed())
        assertTrue(gate.tripped)
        assertFalse(gate.failed()) // already tripped: reported once
    }

    @Test fun aSuccessResetsTheCount() {
        val gate = FailureGate(5)
        repeat(4) { gate.failed() }
        gate.succeeded()
        assertEquals(0, gate.failures)
        repeat(4) { assertFalse(gate.failed()) }
        assertFalse(gate.tripped)
    }
}
