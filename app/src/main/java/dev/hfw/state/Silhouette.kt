package dev.hfw.state

/**
 * A clean one-colour shape for a themed (monochrome) icon, made from the alpha of a coloured foreground. Soft shadows and
 * halos (low alpha) are dropped and hairline gaps (the seam between a folder's flap and body, say) are closed, so the launcher
 * does not paint them as a smudge. Pure arithmetic on an alpha plane, so it is testable without Android.
 */
object Silhouette {
    /**
     * [alpha] is a [w]x[h] plane of 0..255 values. Pixels at or above [threshold] count as shape; the shape is closed by
     * [closeRadius] pixels (dilate, then erode) and its edge softened by a 3x3 average. Returns a new plane of 0..255.
     */
    fun mask(alpha: IntArray, w: Int, h: Int, threshold: Int = 150, closeRadius: Int = 3): IntArray {
        require(alpha.size == w * h)
        var m = BooleanArray(alpha.size) { alpha[it] >= threshold }
        if (closeRadius > 0) {
            m = box(m, w, h, closeRadius, dilate = true)
            m = box(m, w, h, closeRadius, dilate = false)
        }
        val out = IntArray(m.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                var n = 0
                for (dy in -1..1) {
                    val yy = y + dy
                    if (yy < 0 || yy >= h) continue
                    for (dx in -1..1) {
                        val xx = x + dx
                        if (xx < 0 || xx >= w) continue
                        n++
                        if (m[yy * w + xx]) sum++
                    }
                }
                out[y * w + x] = sum * 255 / n
            }
        }
        return out
    }

    /** Square-window dilation or erosion by [r], done as two 1-D passes. Outside the plane counts as empty for dilation and as set for erosion, so a shape touching the edge is not eaten. */
    private fun box(src: BooleanArray, w: Int, h: Int, r: Int, dilate: Boolean): BooleanArray {
        val tmp = BooleanArray(src.size)
        val out = BooleanArray(src.size)
        pass(src, tmp, w, h, r, dilate, horizontal = true)
        pass(tmp, out, w, h, r, dilate, horizontal = false)
        return out
    }

    private fun pass(src: BooleanArray, dst: BooleanArray, w: Int, h: Int, r: Int, dilate: Boolean, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val prefix = IntArray(len + 1)
        for (line in 0 until lines) {
            for (i in 0 until len) {
                val idx = if (horizontal) line * w + i else i * w + line
                prefix[i + 1] = prefix[i] + if (src[idx]) 1 else 0
            }
            for (i in 0 until len) {
                val lo = maxOf(0, i - r)
                val hi = minOf(len - 1, i + r)
                val count = prefix[hi + 1] - prefix[lo]
                val idx = if (horizontal) line * w + i else i * w + line
                dst[idx] = if (dilate) count > 0 else count == hi - lo + 1
            }
        }
    }
}
