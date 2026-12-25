package dev.hfw.core

import java.util.Timer
import kotlin.concurrent.timerTask

/** Outcome of one overlay build or removal, for the ledger in [StateStore]. A null [userId] is the global rule. */
internal data class OverlayRecord(val pkg: String, val rev: Long, val status: Int, val userId: Int? = null)

/**
 * Collects the ledger records of one overlay job so a bulk apply does not rewrite the state file once per package.
 * Flushes every [MAX_RECORDS] records or [MAX_AGE_NANOS], which bounds what a crash can lose and keeps the manager's
 * status polling moving. With [autoFlush] a timer enforces the age while one slow overlay call keeps the job's thread
 * busy. The job must call [close] when it ends. Thread safe.
 */
internal class OverlayBatch(
    private val commit: (List<OverlayRecord>) -> Boolean = StateStore::recordOverlays,
    private val clock: () -> Long = System::nanoTime,
    private val autoFlush: Boolean = false,
) : AutoCloseable {
    private val pending = ArrayList<OverlayRecord>()
    private var since = 0L
    private var timer: Timer? = null

    @Synchronized
    fun add(pkg: String, rev: Long, status: Int, userId: Int? = null) {
        if (pending.isEmpty()) since = clock()
        if (autoFlush && timer == null) {
            timer = Timer("hfw-ledger", true).apply {
                schedule(timerTask { runCatching { flushIfDue() } }, TICK_MS, TICK_MS)
            }
        }
        pending.add(OverlayRecord(pkg, rev, status, userId))
        if (pending.size >= MAX_RECORDS) flush() else flushIfDue()
    }

    /** Also called between packages, so a slow or skipped one does not hold finished records back. */
    @Synchronized
    fun flushIfDue() {
        if (pending.isNotEmpty() && clock() - since >= MAX_AGE_NANOS) flush()
    }

    /** Records stay queued for the next flush when they could not be persisted. */
    @Synchronized
    fun flush() {
        if (pending.isNotEmpty() && commit(ArrayList(pending))) pending.clear()
    }

    /** Stops the timer and commits what is left. */
    @Synchronized
    override fun close() {
        timer?.cancel()
        timer = null
        flush()
    }

    companion object {
        const val MAX_RECORDS = 20
        const val MAX_AGE_NANOS = 1_000_000_000L
        private const val TICK_MS = 500L
    }
}
