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

class UpdateInstallerTest {
    @Test
    fun onlyGithubHostsOverHttpsAreFollowed() {
        assertTrue(UpdateInstaller.hostAllowed(java.net.URL("https://github.com/everyoneexe/HFW/releases/download/v1/a.apk")))
        assertTrue(UpdateInstaller.hostAllowed(java.net.URL("https://release-assets.githubusercontent.com/x")))
        assertTrue(UpdateInstaller.hostAllowed(java.net.URL("https://objects.githubusercontent.com/x")))
        assertFalse(UpdateInstaller.hostAllowed(java.net.URL("http://github.com/x")))
        assertFalse(UpdateInstaller.hostAllowed(java.net.URL("https://evilgithub.com/x")))
        assertFalse(UpdateInstaller.hostAllowed(java.net.URL("https://github.com.evil.example/x")))
    }

    @Test
    fun anApkAssetOfThisProjectIsPickedWithItsChecksum() {
        val sha = "a".repeat(64)
        val body = """{"tag_name":"v0.2.0","html_url":"https://github.com/everyoneexe/HFW/releases/tag/v0.2.0","assets":[
            {"name":"notes.txt","size":10,"browser_download_url":"https://github.com/everyoneexe/HFW/releases/download/v0.2.0/notes.txt"},
            {"name":"evil.apk","size":5,"browser_download_url":"https://evil.example/evil.apk"},
            {"name":"hfw.apk","size":1234,"digest":"sha256:$sha","browser_download_url":"https://github.com/everyoneexe/HFW/releases/download/v0.2.0/hfw.apk"}]}"""
        val r = UpdateChecker.parse(body, "0.1.0") as UpdateResult.Available
        assertEquals("https://github.com/everyoneexe/HFW/releases/download/v0.2.0/hfw.apk", r.apk!!.url)
        assertEquals(1234L, r.apk!!.size)
        assertEquals(sha, r.apk!!.sha256)
    }

    @Test
    fun aDebugApkListedFirstIsNeverOffered() {
        val body = """{"tag_name":"v0.2.0","html_url":"https://github.com/everyoneexe/HFW/releases/tag/v0.2.0","assets":[
            {"name":"hfw-debug.apk","size":99,"browser_download_url":"https://github.com/everyoneexe/HFW/releases/download/v0.2.0/hfw-debug.apk"},
            {"name":"hfw.apk","size":1234,"browser_download_url":"https://github.com/everyoneexe/HFW/releases/download/v0.2.0/hfw.apk"}]}"""
        val r = UpdateChecker.parse(body, "0.1.0") as UpdateResult.Available
        assertEquals("https://github.com/everyoneexe/HFW/releases/download/v0.2.0/hfw.apk", r.apk!!.url)
    }
}
