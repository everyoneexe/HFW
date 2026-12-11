package dev.hfw.app

/** An app to match: [key] is "userId:pkg" (one entry per profile), [pkg] the package asked about in the packs. */
class PackApp(val key: String, val pkg: String)

class PackMatch(val key: String, val pkg: String, val pack: String, val drawable: String)

/**
 * What applying the packs would do. [skipped] are apps with an icon the person chose by hand: a pack never writes over that.
 * [perPack] counts the matches by the pack that supplied them (the default first, then the fallbacks in order).
 */
class PackPlan(
    val matches: List<PackMatch>,
    val unmatched: List<String>,
    val skipped: List<String>,
    val perPack: Map<String, Int>,
    /** Apps a pack would cover but the person switched off: shown in the list, never applied. */
    val excluded: List<PackMatch> = emptyList(),
)

/** Picks, for every app, the first pack in the order [default pack, fallback 1, fallback 2, ...] that has an icon for it. */
object PackMatcher {
    fun plan(
        apps: List<PackApp>,
        packs: List<String>,
        iconFor: (pack: String, pkg: String) -> String?,
        isManual: (key: String) -> Boolean,
        isExcluded: (key: String) -> Boolean = { false },
    ): PackPlan {
        val matches = ArrayList<PackMatch>()
        val unmatched = ArrayList<String>()
        val skipped = ArrayList<String>()
        val excluded = ArrayList<PackMatch>()
        val perPack = LinkedHashMap<String, Int>().also { m -> packs.forEach { m[it] = 0 } }
        val byPkg = HashMap<String, Pair<String, String>?>()
        for (a in apps) {
            if (isManual(a.key)) { skipped.add(a.key); continue }
            // the same package in several profiles gets one lookup
            val hit = byPkg.getOrPut(a.pkg) {
                var found: Pair<String, String>? = null
                for (p in packs) {
                    val d = iconFor(p, a.pkg)
                    if (d != null) { found = p to d; break }
                }
                found
            }
            if (hit == null) unmatched.add(a.key)
            else if (isExcluded(a.key)) excluded.add(PackMatch(a.key, a.pkg, hit.first, hit.second))
            else {
                matches.add(PackMatch(a.key, a.pkg, hit.first, hit.second))
                perPack[hit.first] = (perPack[hit.first] ?: 0) + 1
            }
        }
        return PackPlan(matches, unmatched, skipped, perPack, excluded)
    }

    /** Fallback packs: no duplicates, never the default itself, at most [MAX_FALLBACKS]. */
    fun cleanFallbacks(default: String?, list: List<String>): List<String> =
        list.filter { it.isNotBlank() && it != default }.distinct().take(MAX_FALLBACKS)

    const val MAX_FALLBACKS = 5
}
