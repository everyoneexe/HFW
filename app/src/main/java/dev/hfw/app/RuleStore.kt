package dev.hfw.app

import dev.hfw.data.DurableFiles
import dev.hfw.state.AppRule
import dev.hfw.state.Canonical
import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.OpCodec
import dev.hfw.state.PendingQueue
import dev.hfw.state.Reducer
import dev.hfw.state.StateCodec
import dev.hfw.state.StateData
import dev.hfw.state.StateTransfer
import dev.hfw.state.neutralState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID

/**
 * The manager's authoritative copy of what the user chose (hide choices, names, icon revisions), plus the icon PNGs
 * and the offline queue of edits the hook has not acknowledged yet. system_server's state is a replica of this.
 */
class RuleStore(private val dir: File) {
    private val lock = Any()

    /** One queued edit. The instance is its identity: an equal edit queued again is a different entry. */
    private class Entry(val op: Op)

    /** What [batch] hands out: the ops, remembering which queue entries they are so [ack] removes only those. */
    private class Batch(val entries: List<Entry>) : AbstractList<Op>() {
        override val size: Int get() = entries.size
        override fun get(index: Int): Op = entries[index].op
    }

    /** Bumped (under [lock]) before any icon file is written or deleted; lets [exportSnapshot] copy without the lock. */
    private var iconGeneration = 0L

    @Volatile
    var state: StateData = StateData()
        private set

    @Volatile
    private var queue: List<Entry> = emptyList()

    private val undo = RestoreUndo(File(dir, "restore-undo"), iconsDir())

    /** Written into the rules file for as long as the undo journal of that restore exists: it marks the restore as complete. */
    private var restoreId: String? = null

    @Volatile
    var everSynced: Boolean = false
        private set

    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> get() = _changes

    val pendingCount: Int get() = queue.size

    private fun rulesFile() = File(dir, "rules.json")
    private fun rulesBackupFile() = File(dir, "rules.json.bak")
    private fun pendingFile() = File(dir, "pending.json")
    private fun syncedFile() = File(dir, "synced")
    private fun iconsDir() = File(dir, "icons")
    private fun iconFile(pkg: String) = File(iconsDir(), "$pkg.png")
    private fun iconFile(userId: Int, pkg: String) = File(iconsDir(), "${userId}_$pkg.png")

    private fun iconFileForKey(key: String): File {
        val sep = key.indexOf(':')
        if (sep > 0) {
            val uid = key.substring(0, sep).toIntOrNull()
            if (uid != null) return iconFile(uid, key.substring(sep + 1))
        }
        return iconFile(key)
    }

    init {
        dir.mkdirs()
        iconsDir().mkdirs()
        // Left behind only when the process died during an export or import.
        dir.listFiles()?.forEach { if (it.name.startsWith(STAGING_PREFIX)) it.deleteRecursively() }
        var embeddedQueue: org.json.JSONArray? = null
        var completedRestore: String? = null
        for (f in listOf(rulesFile(), rulesBackupFile())) {
            val root = try { if (f.isFile) JSONObject(f.readText()) else null } catch (_: Throwable) { null }
            val d = root?.let { StateCodec.fromJson(it, strict = false) }
            if (d != null) {
                state = local(d)
                embeddedQueue = root.optJSONArray("pending")
                completedRestore = root.optString(KEY_RESTORE)
                break
            }
        }
        queue = try {
            embeddedQueue?.let { OpCodec.decodeOps(it) ?: emptyList() } ?: run {
                val f = pendingFile()
                if (f.isFile) OpCodec.decodeOps(JSONObject(f.readText()).getJSONArray("ops")) ?: emptyList() else emptyList()
            }
        } catch (_: Throwable) {
            // The embedded queue stays authoritative, including when it is malformed; never replay a stale mirror.
            emptyList()
        }.map(::Entry)
        everSynced = syncedFile().exists()
        finishInterruptedRestore(completedRestore)
    }

    /** The process died during a restore: keep the new icons if the new rules were written, otherwise bring the old ones back. */
    private fun finishInterruptedRestore(completedRestore: String?) {
        val id = undo.pendingId()
        if (id != null) {
            if (id == completedRestore) cleanupIcons(state) else undo.rollBack()
        }
        if (!undo.discard()) restoreId = id
    }

