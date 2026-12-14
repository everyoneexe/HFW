package dev.hfw.app

import android.graphics.Bitmap

/** Turns a flat pack icon into adaptive layers in a [PackStyle]. */
object PackIconStyler {
    /** [color] is opaque ARGB. [mono] is the themed layer, when there is a better one than none. */
    class Styled(val fg: Bitmap, val color: Int, val mono: Bitmap?)

    /** Tones of the system colour, a dark one and a light one. */
    class Tones(val dark: Int, val light: Int)

    /** Null (keep the picture flat) for [PackStyle.LAUNCHER] or when the picture cannot be laid out. */
    fun style(flat: Bitmap, style: PackStyle, fixed: Int, tones: Tones, tiles: TilePolicy = TilePolicy.NEUTRAL): Styled? {
        if (style == PackStyle.LAUNCHER) return null
        // a filled tile (rounded square, circle) brings its own colour: it fills the icon, the glyph keeps its place
        val tile = IconCodec.tileLayers(flat)
        if (tile != null) {
            val recolor = when (tiles) {
                TilePolicy.KEEP -> false
                TilePolicy.ALL -> true
                TilePolicy.NEUTRAL -> GlyphColor.isNeutral(tile.color)
            }
            return if (recolor) Styled(tile.fg, backgroundFor(tile.fg, style, fixed, tones), tile.mono) else Styled(tile.fg, tile.color, tile.mono)
        }
        val fg = IconCodec.inset(flat, 1f) ?: return null
        return Styled(fg, backgroundFor(fg, style, fixed, tones), null)
    }

    /** A glyph on a rounded square tile, as adaptive layers: the square sits in the part of the icon every mask shows. */
    class Square(val fg: Bitmap, val bg: Bitmap, val mono: Bitmap?)

    /** [fg] and [mono] are layers as the other styles use them (glyph filling the visible window); [color] is the tile. */
    fun squareLayers(fg: Bitmap, color: Int, mono: Bitmap?): Square? = try {
        val n = IconCodec.LAYER_PX
        val window = n * 2 / 3f
        val side = window * TILE
        val from = (n - side) / 2f
        val bg = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bg).drawRoundRect(
            android.graphics.RectF(from, from, from + side, from + side), side * CORNER, side * CORNER,
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color },
        )
        Square(shrunk(fg, TILE * GLYPH), bg, mono?.let { shrunk(it, TILE * GLYPH) })
    } catch (_: Throwable) { null }

    /** [src] redrawn at [scale] of its size around the centre. */
    private fun shrunk(src: Bitmap, scale: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val w = src.width * scale
        val h = src.height * scale
        val l = (src.width - w) / 2f
        val t = (src.height - h) / 2f
        android.graphics.Canvas(out).drawBitmap(
            src, null, android.graphics.RectF(l, t, l + w, t + h),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG),
        )
        return out
    }

    /** Tile side as a part of the visible window: small enough that its corners stay inside a round mask. */
    private const val TILE = 0.70f
    private const val CORNER = 0.22f
    /** The glyph's size inside the tile. */
    private const val GLYPH = 0.74f

    /** The background colour (opaque ARGB) the [style] gives to a glyph layer [fg]. */
    fun backgroundFor(fg: Bitmap, style: PackStyle, fixed: Int, tones: Tones): Int {
        if (style == PackStyle.FIXED) return fixed or (0xFF shl 24)
        val px = IntArray(fg.width * fg.height)
        fg.getPixels(px, 0, fg.width, 0, 0, fg.width, fg.height)
        val stats = GlyphColor.analyze(px, 4)
        return when (style) {
            PackStyle.SYSTEM -> if (stats.visible == 0 || !stats.light) tones.light else tones.dark
            else -> GlyphColor.autoBackground(stats)
        }
    }
}
