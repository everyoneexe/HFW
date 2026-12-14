package dev.hfw.app

/** What the background of a pack icon that comes as one flat picture looks like. */
enum class PackStyle {
    /** The picture goes to the launcher as it is; the launcher decides plate and shape. */
    LAUNCHER,
    /** An adaptive icon on a tone of the system (Material You) colour, light or dark to suit the glyph. */
    SYSTEM,
    /** An adaptive icon on one colour the person picked, the same for every icon. */
    FIXED,
    /** An adaptive icon on a colour worked out from each glyph's own colour. */
    AUTO,
}

/** What a pack icon that is a filled tile (a rounded square or circle with a glyph on it) does in a style other than the launcher's. */
enum class TilePolicy {
    /** The tile keeps its own colour. */
    KEEP,
    /** A gray, white or black tile takes the style's background; a coloured tile keeps its own. */
    NEUTRAL,
    /** Every tile takes the style's background. */
    ALL,
}

/** Looks at the colour of a glyph (the visible pixels of a flat icon) and picks a background that it stands out on. */
object GlyphColor {
    class Stats(val light: Boolean, val luminance: Float, val hue: Float, val saturation: Float, val visible: Int)

    const val FALLBACK = 0xFFE3E3E3.toInt()
    const val DARK_NEUTRAL = 0xFF2B2B2B.toInt()
    const val LIGHT_NEUTRAL = 0xFFE8E8E8.toInt()

    private const val VISIBLE = 96

    /** [argb] is any size; every [step]-th pixel is looked at. Pixels count by how opaque they are. */
    fun analyze(argb: IntArray, step: Int = 1): Stats {
        var wr = 0.0; var wg = 0.0; var wb = 0.0; var w = 0.0; var n = 0
        var i = 0
        val s = maxOf(1, step)
        while (i < argb.size) {
            val p = argb[i]
            val a = p ushr 24
            if (a >= VISIBLE) {
                wr += ((p shr 16) and 0xFF) * a.toDouble(); wg += ((p shr 8) and 0xFF) * a.toDouble(); wb += (p and 0xFF) * a.toDouble()
                w += a; n++
            }
            i += s
        }
        if (w == 0.0) return Stats(false, 0.5f, 0f, 0f, 0)
        val r = (wr / w).toFloat() / 255f; val g = (wg / w).toFloat() / 255f; val b = (wb / w).toFloat() / 255f
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val hsv = rgbToHsv(r, g, b)
        return Stats(lum >= 0.5f, lum, hsv[0], hsv[1], n)
    }

    /** A background for the glyph in [s]: opposite in lightness, in the glyph's hue when it has one. Opaque ARGB. */
    fun autoBackground(s: Stats): Int {
        if (s.visible == 0) return FALLBACK
        if (s.saturation < 0.15f) return if (s.light) DARK_NEUTRAL else LIGHT_NEUTRAL
        return if (s.luminance >= 0.7f) hsvToArgb(s.hue, 0.45f, 0.22f) else hsvToArgb(s.hue, 0.14f, 0.96f)
    }

    /** True for gray, white and black: a colour with next to no hue. */
    fun isNeutral(argb: Int): Boolean =
        rgbToHsv(((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f)[1] < 0.15f

    /** Contrast ratio of two opaque colours (1..21), WCAG style. */
    fun contrast(a: Int, b: Int): Float {
        val la = relative(a); val lb = relative(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    private fun relative(c: Int): Float {
        fun ch(v: Int): Float { val x = v / 255f; return if (x <= 0.03928f) x / 12.92f else Math.pow(((x + 0.055f) / 1.055f).toDouble(), 2.4).toFloat() }
        return 0.2126f * ch((c shr 16) and 0xFF) + 0.7152f * ch((c shr 8) and 0xFF) + 0.0722f * ch(c and 0xFF)
    }

    fun rgbToHsv(r: Float, g: Float, b: Float): FloatArray {
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, if (max == 0f) 0f else d / max, max)
    }

    fun hsvToArgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun q(f: Float) = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (q(r) shl 16) or (q(g) shl 8) or q(b)
    }
}