    private fun local(d: StateData) = d.copy(
        rev = 0L,
        // Reset tombstones are local semantics too: an explicit per-profile reset must suppress the global fallback.
        apps = d.apps.mapValues {
            AppRule(label = it.value.label, iconRev = it.value.iconRev, changedAt = it.value.changedAt)
        },
        // A profile entry with no positive revision and no reset timestamp is only overlay bookkeeping: it must not
        // shadow the global icon, so the manager row and the launcher lookup agree on inheritance.
        icons = d.icons.mapValues { (_, m) ->
            m.mapValues { AppRule(iconRev = it.value.iconRev, changedAt = it.value.changedAt) }
                .filterValues { it.iconRev > 0L || it.changedAt > 0L }
        }.filterValues { it.isNotEmpty() },
    )

    fun nextIconRev(pkg: String, userId: Int? = null): Long {
        val cur = if (userId != null) state.iconRuleOf(pkg, userId)?.iconRev else state.apps[pkg]?.iconRev
        return maxOf(System.currentTimeMillis(), (cur ?: 0L) + 1)
    }

    /** Applies [ops] to the local copy, queues them for the hook, and stores [icon] / [extraIcons] (`pkg` or `userId:pkg` to PNG) first. False = refused, nothing changed. */
    fun apply(
        ops: List<Op>,
        icon: Pair<String, ByteArray>? = null,
        extraIcons: List<Pair<String, ByteArray>> = emptyList(),
    ): Boolean = synchronized(lock) {
        val reduced = try {
            Reducer.reduce(state, ops, System.currentTimeMillis())
        } catch (_: IllegalArgumentException) {
            return false
        }
        val allIcons = if (icon != null) extraIcons + icon else extraIcons
        // Remember every icon file that is overwritten: a failure halfway (or while saving the rules) must leave the old icons as they were.
        val previous = LinkedHashMap<File, ByteArray?>()
        val replaced = HashSet<File>() // files whose new content was successfully written
        fun rollback() {
            for ((f, old) in previous) {
                // Only touch files that were actually replaced; an unreplaced file still holds valid data.
                if (f !in replaced) continue
                val ok = runCatching {
                    if (old == null) f.delete() else { DurableFiles.writeAtomically(f.path, old); true }
                }.getOrDefault(false)
                if (ok != true) {
                    // Rollback itself failed (disk full): delete the mismatched file so the provider
                    // falls back to the original icon instead of showing wrong bytes.
                    runCatching { f.delete() }
                }
            }
        }
        if (allIcons.isNotEmpty()) iconGeneration++
        for ((k, bytes) in allIcons) {
            val f = iconFileForKey(k)
            if (f !in previous) previous[f] = try { if (f.isFile) f.readBytes() else null } catch (_: Throwable) { rollback(); return false }
            try { DurableFiles.writeAtomically(f.path, bytes); replaced.add(f) } catch (_: Throwable) { rollback(); return false }
        }
        val next = local(reduced.data)
        var q = PendingQueue.coalesce(queue.map { it.op } + ops)
        if (q.size > PendingQueue.MAX) {
            // Replace carries the state, but not the forced launcher work. Keep the bounded refresh chunks behind it.
            q = listOf(Op.Replace(next)) + q.filterIsInstance<Op.Refresh>()
            // An enormous refresh can exceed the limit even after the state was folded into Replace.
            if (q.size > PendingQueue.MAX) { rollback(); return false }
        }
        if (!persist(next, q, allowOversizedShrink = true)) { rollback(); return false }
        state = next
        queue = entriesFor(q, ops)
        cleanupIcons(next)
        _changes.value++
        true
    }

    /**
     * Queue entries for the coalesced [q]: an op that stayed queued keeps its entry, anything in [added] gets a new one.
     * Coalescing rebuilds Auto and Refresh each time, so those also keep their entry when [added] cannot have changed them.
     */
    private fun entriesFor(q: List<Op>, added: List<Op>): List<Entry> {
        val kept = IdentityHashMap<Op, Entry>()
        for (e in queue) kept[e.op] = e
        for (op in added) kept.remove(op)
        val rebuilt = queue.filter {
            (it.op is Op.Auto && added.none { op -> op is Op.Auto }) ||
                (it.op is Op.Refresh && added.none { op -> op is Op.Refresh })
        }
        return q.map { op -> kept[op] ?: rebuilt.firstOrNull { it.op == op } ?: Entry(op) }
    }

    /** What the provider hands to system_server: the PNG and the revision it belongs to. */
    fun iconBytes(pkg: String, userId: Int? = null): Pair<ByteArray, Long>? = synchronized(lock) {
        iconBytesLocked(pkg, userId)
    }

