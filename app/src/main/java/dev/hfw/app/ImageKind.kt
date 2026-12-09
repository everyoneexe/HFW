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

/**
 * What the backend does with the layers the person chose. The sheet never switches anything by itself: the choices are only
 * the icon, a background, a themed layer and "shrink to fit"; this decides how the pixels become an icon.
 */
object IconPlan {
    enum class Kind {
        /** One picture that is the whole icon: the original single-file path, nothing is layered. */
        FLAT,

        /** An adaptive icon: foreground, background and themed layer are encoded together. */
        LAYERED,
    }

    /**
     * A picture that fills its frame ([opaque]) and has nothing around or behind it stays a flat icon. Anything else (transparent
     * room, a background, a themed layer, or a picture that must fit inside) needs the layered encoding.
     */
    fun decide(opaque: Boolean, fit: Boolean, hasBackground: Boolean, hasThemed: Boolean, hasIcon: Boolean): Kind =
        if (hasIcon && opaque && !fit && !hasBackground && !hasThemed) Kind.FLAT else Kind.LAYERED
}
