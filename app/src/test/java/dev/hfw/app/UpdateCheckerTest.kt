package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private fun v(s: String) = Versions.parse(s)!!

    @Test
    fun versionsParseAndCompare() {
        assertEquals(listOf(1, 2, 3), Versions.parse("v1.2.3"))
        assertEquals(listOf(0, 1, 0), Versions.parse("0.1.0-beta+7"))
        assertNull(Versions.parse("nightly"))
        assertNull(Versions.parse("1.x"))
        assertNull(Versions.parse(""))
        assertTrue(Versions.isNewer(v("0.2.0"), v("0.1.9")))
        assertTrue(Versions.isNewer(v("1.0"), v("0.9.9")))
        assertFalse(Versions.isNewer(v("1.0.0"), v("1.0")))
        assertFalse(Versions.isNewer(v("0.1.0"), v("0.1.0")))
        assertFalse(Versions.isNewer(v("0.1.0"), v("0.2.0")))
    }

    @Test
    fun aNewerFinalReleaseIsOfferedWithAProjectLinkOnly() {
        val body = """{"tag_name":"v0.2.0","html_url":"https://github.com/everyoneexe/HFW/releases/tag/v0.2.0","draft":false,"prerelease":false}"""
        val r = UpdateChecker.parse(body, "0.1.0") as UpdateResult.Available
        assertEquals("v0.2.0", r.tag)
        assertEquals("https://github.com/everyoneexe/HFW/releases/tag/v0.2.0", r.url)
        val evil = UpdateChecker.parse("""{"tag_name":"v9.0.0","html_url":"https://evil.example/x"}""", "0.1.0") as UpdateResult.Available
        assertEquals("https://github.com/everyoneexe/HFW/releases/latest", evil.url)
    }

    @Test
    fun olderEqualDraftPrereleaseAndGarbageOffersNothing() {
        assertEquals(UpdateResult.UpToDate, UpdateChecker.parse("""{"tag_name":"v0.1.0"}""", "0.1.0"))
        assertEquals(UpdateResult.UpToDate, UpdateChecker.parse("""{"tag_name":"v0.0.9"}""", "0.1.0"))
        assertEquals(UpdateResult.UpToDate, UpdateChecker.parse("""{"tag_name":"v5.0.0","prerelease":true}""", "0.1.0"))
        assertEquals(UpdateResult.UpToDate, UpdateChecker.parse("""{"tag_name":"v5.0.0","draft":true}""", "0.1.0"))
        assertEquals(UpdateResult.Failed, UpdateChecker.parse("""{"tag_name":"latest"}""", "0.1.0"))
        assertEquals(UpdateResult.Failed, UpdateChecker.parse("""{}""", "0.1.0"))
    }
}
