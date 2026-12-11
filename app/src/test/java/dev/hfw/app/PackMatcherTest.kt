package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PackMatcherTest {
    private val icons = mapOf(("A" to "com.x") to "x_a", ("B" to "com.x") to "x_b", ("B" to "com.y") to "y_b")
    private fun plan(apps: List<PackApp>, packs: List<String>, manual: Set<String> = emptySet()) =
        PackMatcher.plan(apps, packs, { p, k -> icons[p to k] }, { it in manual })

    @Test
    fun defaultPackWinsThenFallbacksInOrder() {
        val r = plan(listOf(PackApp("0:com.x", "com.x"), PackApp("0:com.y", "com.y"), PackApp("0:com.z", "com.z")), listOf("A", "B"))
        assertEquals(listOf("A", "B"), r.matches.map { it.pack })
        assertEquals(listOf("x_a", "y_b"), r.matches.map { it.drawable })
        assertEquals(listOf("0:com.z"), r.unmatched)
        assertEquals(mapOf("A" to 1, "B" to 1), r.perPack)
    }

    @Test
    fun iconChosenByHandIsNeverTouched() {
        val r = plan(listOf(PackApp("0:com.x", "com.x")), listOf("A"), manual = setOf("0:com.x"))
        assertEquals(emptyList<PackMatch>(), r.matches)
        assertEquals(listOf("0:com.x"), r.skipped)
    }

    @Test
    fun switchedOffAppsAreListedButNotApplied() {
        val r = PackMatcher.plan(listOf(PackApp("0:com.x", "com.x"), PackApp("0:com.y", "com.y")), listOf("B"), { p, k -> icons[p to k] }, { false }, { it == "0:com.x" })
        assertEquals(listOf("0:com.y"), r.matches.map { it.key })
        assertEquals(listOf("0:com.x"), r.excluded.map { it.key })
        assertEquals(mapOf("B" to 1), r.perPack)
    }

    @Test
    fun sameAppInTwoProfilesMatchesBoth() {
        val r = plan(listOf(PackApp("0:com.x", "com.x"), PackApp("10:com.x", "com.x")), listOf("A"))
        assertEquals(2, r.matches.size)
    }

    @Test
    fun fallbacksAreCleaned() {
        assertEquals(listOf("B", "C"), PackMatcher.cleanFallbacks("A", listOf("A", "B", "B", "", "C")))
        assertEquals(5, PackMatcher.cleanFallbacks(null, (1..9).map { "p$it" }).size)
    }
}
