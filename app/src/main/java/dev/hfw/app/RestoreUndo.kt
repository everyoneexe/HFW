package dev.hfw.app

import dev.hfw.data.DurableFiles
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Durable undo log for the icon files a backup restore replaces, so a process death or power loss halfway cannot leave
 * a mix of old and new icons behind.
 *
 * [begin] stores a copy of every file about to be overwritten and then the journal, both before the first icon is
 * touched. The rules file is written last and carries the journal's id: a journal whose id is not in the rules belongs
 * to a restore that never completed, and [rollBack] puts the old files back. Undoing twice is safe.
 */
internal class RestoreUndo(private val dir: File, private val iconsDir: File) {
    private val journal = File(dir, "journal.json")

    /** Id of the restore that was running when the process died, or null. */
    fun pendingId(): String? = read()?.optString(KEY_ID)?.takeIf { it.isNotEmpty() }

    /** Throws when the old files or the journal could not be stored; nothing in the icon directory has changed then. */
    fun begin(id: String, names: Collection<String>) {
        check(discard()) { "old undo log cannot be removed" }
        dir.mkdirs()
        val created = JSONArray()
        for (name in names) {
            val live = File(iconsDir, name)
            if (live.isFile) DurableFiles.writeAtomically(File(dir, name).path, live.readBytes()) else created.put(name)
        }
        val root = JSONObject().put(KEY_ID, id).put(KEY_CREATED, created)
        DurableFiles.writeAtomically(journal.path, root.toString().toByteArray(Charsets.UTF_8))
    }

    /** Restores the old files. A file missing from the undo directory was already put back by an interrupted undo. */
    fun rollBack() {
        val created = read()?.optJSONArray(KEY_CREATED) ?: return
        for (i in 0 until created.length()) runCatching { File(iconsDir, created.getString(i)).delete() }
        dir.listFiles()?.filter { it.name.endsWith(".png") }?.forEach { old ->
            val live = File(iconsDir, old.name)
            // Never leave mismatched bytes behind: without the old file the provider falls back to the original icon.
            runCatching { DurableFiles.moveDurably(old, live.path) }.onFailure { live.delete() }
        }
    }

    /** Ends the restore, journal first. False when the journal is still there. */
    fun discard(): Boolean {
        if (!DurableFiles.deleteDurably(journal)) return false
        dir.deleteRecursively()
        return true
    }

    private fun read(): JSONObject? = runCatching { if (journal.isFile) JSONObject(journal.readText()) else null }.getOrNull()

    private companion object {
        const val KEY_ID = "id"
        const val KEY_CREATED = "created"
    }
}
