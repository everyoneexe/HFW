package dev.hfw.app

import com.aurora.gplayapi.engine.OkHttpEngine
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.web.WebPlayClient
import dev.hfw.Identity
import dev.hfw.data.DurableFiles
import dev.hfw.state.HideCategory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Application-side Play metadata backend. It schedules no work itself and never runs in system_server.
 * Callers keep Android's ApplicationInfo category as the local fallback; this class supplies only remote/cache matches.
 */
class PlayCategoryBackend(
    private val cacheFile: File,
    private val enabled: () -> Boolean,
    details: (suspend (List<String>) -> List<App>)? = null,
    private val now: () -> Long = System::currentTimeMillis,
    private val previewEnabled: () -> Boolean = { false },
) {
    private val details: suspend (List<String>) -> List<App> = details ?: run {
        val web = WebPlayClient(OkHttpEngine(OkHttpClient()), Locale.US)
        val fetch: suspend (List<String>) -> List<App> = { names -> web.apps.details(names) }
        fetch
    }

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, CacheEntry>()
    /** Packages Google had no usable category for (sideloaded apps and the like), so they are not asked again for a while. Kept in memory only. */
    private val misses = HashMap<String, Long>()
    /** Wizard preview results: in memory only and never consulted by regular scans or persisted to disk. */
    private val previewEntries = LinkedHashMap<String, CacheEntry>()
    private val previewMisses = HashMap<String, Long>()
    private var loaded = false

    /** Returns only valid Play mappings. Unknown, omitted and disabled results stay absent rather than becoming mask zero. */
    suspend fun categories(packageNames: Collection<String>, preview: Boolean = false): Map<String, Int> = mutex.withLock {
        loadLocked()
        val requested = packageNames.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "android" && it != Identity.PACKAGE }
            .distinct()
            .toList()
        if (requested.isEmpty()) return@withLock emptyMap()

        val gate = if (preview) previewEnabled else enabled
        val missStore = if (preview) previewMisses else misses
        if (gate()) {
            val asked = now()
            val missing = requested.filter {
                it !in entries && !(preview && it in previewEntries) &&
                    (missStore[it]?.let { t -> asked - t >= MISS_TTL_MS } ?: true)
            }
            if (missing.isNotEmpty()) {
                // A failed request throws before mutating the cache, so callers never receive a mixed old/new fetch.
                val apps = details(missing)
                // If the authority was revoked while the request was in flight, discard the fetched result.
                if (gate()) {
                    val fetchedAt = now()
                    val fresh = LinkedHashMap<String, CacheEntry>()
                    for (pkg in missing) missStore[pkg] = fetchedAt
                    for (app in apps) {
                        val pkg = app.packageName
                        if (pkg !in missing) continue
                        val mask = PlayCategoryMapping.maskFor(app.categoryName)
                        if (mask != 0) { fresh[pkg] = CacheEntry(mask, app.categoryName.trim(), fetchedAt); missStore.remove(pkg) }
                    }
                    if (fresh.isNotEmpty()) {
                        if (preview) {
                            previewEntries.putAll(fresh)
                        } else {
                            val updated = LinkedHashMap(entries).apply { putAll(fresh) }
                            val persisted = writeLocked(updated)
                            entries.clear()
                            entries.putAll(persisted)
                        }
                    }
                }
            }
        }

        requested.mapNotNull { pkg ->
            val entry = entries[pkg] ?: if (preview) previewEntries[pkg] else null
            entry?.let { pkg to it.mask }
        }.toMap(LinkedHashMap())
    }

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        if (!cacheFile.isFile || cacheFile.length() > MAX_CACHE_BYTES) return
        val decoded = try {
            decode(JSONObject(cacheFile.readText()))
        } catch (_: Throwable) {
            // A malformed or oversized cache is unclassified as a whole, never partially applied.
            return
        }
        entries.putAll(decoded)
    }

    private fun writeLocked(updated: Map<String, CacheEntry>): Map<String, CacheEntry> {
        val candidates = LinkedHashMap(updated)
        val entrySizes = candidates.mapValuesTo(mutableMapOf()) { (pkg, entry) ->
            encodedEntry(pkg, entry).toByteArray(Charsets.UTF_8).size
        }
        var byteSize = EMPTY_CACHE_BYTES + entrySizes.values.sumOf { it.toLong() } +
            (candidates.size - 1).coerceAtLeast(0)

        while ((candidates.size > MAX_CACHE_ENTRIES || byteSize > MAX_CACHE_BYTES) && candidates.isNotEmpty()) {
            val oldest = candidates.entries.minWithOrNull(
                compareBy<Map.Entry<String, CacheEntry>> { it.value.fetchedAt }.thenBy { it.key },
            )?.key ?: break
            // Removing one entry also removes one comma unless it was the last entry.
            byteSize -= entrySizes.getValue(oldest) + if (candidates.size > 1) 1 else 0
            candidates.remove(oldest)
            entrySizes.remove(oldest)
        }
        if (candidates.isEmpty() || byteSize > MAX_CACHE_BYTES) {
            throw IOException("Category cache cannot fit within $MAX_CACHE_BYTES bytes")
        }

        val encoded = encode(candidates).toByteArray(Charsets.UTF_8)
        if (candidates.size > MAX_CACHE_ENTRIES || encoded.size.toLong() > MAX_CACHE_BYTES) {
            throw IOException("Category cache exceeds persistence limits")
        }
        cacheFile.parentFile?.let { parent ->
            if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot create ${parent.path}")
        }
        DurableFiles.writeAtomically(cacheFile.path, encoded)
        return candidates
    }

    private data class CacheEntry(val mask: Int, val categoryName: String, val fetchedAt: Long)

    companion object {
        private const val SCHEMA = 1
        private const val MAX_CACHE_BYTES = 1_048_576L
        private const val MAX_CACHE_ENTRIES = 10_000
        private const val MISS_TTL_MS = 24L * 3_600_000L
        private val EMPTY_CACHE_BYTES = JSONObject()
            .put("schema", SCHEMA)
            .put("entries", JSONObject())
            .toString()
            .toByteArray(Charsets.UTF_8).size

        private fun encodedEntry(pkg: String, entry: CacheEntry): String {
            val value = JSONObject()
                .put("mask", entry.mask)
                .put("category", entry.categoryName)
                .put("fetchedAt", entry.fetchedAt)
            return "${JSONObject.quote(pkg)}:$value"
        }

        private fun decode(root: JSONObject): Map<String, CacheEntry> {
            require(root.getInt("schema") == SCHEMA)
            val objectEntries = root.getJSONObject("entries")
            require(objectEntries.length() <= MAX_CACHE_ENTRIES)
            val out = LinkedHashMap<String, CacheEntry>()
            for (key in objectEntries.keys()) {
                require(key.isNotBlank() && key == key.trim())
                val item = objectEntries.getJSONObject(key)
                val mask = item.getInt("mask")
                val category = item.getString("category")
                val fetchedAt = item.getLong("fetchedAt")
                require(mask != 0 && (mask and HideCategory.CATEGORIES.inv()) == 0)
                require(category.isNotBlank())
                require(fetchedAt >= 0)
                out[key] = CacheEntry(mask, category, fetchedAt)
            }
            return out
        }

        private fun encode(entries: Map<String, CacheEntry>): String {
            val objectEntries = JSONObject()
            for ((pkg, entry) in entries.toSortedMap()) {
                objectEntries.put(
                    pkg,
                    JSONObject()
                        .put("mask", entry.mask)
                        .put("category", entry.categoryName)
                        .put("fetchedAt", entry.fetchedAt),
                )
            }
            return JSONObject().put("schema", SCHEMA).put("entries", objectEntries).toString()
        }
    }
}
