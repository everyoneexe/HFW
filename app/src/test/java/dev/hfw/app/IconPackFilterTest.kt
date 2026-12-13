package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconPackFilterTest {
    private fun tag(n: String, vararg a: Pair<String, String>) = PackTag(n, mapOf(*a))

    @Test
    fun itemsMapComponentsAndPackages() {
        val idx = IconPackFilter.parse(listOf(
            tag("item", "component" to "ComponentInfo{com.a/com.a.Main}", "drawable" to "a_icon"),
            tag("item", "component" to "ComponentInfo{com.a/.Other}", "drawable" to "a_other"),
        ))!!
        assertEquals("a_icon", idx.byComponent["com.a/com.a.Main"])
        assertEquals("a_other", idx.byComponent["com.a/com.a.Other"]) // a leading dot is the package
        assertEquals("a_icon", idx.byPackage["com.a"]) // the first one wins
        assertEquals(listOf("a_icon", "a_other"), idx.drawables)
    }

    @Test
    fun drawablePrefixesAreStripped() {
        val idx = IconPackFilter.parse(listOf(tag("item", "component" to "ComponentInfo{x/x.M}", "drawable" to "@drawable/x_ic")))!!
        assertEquals("x_ic", idx.byPackage["x"])
    }

    @Test
    fun calendarPicksTodaysDrawable() {
        val idx = IconPackFilter.parse(listOf(tag("calendar", "component" to "ComponentInfo{c/c.Cal}", "prefix" to "cal_")))!!
        assertEquals("cal_9", IconPackFilter.calendarDrawable(idx, "c/c.Cal", 9))
        assertNull(IconPackFilter.calendarDrawable(idx, "c/c.Other", 9))
    }

    @Test
    fun clockKeepsItsRestingTime() {
        val idx = IconPackFilter.parse(listOf(tag("dynamic-clock", "drawable" to "clk", "defaultHour" to "9", "defaultMinute" to "41")))!!
        assertEquals(9, idx.clocks["clk"]!!.defaultHour)
        assertEquals(41, idx.clocks["clk"]!!.defaultMinute)
    }

    @Test
    fun wrapTagsAreRead() {
        val idx = IconPackFilter.parse(listOf(
            tag("item", "component" to "ComponentInfo{a/a.M}", "drawable" to "ic"),
            tag("iconback", "img2" to "back2", "img1" to "back1"),
            tag("iconmask", "img1" to "mask"),
            tag("iconupon", "img1" to "upon"),
            tag("scale", "factor" to "0.8"),
        ))!!
        assertEquals(listOf("back1", "back2"), idx.back)
        assertEquals("mask", idx.mask)
        assertEquals("upon", idx.upon)
        assertEquals(0.8f, idx.scale, 0.001f)
        assertTrue(idx.hasWrap)
    }

    @Test
    fun badScaleAndEmptyFilter() {
        assertEquals(1f, IconPackFilter.parse(listOf(tag("item", "component" to "ComponentInfo{a/a.M}", "drawable" to "i"), tag("scale", "factor" to "9")))!!.scale, 0f)
        assertNull(IconPackFilter.parse(emptyList()))
    }
}
