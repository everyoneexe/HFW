package dev.hfw.core

import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingNotificationsTest {
    private val props = Properties()

    @Test fun abortedReloadGetsHeldAndLaterNotificationsOnce() {
        val pending = PendingNotifications(props)
        pending.hold(mapOf(0 to setOf("com.a")))
        pending.hold(mapOf(0 to setOf("com.a", "com.b"), 10 to setOf("com.c")))
        assertEquals(mapOf(0 to setOf("com.a", "com.b"), 10 to setOf("com.c")), pending.take())
        assertTrue(pending.take().isEmpty())
    }

    @Test fun retiredGenerationHandsOverToTheNextOne() {
        val impl = Any()
        val old = PendingNotifications(props)
        old.hold(mapOf(0 to setOf("com.a")))
        old.handOff(mapOf(10 to setOf("com.b")), impl)

        val next = PendingNotifications(props)
        assertSame(impl, next.handedImpl())
        assertEquals(mapOf(0 to setOf("com.a"), 10 to setOf("com.b")), next.take())
        assertNull(next.handedImpl())
        assertTrue(old.take().isEmpty())
        assertTrue(props.isEmpty)
    }

    @Test fun verdictSignalsAreHandedOverOnceEvenWithoutNotifications() {
        val impl = Any()
        val old = PendingNotifications(props)
        old.handOff(emptyMap(), impl)
        old.handOffVerdicts(setOf("com.a"))
        old.handOffVerdicts(setOf("com.b"))

        val next = PendingNotifications(props)
        assertSame(impl, next.handedImpl())
        assertEquals(setOf("com.a", "com.b"), next.takeVerdicts())
        assertTrue(next.takeVerdicts().isEmpty())
        assertTrue(next.take().isEmpty())
        assertTrue(props.isEmpty)
    }
}
