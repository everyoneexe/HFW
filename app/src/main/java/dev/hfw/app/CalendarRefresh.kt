package dev.hfw.app

import android.content.Context
import dev.hfw.state.Op
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Calendar icons of an icon pack show the day of the month, so an icon applied yesterday is wrong today. This puts today's
 * drawable on every calendar app that wears a pack icon. Clock icons stay still (the pack's resting picture). Runs when the
 * date or time zone changes, after boot, and when the app opens; once per day unless [force]d.
 */
object CalendarRefresh {
    private val running = AtomicBoolean(false)

    fun runAsync(ctx: Context, force: Boolean = false) {
        if (!running.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        try {
            Thread({
                try { run(app, force) } catch (_: Throwable) { } finally { running.set(false) }
            }, "hfw-calendar").apply { isDaemon = true }.start()
        } catch (_: Throwable) {
            running.set(false)
        }
    }

    private fun run(ctx: Context, force: Boolean) {
        val sv = Services.get(ctx)
        val prefs = sv.prefs
        if (!prefs.keepCalendarIcons) return
        val tags = prefs.packIcons
        val series = prefs.calendarIcons
        if (tags.isEmpty() && series.isEmpty()) return
        val now = Calendar.getInstance()
        val stamp = now.get(Calendar.YEAR) * 1000 + now.get(Calendar.DAY_OF_YEAR)
        if (!force && prefs.calendarStamp == stamp) return
        val day = now.get(Calendar.DAY_OF_MONTH)
        val repo = IconPackRepo(ctx)
        val encoder = PackIconEncoder(ctx, repo)
        val px = prefs.iconSize.px
        val style = prefs.packStyle
        val fixed = prefs.packStyleColor
        val tiles = prefs.packTilePolicy
        val square = prefs.packSquare
        val ops = ArrayList<Op>()
        val icons = ArrayList<Pair<String, ByteArray>>()
        for ((key, pack) in tags) {
            val user = key.substringBefore(':').toIntOrNull() ?: continue
            val pkg = key.substringAfter(':')
            val drawable = repo.calendarDrawable(pack, pkg, day) ?: continue
            val png = encoder.encode(pack, drawable, px, style, fixed, tiles, pack in square) ?: continue
            ops.add(Op.Icon(pkg, sv.store.nextIconRev(pkg, user), user))
            icons.add(key to png)
        }
        // apps the person gave a calendar series by hand; skipped once the app lost its icon (reset)
        for ((key, spec) in series) {
            val user = key.substringBefore(':').toIntOrNull() ?: continue
            val pkg = key.substringAfter(':')
            if ((sv.store.state.iconRuleOf(pkg, user)?.iconRev ?: 0L) <= 0L) continue
            val pack = spec.substringBefore('|')
            val drawable = CalendarFamilies.nameFor(spec.substringAfter('|'), day)
            if (repo.drawable(pack, drawable) == null) continue
            val png = encoder.encode(pack, drawable, px, style, fixed, tiles, pack in square) ?: continue
            ops.add(Op.Icon(pkg, sv.store.nextIconRev(pkg, user), user))
            icons.add(key to png)
        }
        var ok = true
        for (i in ops.indices step BATCH) {
            val to = minOf(i + BATCH, ops.size)
            if (!sv.store.apply(ops.subList(i, to), null, icons.subList(i, to))) ok = false
        }
        if (ops.isNotEmpty()) sv.syncer.syncAsync()
        if (ok) prefs.calendarStamp = stamp
    }

    private const val BATCH = 20
}
