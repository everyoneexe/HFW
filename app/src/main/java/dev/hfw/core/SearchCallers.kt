package dev.hfw.core

import android.content.pm.ApplicationInfo
import android.os.Binder
import android.os.Process
import android.os.SystemClock
import dev.hfw.Identity
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Recognises the system's settings search as a caller, so that the "App info" rows it builds from the installed-app
 * list can follow the Search scope.
 *
 * Recognition is by package of the calling uid, never by class names inside the caller (no hook in that process).
 * Built-in: Settings Intelligence (AOSP, Google) and the launcher search apps of Nothing, Samsung, Xiaomi, OPPO /
 * realme / OnePlus and Google (see [BUILTIN]). The Settings app
 * itself is not listed: it runs as the system uid, which is never filtered, so its own app lists stay complete.
 * Other ROMs: one package name per line in [EXTRA_FILE] (`#` starts a comment); it is re-read at most every 10 s,
 * so no reboot is needed. System apps that ask for an app list but are not matched show up once in the HFW log
 * (see [note]).
 *
 * Nothing here changes a list unless a package is hidden from Search: with the scope off (or nothing hidden)
 * every list is returned untouched.
 */
internal object SearchCallers {
    private const val PER_USER_RANGE = 100000
    private const val TTL_MS = 30_000L
    private const val FILE_CHECK_MS = 10_000L
    private const val MAX_NOTED = 64
    const val EXTRA_FILE = Identity.STATE_DIR + "/search_callers.txt"

    private val BUILTIN = setOf(
        // Settings search (AOSP / Google)
        "com.android.settings.intelligence",
        "com.google.android.settings.intelligence",
        // Nothing
        "com.nothing.universal.search",
        // Samsung: Finder
        "com.samsung.android.app.galaxyfinder",
        // AOSP Quick Search Box; also Xiaomi / POCO / Redmi "Xiaomi Search"
        "com.android.quicksearchbox",
        // OPPO / realme / OnePlus (ColorOS, OxygenOS): Global Search
        "com.oppo.quicksearchbox",
        // Google app and Device Personalization Services (Pixel launcher search and app suggestions)
        "com.google.android.googlequicksearchbox",
        "com.google.android.as"
    )

    private class Verdict(val yes: Boolean, val until: Long)

    private val verdicts = ConcurrentHashMap<Int, Verdict>()
    private val noted = ConcurrentHashMap<Int, Boolean>()
    private val lookup = ThreadLocal<Boolean>()

    @Volatile
    private var extra: Set<String> = emptySet()

    @Volatile
    private var extraStamp = -1L

    @Volatile
    private var extraCheckedAt = 0L

    fun isSearchCaller(uid: Int): Boolean {
        if (uid % PER_USER_RANGE < Process.FIRST_APPLICATION_UID) return false
        if (Runtime.isReloadPending()) return false
        val now = SystemClock.uptimeMillis()
        val cached = verdicts[uid]
        if (cached != null && cached.until > now) return cached.yes
        if (lookup.get() == true) return false
        lookup.set(true)
        val token = Binder.clearCallingIdentity() // ask as system_server, not as the (visibility-limited) caller
        try {
            val ctx = Runtime.contextOf(null) ?: return false
            val names = ctx.packageManager.getPackagesForUid(uid) ?: return false
            val extraWasFresh = now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L
            val wanted = BUILTIN + extraPackages(now)
            val extraIsFresh = now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L
            val yes = names.any { it in wanted }
            // If the extra file needed a refresh but tryLock lost (contended), the verdict uses
            // a potentially stale snapshot. Cache it with a short TTL so it is rechecked promptly.
            val ttl = if (extraWasFresh || extraIsFresh) TTL_MS else 1_000L
            verdicts[uid] = Verdict(yes, now + ttl)
            return yes
        } catch (t: Throwable) {
            return false
        } finally {
            Binder.restoreCallingIdentity(token)
            lookup.remove()
        }
    }

    /**
     * Diagnostics: the first time a system app that is not a known search caller asks for an app list, say so in the
     * HFW log. This is how an OEM's search package is found and then added to [EXTRA_FILE].
     */
    fun note(uid: Int, method: String) {
        if (uid % PER_USER_RANGE < Process.FIRST_APPLICATION_UID) return
        if (noted.size >= MAX_NOTED || noted.putIfAbsent(uid, true) != null) return
        if (lookup.get() == true) return
        lookup.set(true)
        val token = Binder.clearCallingIdentity()
        try {
            val pm = Runtime.contextOf(null)?.packageManager ?: return
            val pkgs = pm.getPackagesForUid(uid) ?: return
            val system = pkgs.filter { p ->
                runCatching { (pm.getApplicationInfo(p, 0).flags and ApplicationInfo.FLAG_SYSTEM) != 0 }.getOrDefault(false)
            }
            if (system.isNotEmpty()) {
                HealthLog.event("app list caller (system app, not a search caller): ${system.joinToString()} uid=$uid via $method; add the package to $EXTRA_FILE if it is a settings search")
            }
        } catch (_: Throwable) {
        } finally {
            Binder.restoreCallingIdentity(token)
            lookup.remove()
        }
    }

    private val extraLock = java.util.concurrent.locks.ReentrantLock()

    private fun extraPackages(now: Long): Set<String> {
        if (now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L) return extra
        // Try-lock: if another thread is already reading the file, return the last known set
        // instead of blocking this Binder thread.
        if (!extraLock.tryLock()) return extra
        try {
            // Re-check under lock: another thread may have refreshed while we waited.
            if (now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L) return extra
            extraCheckedAt = now
            try {
                val f = File(EXTRA_FILE)
                val stamp = if (f.exists()) f.lastModified() else 0L
                if (stamp != extraStamp) {
                    extra = if (stamp == 0L) emptySet() else parse(f.readLines())
                    extraStamp = stamp
                    verdicts.clear()
                }
            } catch (_: Throwable) {
                if (extraStamp == -1L) extraStamp = 0L
            }
            return extra
        } finally {
            extraLock.unlock()
        }
    }

    /** One package name per line; `#` starts a comment; blank lines are ignored. */
    internal fun parse(lines: List<String>): Set<String> =
        lines.map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSet()
}
