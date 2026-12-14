package dev.hfw.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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

    @Test fun backgroundOnlyPayloadDoesNotRequireForeground() {
        val payload = ByteArrayOutputStream().apply {
            write(1)
            write(8)
            writeInt(0xFF112233.toInt())
        }
        val layers = LegacyAdaptiveIcon.read(pngSignature + chunk("hfLy", payload.toByteArray()) + chunk("IEND", byteArrayOf()))
        assertNotNull(layers)
        assertNull(layers!!.fg)
        assertNull(layers.bg)
        assertNull(layers.mono)
        assertEquals(0xFF112233.toInt(), layers.bgColor)
    }

    @Test fun monochromeOnlyPayloadDoesNotRequireForegroundOrBackground() {
        val mono = pngSignature + byteArrayOf(6, 7, 8)
        val payload = ByteArrayOutputStream().apply {
            write(1)
            write(4)
            writeInt(mono.size)
            write(mono)
        }
        val layers = LegacyAdaptiveIcon.read(pngSignature + chunk("hfLy", payload.toByteArray()) + chunk("IEND", byteArrayOf()))
        assertNotNull(layers)
        assertNull(layers!!.fg)
        assertNull(layers.bg)
        assertArrayEquals(mono, layers.mono)
        assertNull(layers.bgColor)
    }

    @Test fun backgroundOnlySelectionRetainsOriginalForegroundAndMonochrome() {
        val color = 0xFF112233.toInt()
        val plan = LegacyAdaptiveIcon.select(
            LegacyAdaptiveIcon.Layers(fg = null, bg = null, mono = null, bgColor = color),
            originalIsAdaptive = true,
            monochromeSupported = true,
        )
        assertNotNull(plan)
        assertTrue(plan!!.foreground.useOriginal)
        assertEquals(color, plan.background.color)
        assertTrue(plan.monochrome!!.useOriginal)
    }

    @Test fun monochromeOnlySelectionRetainsOriginalForegroundAndBackground() {
        val mono = pngSignature + byteArrayOf(6, 7, 8)
        val plan = LegacyAdaptiveIcon.select(
            LegacyAdaptiveIcon.Layers(fg = null, bg = null, mono = mono, bgColor = null),
            originalIsAdaptive = true,
            monochromeSupported = true,
        )
        assertNotNull(plan)
        assertTrue(plan!!.foreground.useOriginal)
        assertTrue(plan.background.useOriginal)
        assertSame(mono, plan.monochrome!!.png)
    }

    @Test fun customForegroundSelectsAnIndependentMonochromeDecode() {
        val fg = pngSignature + byteArrayOf(1, 2, 3)
        val plan = LegacyAdaptiveIcon.select(
            LegacyAdaptiveIcon.Layers(fg = fg, bg = null, mono = null, bgColor = null),
            originalIsAdaptive = true,
            monochromeSupported = true,
        )
        assertNotNull(plan)
        assertSame(fg, plan!!.foreground.png)
        assertSame(fg, plan.monochrome!!.png)
        assertNotSame(plan.foreground, plan.monochrome)
    }

    @Test fun explicitMonochromeWinsOverForegroundDerivation() {
        val fg = pngSignature + byteArrayOf(1, 2, 3)
        val mono = pngSignature + byteArrayOf(6, 7, 8)
        val plan = LegacyAdaptiveIcon.select(
            LegacyAdaptiveIcon.Layers(fg = fg, bg = null, mono = mono, bgColor = null),
            originalIsAdaptive = true,
            monochromeSupported = true,
        )
        assertSame(mono, plan!!.monochrome!!.png)
    }

    @Test fun monochromeIsIgnoredWhenThePlatformDoesNotSupportIt() {
        val plan = LegacyAdaptiveIcon.select(
            LegacyAdaptiveIcon.Layers(
                fg = pngSignature + byteArrayOf(1, 2, 3),
                bg = null,
                mono = pngSignature + byteArrayOf(6, 7, 8),
                bgColor = null,
            ),
            originalIsAdaptive = true,
            monochromeSupported = false,
        )
        assertNull(plan!!.monochrome)
    }

    @Test fun monochromeOnlyWithoutPlatformSupportSelectsFlatFallback() {
        val layers = LegacyAdaptiveIcon.Layers(
            fg = null,
            bg = null,
            mono = pngSignature + byteArrayOf(6, 7, 8),
            bgColor = null,
        )
        assertNull(LegacyAdaptiveIcon.select(layers, originalIsAdaptive = true, monochromeSupported = false))
    }

    @Test fun ordinaryPngAndNonAdaptiveOriginalSelectFlatFallback() {
        val layers = LegacyAdaptiveIcon.Layers(fg = null, bg = null, mono = null, bgColor = 0xFF112233.toInt())
        assertNull(LegacyAdaptiveIcon.select(null, originalIsAdaptive = true, monochromeSupported = true))
        assertNull(LegacyAdaptiveIcon.select(layers, originalIsAdaptive = false, monochromeSupported = true))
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
