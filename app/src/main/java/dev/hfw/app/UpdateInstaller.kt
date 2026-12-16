package dev.hfw.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Fetches a release APK from this project's GitHub page and gives it to the system installer. The installer still asks the person,
 * and Android only accepts an update signed with the same key as the installed app.
 */
object UpdateInstaller {
    private const val MAX_APK = 200L * 1024 * 1024
    private const val MAX_REDIRECTS = 5

    fun mayInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    /** Opens the system page where this app can be allowed to install updates. */
    fun openInstallPermission(ctx: Context) {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Only GitHub's own hosts, over HTTPS; a release download is redirected to the githubusercontent.com family. */
    internal fun hostAllowed(url: URL): Boolean {
        if (url.protocol != "https") return false
        val h = url.host.lowercase()
        return h == "github.com" || h.endsWith(".github.com") || h == "githubusercontent.com" || h.endsWith(".githubusercontent.com")
    }

    /** Returns the downloaded file, or null when anything is off (host, size, checksum, network). [onProgress] gets 0..100. */
    fun download(ctx: Context, asset: ApkAsset, keepGoing: () -> Boolean = { true }, onProgress: (Int) -> Unit): File? {
        // Reject early: downloading up to 200 MiB only to discard it is wasteful.
        if (asset.sha256 == null) return null
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val tmp = File(dir, "hfw-update.apk.part")
        val out = File(dir, "hfw-update.apk")
        return try {
            var url = URL(asset.url)
            var conn: HttpURLConnection? = null
            var hops = 0
            while (true) {
                if (!hostAllowed(url) || hops > MAX_REDIRECTS) return null
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    instanceFollowRedirects = false
                    useCaches = false
                    setRequestProperty("User-Agent", "HFW-update-check")
                }
                val code = conn.responseCode
                if (code in 301..308 && code != 304) {
                    val next = conn.getHeaderField("Location")
                    if (next == null) { conn.disconnect(); return null }
                    conn.disconnect()
                    url = URL(url, next)
                    hops++
                    continue
                }
                if (code != 200) { conn.disconnect(); return null }
                break
            }
            val c = conn!!
            try {
                val limit = minOf(MAX_APK, asset.size)
                val md = MessageDigest.getInstance("SHA-256")
                var total = 0L
                var last = -1
                c.inputStream.use { input ->
                    tmp.outputStream().use { o ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > limit || !keepGoing()) return null
                            md.update(buf, 0, n)
                            o.write(buf, 0, n)
                            val p = (total * 100 / asset.size).toInt()
                            if (p != last) { last = p; onProgress(p) }
                        }
                    }
                }
                if (total != asset.size) return null
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                // Always require a digest: without one an attacker who controls a same-host redirect
                // (e.g. another GitHub repo) could substitute a different APK.
                if (asset.sha256 == null || !hex.equals(asset.sha256, ignoreCase = true)) return null
                if (!tmp.renameTo(out)) return null
                out
            } finally {
                c.disconnect()
            }
        } catch (_: Throwable) {
            null
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    fun install(ctx: Context, apk: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
