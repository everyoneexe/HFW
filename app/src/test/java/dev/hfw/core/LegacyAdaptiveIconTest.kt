package dev.hfw.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class LegacyAdaptiveIconTest {
    private val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    @Test fun readsAdaptiveLayersAndBackgroundColor() {
        val fg = pngSignature + byteArrayOf(1, 2, 3)
        val bg = pngSignature + byteArrayOf(4, 5)
        val mono = pngSignature + byteArrayOf(6, 7, 8)
        val payload = ByteArrayOutputStream().apply {
            write(1)
            write(1 or 2 or 4 or 8)
            writeInt(0xFF112233.toInt())
            writeInt(fg.size); write(fg)
            writeInt(bg.size); write(bg)
            writeInt(mono.size); write(mono)
        }
        val png = pngSignature + chunk("hfLy", payload.toByteArray()) + chunk("IEND", byteArrayOf())
        val layers = LegacyAdaptiveIcon.read(png)!!
        assertArrayEquals(fg, layers.fg)
        assertArrayEquals(bg, layers.bg)
        assertArrayEquals(mono, layers.mono)
        assertEquals(0xFF112233.toInt(), layers.bgColor)
    }

    @Test fun ordinaryPngHasNoAdaptiveLayers() {
        assertNull(LegacyAdaptiveIcon.read(pngSignature + chunk("IEND", byteArrayOf())))
    }

    @Test fun malformedLayerLengthIsRejected() {
        val payload = ByteArrayOutputStream().apply {
            write(1); write(1); writeInt(99)
        }
        assertNull(LegacyAdaptiveIcon.read(pngSignature + chunk("hfLy", payload.toByteArray()) + chunk("IEND", byteArrayOf())))
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.writeInt(data.size)
        out.write(type.toByteArray())
        out.write(data)
        out.writeInt(0)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.writeInt(value: Int) {
        write(value ushr 24); write(value ushr 16); write(value ushr 8); write(value)
    }
}