    /** Atomically resolves a profile icon and its optional global fallback for legacy process hooks. */
    fun iconForProfile(pkg: String, userId: Int?): Pair<ByteArray, Long>? = synchronized(lock) {
        val profileRule = if (userId != null) state.icons[userId]?.get(pkg) else null
        iconBytesLocked(pkg, userId)
            ?: if (userId != null && (profileRule == null || (profileRule.iconRev <= 0L && profileRule.changedAt <= 0L))) {
                iconBytesLocked(pkg)
            } else {
                null
            }
    }

    private fun iconBytesLocked(pkg: String, userId: Int? = null): Pair<ByteArray, Long>? {
        val rev = if (userId != null) (state.icons[userId]?.get(pkg)?.iconRev ?: 0L) else (state.apps[pkg]?.iconRev ?: 0L)
        if (rev <= 0L) return null
        val f = if (userId != null) iconFile(userId, pkg) else iconFile(pkg)
        if (!f.isFile || f.length() > 2_000_000) return null
        return try { f.readBytes() to rev } catch (_: Throwable) { null }
    }

    /** Next ops to send, bounded by count and encoded size. */
    fun batch(maxOps: Int, maxChars: Int): List<Op> {
        val pending = synchronized(lock) { queue } // immutable; encoded outside the lock
        val out = ArrayList<Entry>()
        var size = 0
        for (entry in pending) {
            val n = OpCodec.encodeOps(listOf(entry.op)).toString().length
            if (out.isNotEmpty() && (out.size >= maxOps || size + n > maxChars)) break
            out.add(entry)
            size += n
        }
        return Batch(out)
    }

    /**
     * Removes the sent edits that are still queued unchanged; anything queued since [batch] stays. A list not obtained
     * from [batch] is matched by op instance. Commits state and acknowledgment in one file. Legacy oversized stores are
     * encoded without the new size rejection.
     */
    fun ack(sent: List<Op>): Boolean = synchronized(lock) {
        val done = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        if (sent is Batch) done.addAll(sent.entries) else done.addAll(sent)
        val next = queue.filterNot { it in done || (sent !is Batch && it.op in done) }
        val root = StateCodec.toJson(state, includeRuntime = false)
        root.put("pending", OpCodec.encodeOps(next.map { it.op }))
        // Without the marker the next start would undo a completed restore whose journal could not be deleted.
        restoreId?.let { root.put(KEY_RESTORE, it) }
        val bytes = root.toString().toByteArray(Charsets.UTF_8)
        try {
            // Backup first: a failed primary write then leaves either the old primary or the new backup recoverable.
            DurableFiles.writeAtomically(rulesBackupFile().path, bytes)
            DurableFiles.writeAtomically(rulesFile().path, bytes)
            writeLegacyPendingMirror(next.map { it.op })
        } catch (_: Throwable) {
            return false
        }
        queue = next
        _changes.value++
        true
    }

    /** Adopts the hook's state only after it is durable; memory and icons stay unchanged on failure. */
    fun adopt(remote: StateData): Boolean = synchronized(lock) {
        // Remote is authoritative, especially after a rejected edit. Never reinsert a rejected local reset here.
        val next = local(remote)
        if (!persist(next, emptyList())) return false
        state = next
        queue = emptyList()
        cleanupIcons(next)
        _changes.value++
        true
    }

    /**
     * Removal: forgets every rule, queued edit and icon. The store ends in the same neutral state the hook was left in,
     * so both sides agree and nothing is pushed back to the hook afterwards.
     */
    fun wipeLocal(): Boolean = synchronized(lock) {
        val next = neutralState()
        if (!persist(next, emptyList())) return false
        state = next
        queue = emptyList()
        iconGeneration++
        iconsDir().listFiles()?.forEach { runCatching { it.delete() } }
        _changes.value++
        true
    }

    fun markSynced() {
        if (everSynced) return
        try { syncedFile().writeText("1") } catch (_: Throwable) {}
        everSynced = true
    }

    fun hash(): String = Canonical.hash(state)

    fun isPristine(): Boolean = queue.isEmpty() && Canonical.hash(state) == Canonical.hash(StateData())

