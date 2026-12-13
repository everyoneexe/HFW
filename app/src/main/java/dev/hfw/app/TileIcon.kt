package dev.hfw.app

/**
 * Pack icons that come as one flat picture are often a filled tile (rounded square or circle) with a glyph on it. Handed to the
 * system as a flat icon, a launcher wraps them in its own plate and the tile shows as a small square inside a white circle.
 * This finds such a tile so it can become a real adaptive icon: the tile fills the window and its own colour fills the rest.
 */
object TileIcon {
    /** [side] is the square (inside the tile's bounding box) to crop; [color] is the tile's edge colour (ARGB, opaque). */
    class Info(val left: Int, val top: Int, val side: Int, val color: Int)

    private const val SOLID = 200
    private const val MIN_FILL_PERCENT = 60

    /** [argb] is a [size] x [size] picture. Null when it is not a filled tile (a glyph on transparent room, or nothing). */
    fun analyze(argb: IntArray, size: Int): Info? {
        if (size <= 0 || argb.size < size * size) return null
        var l = size; var t = size; var r = -1; var b = -1; var count = 0
        for (y in 0 until size) for (x in 0 until size) {
            if ((argb[y * size + x] ushr 24) >= SOLID) {
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
                count++
            }
        }
        if (r < l || b < t) return null
        val w = r - l + 1
        val h = b - t + 1
        if (count * 100 < w * h * MIN_FILL_PERCENT) return null
        val side = minOf(w, h)
        val left = l + (w - side) / 2
        val top = t + (h - side) / 2
        // the colour of the tile's rim: opaque pixels within 8 percent of the square's edge
        val rim = maxOf(1, side * 8 / 100)
        var sr = 0L; var sg = 0L; var sb = 0L; var n = 0
        for (y in top until top + side) for (x in left until left + side) {
            val edge = minOf(x - left, left + side - 1 - x, y - top, top + side - 1 - y)
            if (edge >= rim) continue
            val p = argb[y * size + x]
            if ((p ushr 24) < SOLID) continue
            sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF; n++
        }
        if (n == 0) return null
        val color = (0xFF shl 24) or ((sr / n).toInt() shl 16) or ((sg / n).toInt() shl 8) or (sb / n).toInt()
        return Info(left, top, side, color)
    }

    /** Alpha (0..255) of the glyph on a tile of colour [bg]: how far each opaque pixel is from the tile colour. */
    fun glyphAlpha(argb: IntArray, bg: Int): IntArray = IntArray(argb.size) {
        val p = argb[it]
        if ((p ushr 24) < SOLID) 0 else {
            val d = maxOf(
                kotlin.math.abs(((p shr 16) and 0xFF) - ((bg shr 16) and 0xFF)),
                kotlin.math.abs(((p shr 8) and 0xFF) - ((bg shr 8) and 0xFF)),
                kotlin.math.abs((p and 0xFF) - (bg and 0xFF)),
            )
            (d * 255 / 90).coerceIn(0, 255)
        }
    }
}
