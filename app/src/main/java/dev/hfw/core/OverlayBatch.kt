package dev.hfw.core

/** Outcome of one overlay build or removal, for the ledger in [StateStore]. A null [userId] is the global rule. */
internal data class OverlayRecord(val pkg: String, val rev: Long, val status: Int, val userId: Int? = null)

/**
 * Collects the ledger records of one overlay job so a bulk apply does not rewrite the state file once per package.
 * Flushes every [MAX_RECORDS] records or [MAX_AGE_NANOS], which bounds what a crash can lose and keeps the manager's
 * status polling moving; the job must call [flush] when it ends. Not thread safe: owned by the job's thread.
 */
internal class OverlayBatch(
    private val commit: (List<OverlayRecord>) -> Boolean = StateStore::recordOverlays,
    private val clock: () -> Long = System::nanoTime,
) {
    private val pending = ArrayList<OverlayRecord>()
    private var since = 0L

    fun add(pkg: String, rev: Long, status: Int, userId: Int? = null) {
        if (pending.isEmpty()) since = clock()
        pending.add(OverlayRecord(pkg, rev, status, userId))
        if (pending.size >= MAX_RECORDS) flush() else flushIfDue()
    }

    /** Also called between packages, so a slow or skipped one does not hold finished records back. */
    fun flushIfDue() {
        if (pending.isNotEmpty() && clock() - since >= MAX_AGE_NANOS) flush()
    }

    /** Records stay queued for the next flush when they could not be persisted. */
    fun flush() {
        if (pending.isNotEmpty() && commit(ArrayList(pending))) pending.clear()
    }

    companion object {
        const val MAX_RECORDS = 20
        const val MAX_AGE_NANOS = 1_000_000_000L
    }
}
