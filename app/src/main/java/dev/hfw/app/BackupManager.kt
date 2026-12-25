package dev.hfw.app

import dev.hfw.Identity
import dev.hfw.data.DurableFiles
import dev.hfw.state.Limits
import dev.hfw.state.Pkg
import dev.hfw.state.StateCodec
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/** Why an export did not happen. Each one gets its own message, so the user knows what to change. */
enum class ExportFailure { TOO_MANY_ENTRIES, TOO_LARGE, ICON_TOO_LARGE, IO }

/** Why an import did not happen (nothing was changed in any of these cases). */
enum class ImportFailure { NOT_A_BACKUP, NEWER_VERSION, TOO_LARGE, WRITE_FAILED }

class ExportResult(val failure: ExportFailure? = null) {
    val ok: Boolean get() = failure == null
}

/** [droppedIcons]: icon rules the file could not restore (missing or unreadable PNG); their names and hide rules were still restored. */
class ImportResult(val failure: ImportFailure? = null, val droppedIcons: Int = 0) {
    val ok: Boolean get() = failure == null
}

/** Exports and imports `rules.json` + active icon PNGs + a small `manifest.json` as a bounded, zip-slip-safe `.zip` archive. */
object BackupManager {
    private const val RULES_ENTRY = "rules.json"
    private const val MANIFEST_ENTRY = "manifest.json"
    private const val ICONS_PREFIX = "icons/"
    /**
     * Decompressed size of one archive, export and import alike. Icons are streamed, so this bounds private disk space
     * and time rather than memory: several hundred layered icons of up to [Limits.LAYERED_TARGET_BYTES] each.
     */
    internal const val MAX_TOTAL_BYTES = 256 * 1024 * 1024
    internal const val MAX_ENTRIES = Limits.MAX_PACKAGES + 16

    /** [appVersion] and [now] only go into the informational manifest. */
    fun exportZip(
        store: RuleStore,
        out: OutputStream,
        appVersion: String = "",
        now: Long = System.currentTimeMillis(),
        maxTotalBytes: Int = MAX_TOTAL_BYTES,
    ): ExportResult = try {
        store.exportSnapshot(maxTotalBytes).use { snap ->
            val icons = snap.icons
            val rules = StateCodec.encodeText(snap.state, includeRuntime = false).toByteArray(Charsets.UTF_8)
            // Never write an archive that importZip would refuse: apply the same limits up front.
            if (snap.oversized > 0) return ExportResult(ExportFailure.ICON_TOO_LARGE)
            if (snap.tooLarge) return ExportResult(ExportFailure.TOO_LARGE)
            if (snap.incomplete > 0) return ExportResult(ExportFailure.IO)
            if (icons.size + 2 > MAX_ENTRIES) return ExportResult(ExportFailure.TOO_MANY_ENTRIES)
            if (rules.size > Limits.MAX_RULES_BYTES) return ExportResult(ExportFailure.TOO_LARGE)
            val manifest = JSONObject()
                .put("format", 1)
                .put("schema", Identity.SCHEMA)
                .put("app", appVersion)
                .put("created", now)
                .put("icons", icons.size)
                .toString().toByteArray(Charsets.UTF_8)
            var total = (rules.size + manifest.size).toLong()
            if (total > maxTotalBytes) return ExportResult(ExportFailure.TOO_LARGE)
            for ((_, file) in icons) {
                val length = file.length()
                if (length == 0L || length > Limits.MAX_ICON_BYTES) return ExportResult(ExportFailure.ICON_TOO_LARGE)
                total += length
                if (total > maxTotalBytes) return ExportResult(ExportFailure.TOO_LARGE)
            }
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry(MANIFEST_ENTRY))
                zos.write(manifest)
                zos.closeEntry()

                zos.putNextEntry(ZipEntry(RULES_ENTRY))
                zos.write(rules)
                zos.closeEntry()

                for ((name, file) in icons) {
                    zos.putNextEntry(ZipEntry("$ICONS_PREFIX$name"))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            ExportResult()
        }
    } catch (_: Throwable) {
        ExportResult(ExportFailure.IO)
    }

    fun importZip(
        store: RuleStore,
        input: InputStream,
        validatePng: (ByteArray) -> Boolean = { IconCodec.decodePng(it) != null },
    ): ImportResult = importZip(store, input, MAX_TOTAL_BYTES, validatePng)

