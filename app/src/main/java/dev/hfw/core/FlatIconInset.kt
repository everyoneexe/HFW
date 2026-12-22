package dev.hfw.core

/**
 * Where a flat icon goes inside an adaptive icon's foreground layer: a square canvas of [side] pixels, the picture between
 * [left], [top], [right] and [bottom]. Launchers only show the middle 72 of a layer's 108 dp, so the picture has to fit there.
 */
internal data class FlatIconInset(val side: Int, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object {
        private const val MIN_SIDE = 108
        private const val MAX_SIDE = 432 // 108 dp at xxxhdpi

        fun of(width: Int, height: Int): FlatIconInset? {
            if (width <= 0 || height <= 0) return null
            val longest = maxOf(width, height)
            val side = (longest * 3L / 2).coerceIn(MIN_SIDE.toLong(), MAX_SIDE.toLong()).toInt()
            val visible = side * 2 / 3
            val w = (width.toLong() * visible / longest).toInt().coerceAtLeast(1)
            val h = (height.toLong() * visible / longest).toInt().coerceAtLeast(1)
            val left = (side - w) / 2
            val top = (side - h) / 2
            return FlatIconInset(side, left, top, left + w, top + h)
        }
    }
}
