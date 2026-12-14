package dev.hfw.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TileIconTest {
    private val gray = 0xFFE0E0E0.toInt()
    private val dark = 0xFF202020.toInt()

    /** A 40 px canvas: a 24 px gray tile in the middle, a dark 6 px glyph in it. */
    private fun tile(): IntArray {
        val px = IntArray(40 * 40)
        for (y in 8 until 32) for (x in 8 until 32) px[y * 40 + x] = gray
        for (y in 17 until 23) for (x in 17 until 23) px[y * 40 + x] = dark
        return px
    }

    @Test
    fun findsTheTileAndItsColour() {
        val i = TileIcon.analyze(tile(), 40)!!
        assertEquals(8, i.left); assertEquals(8, i.top); assertEquals(24, i.side)
        assertEquals(gray, i.color)
    }

    @Test
    fun aGlyphOnTransparentRoomIsNotATile() {
        // a glyph with holes: well under 60 percent of its own box is filled
        val px = IntArray(40 * 40)
        for (y in 10 until 30) for (x in 10 until 30) if ((x + y) % 3 == 0) px[y * 40 + x] = dark
        assertNull(TileIcon.analyze(px, 40))
        assertNull(TileIcon.analyze(IntArray(40 * 40), 40))
    }

    @Test
    fun glyphMaskKeepsOnlyWhatDiffersFromTheTile() {
        val a = TileIcon.glyphAlpha(tile(), gray)
        assertEquals(0, a[10 * 40 + 10])
        assertEquals(255, a[20 * 40 + 20])
        assertEquals(0, a[0])
    }
}