    fun recoverOversizedQueue(): Boolean = synchronized(lock) {
        if (!StateTransfer.rulesWithinLimit(state)) return false
        val hasStaleReplace = queue.any { it.op is Op.Replace && !StateTransfer.rulesWithinLimit(it.op.data) }
        if (!hasStaleReplace) return false
        val next = listOf(Op.Replace(state))
        // The current state already contains every covered edit; committing one file swaps only the queue snapshot.
        if (!persist(state, next)) return false
        queue = next.map(::Entry)
        _changes.value++
        true
    }

    fun fullReplace(): Op.Replace = Op.Replace(state)

    /** A fresh private directory for backup staging; the caller deletes it. */
    fun newStagingDir(): File {
        dir.mkdirs()
        return Files.createTempDirectory(dir.toPath(), STAGING_PREFIX).toFile()
    }

    /**
     * Rules and private copies of the active icon PNGs for backup export; [close] deletes the copies.
     * [oversized] counts active icons that were too big to copy (the export must fail, not drop them).
     */
    class BackupSnapshot(
        val state: StateData,
        val icons: Map<String, File>,
        val oversized: Int,
        val incomplete: Int,
        val tooLarge: Boolean,
        private val staging: File,
    ) : Closeable {
        override fun close() {
            staging.deleteRecursively()
        }
    }

    /**
     * Consistent snapshot of rules and active icon PNGs. The files are copied without the lock and the copy is retried
     * if any icon changed meanwhile; only repeated edits make the last attempt hold the lock.
     */
    fun exportSnapshot(maxTotalBytes: Int = BackupManager.MAX_TOTAL_BYTES): BackupSnapshot {
        repeat(2) {
            val (snap, generation) = synchronized(lock) { state to iconGeneration }
            val copy = copyActiveIcons(snap, maxTotalBytes)
            if (synchronized(lock) { generation == iconGeneration }) return copy
            copy.close()
        }
        return synchronized(lock) { copyActiveIcons(state, maxTotalBytes) }
    }

    private fun copyActiveIcons(snap: StateData, maxTotalBytes: Int): BackupSnapshot {
        val staging = newStagingDir()
        var oversized = 0
        var tooLarge = false
        var totalBytes = 0L
        val out = LinkedHashMap<String, File>()
        iconsDir().listFiles()?.forEach { f ->
            if (!f.isFile || !isReferencedIconFile(f.name, snap)) return@forEach
            val length = f.length()
            if (length > Limits.MAX_ICON_BYTES) { oversized++; return@forEach }
            if (tooLarge) return@forEach
            if (out.size + 2 >= BackupManager.MAX_ENTRIES || totalBytes + length > maxTotalBytes) {
                tooLarge = true
                return@forEach
            }
            val copy = runCatching { f.copyTo(File(staging, f.name)) }.getOrNull() ?: return@forEach
            totalBytes += copy.length()
            out[f.name] = copy
        }
        var incomplete = 0
        for ((pkg, rule) in snap.apps) if (rule.iconRev > 0L && "$pkg.png" !in out) incomplete++
        for ((uid, byPkg) in snap.icons) for ((pkg, rule) in byPkg) {
            if (rule.iconRev > 0L && "${uid}_$pkg.png" !in out) incomplete++
        }
        return BackupSnapshot(snap, out, oversized, incomplete, tooLarge, staging)
    }

    /**
     * Restores a validated backup, moves its staged icon files (already durably written) into place, and queues a full Replace for system_server.
     * Returns how many icon rules had to be dropped because the file held no usable icon for them, or null when nothing could be written.
     */
    fun restoreBackup(imported: StateData, icons: Map<String, File>): Int? = synchronized(lock) {
        val base = local(imported)
        var dropped = 0
        for ((pkg, rule) in base.apps) if (rule.iconRev > 0L && "$pkg.png" !in icons) dropped++
        for ((uid, byPkg) in base.icons) for ((pkg, rule) in byPkg) if (rule.iconRev > 0L && "${uid}_$pkg.png" !in icons) dropped++
        val cleanApps = base.apps.mapValues { (pkg, rule) ->
            if (rule.iconRev > 0L && "$pkg.png" !in icons) rule.copy(iconRev = 0L) else rule
        }.filterValues { it.label != null || it.iconRev > 0L }
        val cleanIcons = base.icons.mapValues { (uid, byPkg) ->
            byPkg.mapNotNull { (pkg, rule) ->
                val key = "${uid}_$pkg.png"
                when {
                    // An active per-profile icon without its PNG is dropped, not converted into a reset.
                    rule.iconRev > 0L && key !in icons -> null
                    rule.iconRev > 0L -> pkg to rule
                    // Keep a durable reset only when the global icon it suppresses is restored too.
                    rule.changedAt > 0L && (cleanApps[pkg]?.iconRev ?: 0L) > 0L -> pkg to rule
                    else -> null
                }
            }.toMap()
        }.filterValues { it.isNotEmpty() }
        val next = base.copy(apps = cleanApps, icons = cleanIcons)
        iconsDir().mkdirs()
        val files = icons.filterKeys { isReferencedIconFile(it, next) }
        // The old files and a journal are on disk before the first icon changes, so a failure or a process death
        // halfway leaves the old icons exactly as they were (see init).
        val id = UUID.randomUUID().toString()
        try {
            undo.begin(id, files.keys)
        } catch (_: Throwable) {
            undo.discard()
            return null
        }
        restoreId = id
        try {
            iconGeneration++
            val q = listOf<Op>(Op.Replace(next))
            val written = runCatching {
                for ((name, source) in files) DurableFiles.moveDurably(source, File(iconsDir(), name).path)
            }.isSuccess && persist(next, q)
            if (!written) {
                undo.rollBack()
                return null
            }
            state = next
            queue = q.map(::Entry)
            cleanupIcons(next)
            _changes.value++
            dropped
        } finally {
            if (undo.discard()) restoreId = null
        }
    }

