package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphColorTest {
    private fun px(vararg c: Int) = c

    @Test fun whiteGlyphIsLightAndGetsDarkBackground() {
        val s = GlyphColor.analyze(IntArray(100) { 0xFFFFFFFF.toInt() })
        assertTrue(s.light)
        assertEquals(GlyphColor.DARK_NEUTRAL, GlyphColor.autoBackground(s))
    }

    @Test fun blackGlyphGetsLightBackground() {
        val s = GlyphColor.analyze(IntArray(100) { 0xFF101010.toInt() })
        assertFalse(s.light)
        assertEquals(GlyphColor.LIGHT_NEUTRAL, GlyphColor.autoBackground(s))
    }

    @Test fun transparentPixelsAreIgnored() {
        // one white pixel among a lot of nothing still reads as a white glyph
        val a = IntArray(1000)
        a[500] = 0xFFFFFFFF.toInt()
        val s = GlyphColor.analyze(a)
        assertTrue(s.light)
        assertEquals(1, s.visible)
    }

    @Test fun emptyPictureFallsBack() {
        assertEquals(GlyphColor.FALLBACK, GlyphColor.autoBackground(GlyphColor.analyze(IntArray(50))))
    }

    @Test fun colourfulLightGlyphGetsDarkTintOfItsHue() {
        val s = GlyphColor.analyze(IntArray(100) { 0xFFFFE680.toInt() }) // light yellow
        val bg = GlyphColor.autoBackground(s)
        assertTrue(GlyphColor.contrast(bg, 0xFFFFE680.toInt()) >= 3f)
    }

    @Test fun colourfulDarkGlyphGetsLightTint() {
        val s = GlyphColor.analyze(IntArray(100) { 0xFF1A2A80.toInt() }) // navy
        val bg = GlyphColor.autoBackground(s)
        assertTrue(GlyphColor.contrast(bg, 0xFF1A2A80.toInt()) >= 3f)
    }

    @Test fun contrastOfBlackOnWhiteIs21() {
        assertEquals(21f, GlyphColor.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.1f)
    }

    @Test fun hsvRoundTrip() {
        val c = 0xFF3A7BD5.toInt()
        val hsv = GlyphColor.rgbToHsv(0x3A / 255f, 0x7B / 255f, 0xD5 / 255f)
        assertEquals(c, GlyphColor.hsvToArgb(hsv[0], hsv[1], hsv[2]))
    }

    @Test fun neutralMeansNoHue() {
        assertTrue(GlyphColor.isNeutral(0xFFE0E0E0.toInt()))
        assertTrue(GlyphColor.isNeutral(0xFF202020.toInt()))
        assertFalse(GlyphColor.isNeutral(0xFFFF8800.toInt()))
    }
}
