package dev.hfw.core

/** Minimal reader for the private `hfLy` PNG chunk used by the adaptive-icon branch. */
internal object LegacyAdaptiveIcon {
    data class Layers(val fg: ByteArray?, val bg: ByteArray?, val mono: ByteArray?, val bgColor: Int?)

    internal data class LayerSource(
        val png: ByteArray? = null,
        val color: Int? = null,
        val useOriginal: Boolean = false,
    )

    internal data class LayerPlan(
        val foreground: LayerSource,
        val background: LayerSource,
        val monochrome: LayerSource?,
    )

    private const val F_FG = 1
    private const val F_BG = 2
    private const val F_MONO = 4
    private const val F_COLOR = 8
    private val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val type = byteArrayOf('h'.code.toByte(), 'f'.code.toByte(), 'L'.code.toByte(), 'y'.code.toByte())
    private val iend = byteArrayOf('I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte())

    fun read(png: ByteArray): Layers? {
        if (!isPng(png)) return null
        var pos = signature.size
        while (pos + 12 <= png.size) {
            val len = readInt(png, pos)
            if (len < 0 || len > png.size - pos - 12) return null
            val typeAt = pos + 4
            if (matches(png, typeAt, iend)) return null
            if (matches(png, typeAt, type)) return parse(png, pos + 8, len)
            pos += 12 + len
        }
        return null
    }

    /** Selects layer inputs without Android drawables; null selects the flat fallback. */
    fun select(layers: Layers?, originalIsAdaptive: Boolean, monochromeSupported: Boolean): LayerPlan? {
        if (layers == null || !originalIsAdaptive) return null
        // Before API 33 a mono-only payload has no custom layer that can be rendered: keep the flat PNG fallback.
        if (!monochromeSupported && layers.fg == null && layers.bg == null && layers.bgColor == null) return null
        return LayerPlan(
            foreground = layers.fg?.let { LayerSource(png = it) } ?: LayerSource(useOriginal = true),
            background = when {
                layers.bg != null -> LayerSource(png = layers.bg)
                layers.bgColor != null -> LayerSource(color = layers.bgColor)
                else -> LayerSource(useOriginal = true)
            },
            monochrome = if (!monochromeSupported) {
                null
            } else when {
                layers.mono != null -> LayerSource(png = layers.mono)
                layers.fg != null -> LayerSource(png = layers.fg)
                else -> LayerSource(useOriginal = true)
            },
        )
    }

    private fun parse(png: ByteArray, start: Int, len: Int): Layers? {
        val end = start + len
        if (len < 2 || end > png.size || png[start].toInt() != 1) return null
        val flags = png[start + 1].toInt()
        var p = start + 2
        var color: Int? = null
        if (flags and F_COLOR != 0) {
            if (p + 4 > end) return null
            color = readInt(png, p)
            p += 4
        }
        fun layer(flag: Int): ByteArray? {
            if (flags and flag == 0) return null
            if (p + 4 > end) return null
            val n = readInt(png, p)
            p += 4
            if (n <= 0 || n > end - p) return null
            val out = png.copyOfRange(p, p + n)
            p += n
            return if (isPng(out)) out else null
        }
        val fg = layer(F_FG)
        val bg = layer(F_BG)
        val mono = layer(F_MONO)
        if ((flags and F_FG != 0 && fg == null) || (flags and F_BG != 0 && bg == null) ||
            (flags and F_MONO != 0 && mono == null) || (fg == null && bg == null && mono == null && color == null)
        ) {
            return null
        }
        return Layers(fg, bg, mono, color)
    }

    private fun isPng(bytes: ByteArray): Boolean =
        bytes.size > signature.size && signature.indices.all { bytes[it] == signature[it] }

    private fun matches(bytes: ByteArray, at: Int, expected: ByteArray): Boolean =
        at >= 0 && at + expected.size <= bytes.size && expected.indices.all { bytes[at + it] == expected[it] }

    private fun readInt(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)
}