    private fun isReferencedIconFile(fileName: String, s: StateData): Boolean {
        if (!fileName.endsWith(".png") || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return false
        val base = fileName.removeSuffix(".png")
        val sep = base.indexOf('_')
        val userPrefix = if (sep > 0) base.substring(0, sep).toIntOrNull() else null
        return if (userPrefix != null) {
            (s.icons[userPrefix]?.get(base.substring(sep + 1))?.iconRev ?: 0L) > 0L
        } else {
            (s.apps[base]?.iconRev ?: 0L) > 0L
        }
    }

    private fun cleanupIcons(next: StateData) {
        iconsDir().listFiles()?.forEach { f ->
            val base = f.name.removeSuffix(".png")
            val sep = base.indexOf('_')
            val userPrefix = if (sep > 0) base.substring(0, sep).toIntOrNull() else null
            val keep = if (userPrefix != null) {
                (next.icons[userPrefix]?.get(base.substring(sep + 1))?.iconRev ?: 0L) > 0L
            } else {
                (next.apps[base]?.iconRev ?: 0L) > 0L
            }
            if (!keep) {
                iconGeneration++
                f.delete()
            }
        }
    }

    private fun writeLegacyPendingMirror(q: List<Op>) {
        runCatching {
            val bytes = JSONObject().put("ops", OpCodec.encodeOps(q)).toString().toByteArray(Charsets.UTF_8)
            DurableFiles.writeAtomically(pendingFile().path, bytes)
        }
    }

    private fun persist(data: StateData, q: List<Op>, allowOversizedShrink: Boolean = false): Boolean {
        return try {
            val root = StateCodec.toJson(data, includeRuntime = false)
            val rulesOnly = root.toString().toByteArray(Charsets.UTF_8)
            if (rulesOnly.size > Limits.MAX_RULES_BYTES) {
                val previousSize = StateCodec.encodeText(state, includeRuntime = false).toByteArray(Charsets.UTF_8).size
                // An existing oversized store may shrink back toward the supported limit; other oversized writes are refused.
                if (!allowOversizedShrink || rulesOnly.size >= previousSize) return false
            }
            root.put("pending", OpCodec.encodeOps(q))
            restoreId?.let { root.put(KEY_RESTORE, it) }
            val combined = root.toString().toByteArray(Charsets.UTF_8)
            dir.mkdirs()
            val rf = rulesFile()
            // A recovered corrupt/newer primary must not overwrite the valid backup before the next durable write.
            // Read the file once and reuse the bytes for both validation and backup to halve I/O.
            if (rf.isFile) {
                val existing = runCatching { rf.readBytes() }.getOrNull()
                if (existing != null && StateCodec.decodeText(String(existing, Charsets.UTF_8), strict = false) != null) {
                    DurableFiles.writeAtomically(rulesBackupFile().path, existing)
                }
            }
            // The authoritative state and queue now share one atomic file. pending.json is only a downgrade mirror.
            DurableFiles.writeAtomically(rf.path, combined)
            writeLegacyPendingMirror(q)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private companion object {
        const val STAGING_PREFIX = "staging-"
        const val KEY_RESTORE = "restore"
    }
}