    internal fun importZip(
        store: RuleStore,
        input: InputStream,
        maxTotalBytes: Int,
        validatePng: (ByteArray) -> Boolean,
    ): ImportResult {
        var staging: File? = null
        return try {
            val stagingDir = store.newStagingDir().also { staging = it }
            readAndRestore(store, input, stagingDir, maxTotalBytes, validatePng)
        } catch (_: StagingFailed) {
            ImportResult(ImportFailure.WRITE_FAILED)
        } catch (_: Throwable) {
            ImportResult(if (staging == null) ImportFailure.WRITE_FAILED else ImportFailure.NOT_A_BACKUP)
        } finally {
            staging?.deleteRecursively()
        }
    }

    /** A validated icon could not be written to private storage (full disk), which says nothing about the archive. */
    private class StagingFailed : Exception()

    private fun readAndRestore(
        store: RuleStore,
        input: InputStream,
        staging: File,
        maxTotalBytes: Int,
        validatePng: (ByteArray) -> Boolean,
    ): ImportResult {
        var rulesBytes: ByteArray? = null
        val icons = LinkedHashMap<String, File>()
        var totalBytes = 0
        var entries = 0

        ZipInputStream(input).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (++entries > MAX_ENTRIES) return ImportResult(ImportFailure.TOO_LARGE)
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val name = entry.name
                if (name.contains("..") || name.startsWith("/") || name.contains("\\")) return ImportResult(ImportFailure.NOT_A_BACKUP)

                when {
                    name == RULES_ENTRY -> {
                        val bytes = readBounded(zis, Limits.MAX_RULES_BYTES) ?: return ImportResult(ImportFailure.TOO_LARGE)
                        totalBytes += bytes.size
                        if (totalBytes > maxTotalBytes) return ImportResult(ImportFailure.TOO_LARGE)
                        rulesBytes = bytes
                    }
                    name.startsWith(ICONS_PREFIX) -> {
                        val fileName = name.removePrefix(ICONS_PREFIX)
                        if (!isValidIconFileName(fileName)) {
                            val skipped = drainBounded(zis, maxTotalBytes - totalBytes) ?: return ImportResult(ImportFailure.TOO_LARGE)
                            totalBytes += skipped
                            zis.closeEntry()
                            continue
                        }
                        val bytes = readBounded(zis, Limits.MAX_ICON_BYTES)
                        if (bytes == null) return ImportResult(ImportFailure.TOO_LARGE)
                        totalBytes += bytes.size
                        if (totalBytes > maxTotalBytes) return ImportResult(ImportFailure.TOO_LARGE)
                        if (bytes.isNotEmpty() && validatePng(bytes)) {
                            val file = File(staging, fileName)
                            try {
                                DurableFiles.writeAtomically(file.path, bytes)
                            } catch (_: Throwable) {
                                throw StagingFailed()
                            }
                            icons[fileName] = file
                        }
                    }
                    else -> {
                        // Unknown entries are tolerated, but their decompressed bytes still count against the same budget.
                        val skipped = drainBounded(zis, maxTotalBytes - totalBytes) ?: return ImportResult(ImportFailure.TOO_LARGE)
                        totalBytes += skipped
                    }
                }
                zis.closeEntry()
            }
        }

        val rawRules = rulesBytes ?: return ImportResult(ImportFailure.NOT_A_BACKUP)
        val text = rawRules.toString(Charsets.UTF_8)
        val state = StateCodec.decodeText(text, strict = true)
            ?: return ImportResult(if (isNewerSchema(text)) ImportFailure.NEWER_VERSION else ImportFailure.NOT_A_BACKUP)
        val dropped = store.restoreBackup(state, icons) ?: return ImportResult(ImportFailure.WRITE_FAILED)
        return ImportResult(droppedIcons = dropped)
    }

    private fun isNewerSchema(text: String): Boolean = try {
        JSONObject(text).optInt("schema", Identity.SCHEMA) > Identity.SCHEMA
    } catch (_: Throwable) {
        false
    }

    private fun isValidIconFileName(fileName: String): Boolean {
        if (!fileName.endsWith(".png") || fileName.contains('/')) return false
        val base = fileName.removeSuffix(".png")
        val sep = base.indexOf('_')
        val pkg = if (sep > 0 && base.substring(0, sep).toIntOrNull() != null) base.substring(sep + 1) else base
        return Pkg.isValid(pkg)
    }

    private fun drainBounded(input: InputStream, maxBytes: Int): Int? {
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) return total
            total += n
            if (total > maxBytes) return null
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
