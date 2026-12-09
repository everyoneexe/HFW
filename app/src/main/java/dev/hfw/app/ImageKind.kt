package dev.hfw.app

/** Tells a plain picture from an icon or logo: a picture fills its whole frame, an icon leaves transparent room around the subject. */
object ImageKind {
    /** [alpha] holds one 0..255 value per sampled pixel. A picture has (almost) no transparent pixels: under 2 percent. */
    fun isPicture(alpha: IntArray): Boolean {
        if (alpha.isEmpty()) return false
        val clear = alpha.count { it < 16 }
        return clear * 50 < alpha.size
    }
}
