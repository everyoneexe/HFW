package dev.hfw.app

import android.graphics.Bitmap

/** Turns a flat pack icon into adaptive layers in a [PackStyle]. */
object PackIconStyler {
    /** [color] is opaque ARGB. [mono] is the themed layer, when there is a better one than none. */
    class Styled(val fg: Bitmap, val color: Int, val mono: Bitmap?)

    /** Tones of the system colour, a dark one and a light one. */
    class Tones(val dark: Int, val light: Int)

    /** Null (keep the picture flat) for [PackStyle.LAUNCHER] or when the picture cannot be laid out. */
    fun style(flat: Bitmap, style: PackStyle, fixed: Int, tones: Tones): Styled? {
        if (style == PackStyle.LAUNCHER) return null
        // a filled tile (rounded square, circle) brings its own colour: it fills the icon, the glyph keeps its place
        IconCodec.tileLayers(flat)?.let { return Styled(it.fg, it.color, it.mono) }
        val fg = IconCodec.inset(flat, 1f) ?: return null
        val px = IntArray(fg.width * fg.height)
        fg.getPixels(px, 0, fg.width, 0, 0, fg.width, fg.height)
        val stats = GlyphColor.analyze(px, 4)
        val color = when (style) {
            PackStyle.FIXED -> fixed or (0xFF shl 24)
            PackStyle.SYSTEM -> if (stats.visible == 0) tones.light else if (stats.light) tones.dark else tones.light
            else -> GlyphColor.autoBackground(stats)
        }
        return Styled(fg, color, null)
    }
}
