package dev.hfw.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** What the latest GitHub release says, compared with the installed version. */
sealed interface UpdateResult {
    class Available(val tag: String, val url: String, val apk: ApkAsset? = null) : UpdateResult
    data object UpToDate : UpdateResult
    data object Failed : UpdateResult
}

/** The APK attached to a release: where it lives, how big it should be and, when GitHub states one, its SHA-256. */
class ApkAsset(val url: String, val size: Long, val sha256: String?)

/**
 * Asks GitHub whether a newer release exists. It only ever reads: one GET to a fixed address, no body, no cookies, no account,
 * nothing about this device (no id, no package list, no version beyond the User-Agent product). It downloads and installs nothing.
 * Run it off the main thread, and only when the person allowed it (or asked for a check by hand).
 */
object UpdateChecker {
    private const val REPO = "everyoneexe/HFW"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val PAGE = "https://github.com/$REPO/"
    private const val MAX_BYTES = 256 * 1024

    fun check(installedVersion: String): UpdateResult = try {
        val conn = (URL(API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = false // a redirect would leave the fixed address; treat it as a failure
            useCaches = false
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "HFW-update-check")
        }
        try {
            if (conn.responseCode != 200) UpdateResult.Failed
            else parse(readLimited(conn), installedVersion)
        } finally {
            conn.disconnect()
        }
    } catch (_: Throwable) {
        UpdateResult.Failed
    }

    private fun readLimited(conn: HttpURLConnection): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        conn.inputStream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_BYTES) throw java.io.IOException("reply too large")
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /** The reply of the "latest release" endpoint; only a published, final release counts. */
    internal fun parse(body: String, installedVersion: String): UpdateResult {
        val o = JSONObject(body)
        if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) return UpdateResult.UpToDate
        val tag = o.optString("tag_name", "")
        val latest = Versions.parse(tag) ?: return UpdateResult.Failed
        val current = Versions.parse(installedVersion) ?: return UpdateResult.Failed
        if (!Versions.isNewer(latest, current)) return UpdateResult.UpToDate
        // only ever offer a page of this project; anything else in the reply is ignored
        val url = o.optString("html_url", "").takeIf { it.startsWith(PAGE) } ?: (PAGE + "releases/latest")
        return UpdateResult.Available(tag, url, apkOf(o))
    }

    /** The first `.apk` asset whose download address is a release download of this project; others are ignored. */
    private fun apkOf(release: JSONObject): ApkAsset? {
        val assets = release.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val url = a.optString("browser_download_url", "")
            val name = a.optString("name", "")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            // Never guess between builds: debug, test and unsigned APKs are not what a person should be handed to install.
            if (Regex("debug|test|unsigned|androidtest", RegexOption.IGNORE_CASE).containsMatchIn(name)) continue
            if (!url.startsWith(PAGE + "releases/download/")) continue
            val size = a.optLong("size", 0L)
            if (size <= 0L) continue
            val sha = a.optString("digest", "").removePrefix("sha256:").takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
            return ApkAsset(url, size, sha)
        }
        return null
    }
}

/** Release tags and version names: `v1.2.3`, `1.2`, `0.1.0-beta` (the part after a dash is ignored). */
object Versions {
    fun parse(text: String): List<Int>? {
        val core = text.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        val parts = core.split('.')
        if (parts.size > 4) return null
        return parts.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    }

    fun isNewer(latest: List<Int>, current: List<Int>): Boolean {
        for (i in 0 until maxOf(latest.size, current.size)) {
            val a = latest.getOrElse(i) { 0 }
            val b = current.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}
