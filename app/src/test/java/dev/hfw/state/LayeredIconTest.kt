package dev.hfw.state

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

class LayeredIconTest {
    private fun chunk(o: ByteArrayOutputStream, type: String, data: ByteArray) {
        fun int(v: Int) { o.write(v ushr 24); o.write(v ushr 16); o.write(v ushr 8); o.write(v) }
        int(data.size)
        val t = type.toByteArray(Charsets.US_ASCII)
        o.write(t)
        o.write(data)
        val crc = CRC32()
        crc.update(t)
        crc.update(data)
        int(crc.value.toInt())
    }

    /** A real, decodable 1x1 PNG whose pixel is [argb]. */
    private fun png(argb: Int): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk(o, "IHDR", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0))
        val raw = byteArrayOf(0, (argb shr 16).toByte(), (argb shr 8).toByte(), argb.toByte(), (argb ushr 24).toByte())
        val d = Deflater()
        d.setInput(raw)
        d.finish()
        val buf = ByteArray(64)
        val z = ByteArrayOutputStream()
        while (!d.finished()) z.write(buf, 0, d.deflate(buf))
        chunk(o, "IDAT", z.toByteArray())
        chunk(o, "IEND", ByteArray(0))
        return o.toByteArray()
    }

    @Test
    fun roundTripKeepsEveryLayer() {
        val flat = png(0xFF112233.toInt())
        val fg = png(0xFFFF0000.toInt())
        val bg = png(0xFF00FF00.toInt())
        val mono = png(0xFFFFFFFF.toInt())
        val out = LayeredIcon.attach(flat, LayeredIcon.Layers(fg, bg, mono, 0xFF00FF00.toInt()))
        assertNotNull(out)
        val back = LayeredIcon.read(out!!)
        assertNotNull(back)
        assertArrayEquals(fg, back!!.fg)
        assertArrayEquals(bg, back.bg)
        assertArrayEquals(mono, back.mono)
        assertEquals(0xFF00FF00.toInt(), back.bgColor)
    }

    @Test
    fun missingLayersStayMissing() {
        val out = LayeredIcon.attach(png(1), LayeredIcon.Layers(png(2), png(3), null))!!
        val back = LayeredIcon.read(out)!!
        assertNotNull(back.fg)
        assertNotNull(back.bg)
        assertNull(back.mono)
        assertNull(back.bgColor)
    }

    @Test
    fun ordinaryIconHasNoLayers() {
        assertNull(LayeredIcon.read(png(0xFF000000.toInt())))
    }

    @Test
    fun layeredFileStillStartsWithTheFlatPictureAndEndsWithIend() {
        val flat = png(0xFF445566.toInt())
        val out = LayeredIcon.attach(flat, LayeredIcon.Layers(png(1), png(2), null))!!
        // everything before IEND is the original picture, so a normal decoder sees the same image
        val iend = flat.size - 12
        assertArrayEquals(flat.copyOfRange(0, iend), out.copyOfRange(0, iend))
        assertArrayEquals(flat.copyOfRange(iend, flat.size), out.copyOfRange(out.size - 12, out.size))
    }

    @Test
    fun refusesNonPngInputAndOversize() {
        assertNull(LayeredIcon.attach(byteArrayOf(1, 2, 3), LayeredIcon.Layers(png(1), png(2), null)))
        assertNull(LayeredIcon.attach(png(1), LayeredIcon.Layers(byteArrayOf(1, 2, 3), png(2), null)))
        assertNull(LayeredIcon.attach(png(1), LayeredIcon.Layers(null, null, null)))
        assertNull(LayeredIcon.attach(png(1), LayeredIcon.Layers(png(2), png(3), null), maxBytes = 100))
    }

    @Test
    fun malformedChunkIsIgnored() {
        val out = LayeredIcon.attach(png(1), LayeredIcon.Layers(png(2), png(3), null))!!
        val cut = out.copyOfRange(0, out.size - 30)
        assertNull(LayeredIcon.read(cut))
        val lying = out.copyOf()
        val tag = "hfLy".toByteArray(Charsets.US_ASCII)
        val at = (0 until lying.size - 3).first { i -> tag.indices.all { lying[i + it] == tag[it] } }
        lying[at - 4] = 0x7F // chunk length no longer fits the file
        assertNull(LayeredIcon.read(lying))
        assertTrue(LayeredIcon.isPng(out))
    }
}
