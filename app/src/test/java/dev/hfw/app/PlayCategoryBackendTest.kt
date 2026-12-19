package dev.hfw.app

import com.aurora.gplayapi.model.App
import dev.hfw.Identity
import dev.hfw.state.HideCategory
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class PlayCategoryBackendTest {
    @Test fun disabledBackendPerformsNoNetworkAndEmptyInputIsFree() {
        val dir = Files.createTempDirectory("hfw-play-disabled").toFile()
        try {
            var calls = 0
            val backend = PlayCategoryBackend(File(dir, "categories.json"), enabled = { false }, details = {
                calls++
                emptyList()
            })
            assertTrue(categories(backend, listOf("com.example")).isEmpty())
            assertTrue(categories(backend, emptyList()).isEmpty())
            assertEquals(0, calls)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun fetchDeduplicatesFiltersAndPersistsForOfflineReads() {
        val dir = Files.createTempDirectory("hfw-play-cache").toFile()
        try {
            val file = File(dir, "categories.json")
            val requests = mutableListOf<List<String>>()
            val backend = PlayCategoryBackend(file, enabled = { true }, now = { 1234L }, details = { names ->
                requests += names
                listOf(
                    app("com.example.social", " Social "),
                    app("com.example.game", "Action"),
                    app("com.example.unknown", "Tools"),
                )
            })
            val input = listOf(
                "com.example.social", "com.example.game", "com.example.unknown",
                "com.example.social", "android", Identity.PACKAGE,
            )
            val expected = mapOf(
                "com.example.social" to HideCategory.SOCIAL,
                "com.example.game" to HideCategory.GAME,
            )
            assertEquals(expected, categories(backend, input))
            assertEquals(listOf(listOf("com.example.social", "com.example.game", "com.example.unknown")), requests)

            // A second online read and a process restart in offline mode both use the persisted cache.
            assertEquals(expected, categories(backend, listOf("com.example.social", "com.example.game")))
            assertEquals(1, requests.size)
            val offline = PlayCategoryBackend(file, enabled = { false }, details = { error("offline network") })
            assertEquals(expected, categories(offline, input))

            val saved = JSONObject(file.readText())
            val entry = saved.getJSONObject("entries").getJSONObject("com.example.social")
            assertEquals(HideCategory.SOCIAL, entry.getInt("mask"))
            assertEquals("Social", entry.getString("category"))
            assertEquals(1234L, entry.getLong("fetchedAt"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun resultsAreJoinedByPackageNameAndUnexpectedAppsAreIgnored() {
        val dir = Files.createTempDirectory("hfw-play-join").toFile()
        try {
            val backend = PlayCategoryBackend(File(dir, "categories.json"), enabled = { true }, details = {
                listOf(
                    app("com.unexpected", "Social"),
                    app("com.second", "Productivity"),
                    app("com.first", "Social"),
                )
            })
            val result = categories(backend, listOf("com.first", "com.second"))
            assertEquals(HideCategory.SOCIAL, result["com.first"])
            assertEquals(HideCategory.PRODUCTIVITY, result["com.second"])
            assertFalse(result.containsKey("com.unexpected"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun failedRefreshKeepsThePreviousCacheAndPublishesNoPartialResult() {
        val dir = Files.createTempDirectory("hfw-play-failure").toFile()
        try {
            val file = File(dir, "categories.json")
            val seed = PlayCategoryBackend(file, enabled = { true }, details = {
                listOf(app("com.cached", "Social"))
            })
            assertEquals(HideCategory.SOCIAL, categories(seed, listOf("com.cached"))["com.cached"])
            val before = file.readBytes()

            val failing = PlayCategoryBackend(file, enabled = { true }, details = {
                throw IOException("offline")
            })
            assertThrows(IOException::class.java) {
                categories(failing, listOf("com.cached", "com.missing"))
            }
            assertArrayEquals(before, file.readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun malformedCacheIsRejectedAsAWholeWithoutNetwork() {
        val dir = Files.createTempDirectory("hfw-play-invalid").toFile()
        try {
            val file = File(dir, "categories.json")
            file.writeText("""{"schema":1,"entries":{"com.bad":{"mask":999,"category":"Social","fetchedAt":1}}}""")
            var calls = 0
            val backend = PlayCategoryBackend(file, enabled = { false }, details = {
                calls++
                emptyList()
            })
            assertTrue(categories(backend, listOf("com.bad")).isEmpty())
            assertEquals(0, calls)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun disablingDuringFetchDiscardsTheFetchedResult() {
        val dir = Files.createTempDirectory("hfw-play-toggle").toFile()
        try {
            var allowed = true
            val file = File(dir, "categories.json")
            val backend = PlayCategoryBackend(file, enabled = { allowed }, details = {
                allowed = false
                listOf(app("com.example", "Social"))
            })
            assertTrue(categories(backend, listOf("com.example")).isEmpty())
            assertFalse(file.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun previewFetchUsesOnlyPreviewAuthorityAndDoesNotLeakIntoRegularReads() {
        val dir = Files.createTempDirectory("hfw-play-preview").toFile()
        try {
            val file = File(dir, "categories.json")
            var previewAllowed = true
            var regularAllowed = false
            val requests = mutableListOf<List<String>>()
            val backend = PlayCategoryBackend(
                file,
                enabled = { regularAllowed },
                previewEnabled = { previewAllowed },
                details = { names ->
                    requests += names
                    listOf(app("com.example.social", "Social"))
                },
            )
            val previewResult = runBlocking { backend.categories(listOf("com.example.social"), preview = true) }
            assertEquals(HideCategory.SOCIAL, previewResult["com.example.social"])
            assertFalse("preview must not persist its results", file.exists())
            assertTrue("regular call must not reuse preview results", categories(backend, listOf("com.example.social")).isEmpty())
            assertEquals(1, requests.size)
            // A second preview request is served from the in-memory preview map, not the network.
            assertEquals(HideCategory.SOCIAL, runBlocking { backend.categories(listOf("com.example.social"), preview = true) }["com.example.social"])
            assertEquals(1, requests.size)

            // A fresh offline backend cannot see the preview result; only real network access can authorize a fetch.
            val offline = PlayCategoryBackend(file, enabled = { false }, details = { error("offline network") })
            assertTrue(categories(offline, listOf("com.example.social")).isEmpty())
            regularAllowed = true
            assertEquals(HideCategory.SOCIAL, categories(backend, listOf("com.example.social"))["com.example.social"])
            assertEquals(2, requests.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun entryCountLimitEvictsOldestAndAllowsOfflineReload() {
        val dir = Files.createTempDirectory("hfw-play-count-limit").toFile()
        try {
            val file = File(dir, "categories.json")
            val apps = (0..10_000).map { index -> app("com.p" + index.toString().padStart(5, '0'), "SOCIAL") }
            val backend = PlayCategoryBackend(file, enabled = { true }, now = { 1L }, details = { apps })
            val result = categories(backend, apps.map { it.packageName })
            assertEquals(10_000, result.size)
            assertFalse(result.containsKey("com.p00000"))
            assertEquals(HideCategory.SOCIAL, result["com.p10000"])

            val saved = JSONObject(file.readText()).getJSONObject("entries")
            assertEquals(10_000, saved.length())
            assertTrue(file.length() <= 1_048_576L)
            val offline = PlayCategoryBackend(file, enabled = { false }, details = { error("offline network") })
            assertEquals(HideCategory.SOCIAL, categories(offline, listOf("com.p10000"))["com.p10000"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun byteLimitEvictsOldestEntriesAndKeepsNewestMappingsReadable() {
        val dir = Files.createTempDirectory("hfw-play-byte-limit").toFile()
        try {
            val file = File(dir, "categories.json")
            val largeCategory = "MUSIC${" ".repeat(20_480)}&${" ".repeat(20_480)}AUDIO"
            val seeded = PlayCategoryBackend(file, enabled = { true }, now = { 1L }, details = {
                (0 until 50).map { index -> app("com.old$index", largeCategory) }
            })
            val seededCount = categories(seeded, (0 until 50).map { "com.old$it" }).size
            assertTrue(seededCount > 0)
            val beforeEntries = JSONObject(file.readText()).getJSONObject("entries").length()
            assertEquals(seededCount, beforeEntries)
            assertTrue(file.length() <= 1_048_576L)

            val fresh = PlayCategoryBackend(file, enabled = { true }, now = { 2L }, details = {
                listOf(app("com.new1", largeCategory), app("com.new2", largeCategory))
            })
            categories(fresh, listOf("com.new1", "com.new2"))
            val saved = JSONObject(file.readText()).getJSONObject("entries")
            assertTrue(saved.length() < beforeEntries + 2)
            assertTrue(saved.has("com.new1"))
            assertTrue(saved.has("com.new2"))
            assertTrue(file.length() <= 1_048_576L)

            val offline = PlayCategoryBackend(file, enabled = { false }, details = { error("offline network") })
            assertEquals(HideCategory.AUDIO, categories(offline, listOf("com.new1"))["com.new1"])
            assertEquals(HideCategory.AUDIO, categories(offline, listOf("com.new2"))["com.new2"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun singleOversizedEntryIsRejectedWithoutWritingAnUnreadableCache() {
        val dir = Files.createTempDirectory("hfw-play-oversized-entry").toFile()
        try {
            val file = File(dir, "categories.json")
            val oversized = "MUSIC${" ".repeat(1_100_000)}&${" ".repeat(1_100_000)}AUDIO"
            val backend = PlayCategoryBackend(file, enabled = { true }, details = {
                listOf(app("com.example", oversized))
            })
            assertThrows(IOException::class.java) {
                categories(backend, listOf("com.example"))
            }
            assertFalse(file.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun categories(backend: PlayCategoryBackend, packages: Collection<String>): Map<String, Int> =
        runBlocking { backend.categories(packages) }

    private fun app(pkg: String, category: String): App = App(packageName = pkg, categoryName = category)
}
