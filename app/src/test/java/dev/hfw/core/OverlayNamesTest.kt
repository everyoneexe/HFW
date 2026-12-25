package dev.hfw.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayNamesTest {
    private val scopes = listOf(null, 0, 10)

    /** Android's rule for overlay names: segments start with a letter, then letters, digits or '_'. */
    private val valid = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*")

    @Test
    fun packagesWithoutUnderscoreKeepTheLegacyName() {
        assertEquals("hfw_com_foo_bar", OverlayNames.current("com.foo.bar"))
        assertEquals("hfw_u10_com_foo_bar", OverlayNames.current("com.foo.bar", 10))
        assertEquals(listOf("hfw_com_foo_bar"), OverlayNames.all("com.foo.bar"))
        val long = "com." + "a".repeat(251)
        assertEquals("hfw_com_" + "a".repeat(251), OverlayNames.current(long))
    }

    @Test
    fun dottedAndUnderscoreSiblingsDoNotCollide() {
        val siblings = listOf("com.foo.bar.baz", "com.foo_bar.baz", "com.foo.bar_baz", "com.foo_bar_baz")
        for (scope in scopes) {
            assertEquals(siblings.size, siblings.map { OverlayNames.current(it, scope) }.toSet().size)
        }
    }

    @Test
    fun suffixedNamesAreDeterministic() {
        // pinned: a changed value would orphan overlays that persist across reboots
        assertEquals("hfw_com_foo_bar__" + sha256Prefix("com.foo_bar"), OverlayNames.current("com.foo_bar"))
        assertEquals("hfw_u10_com_foo_bar__" + sha256Prefix("com.foo_bar"), OverlayNames.current("com.foo_bar", 10))
        assertEquals(listOf(OverlayNames.current("com.foo_bar"), "hfw_com_foo_bar"), OverlayNames.all("com.foo_bar"))
    }

    @Test
    fun namesUseValidCharacters() {
        for (scope in scopes) for (pkg in listOf("com.foo.bar", "com.foo_bar", "A.b_C9._d")) {
            val name = OverlayNames.current(pkg, scope)
            assertTrue(name, name.startsWith("hfw_") && valid.matches(name))
        }
    }

    @Test
    fun longUnderscoreNamesStayShortAndDistinct() {
        val stem = "com." + "a_".repeat(125)
        for (scope in scopes) {
            val first = OverlayNames.current(stem + "b", scope)
            val second = OverlayNames.current(stem + "c", scope)
            assertEquals(200, first.length)
            assertTrue(valid.matches(first))
            assertNotEquals(first, second)
        }
    }

    @Test
    fun aTargetWithTwoRegisteredNamesCountsOnce() {
        val found = (OverlayNames.all("com.foo_bar") + OverlayNames.all("com.app", 10)).toSet()
        assertEquals(3, found.size)
        val targets = listOf("com.foo_bar" to null, "com.app" to 10, "com.app" to null)
        assertEquals(2, OverlayNames.stillRegistered(targets, found))
        assertEquals(0, OverlayNames.stillRegistered(targets, emptySet()))
    }

    private fun sha256Prefix(value: String) =
        java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
            .take(8).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun legacyOverlayIsKeptForAnyUserWhoMayStillSeeIt() {
        assertTrue(OverlayNames.legacyInUse(legacyEnabled = true, currentEnabled = false))
        assertTrue(OverlayNames.legacyInUse(legacyEnabled = true, currentEnabled = null))
        assertTrue(OverlayNames.legacyInUse(legacyEnabled = null, currentEnabled = false))
        assertFalse(OverlayNames.legacyInUse(legacyEnabled = true, currentEnabled = true))
        assertFalse(OverlayNames.legacyInUse(legacyEnabled = false, currentEnabled = false))
    }
}
