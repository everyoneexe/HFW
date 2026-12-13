package dev.hfw.app

import android.content.Context
import android.os.Build

/** Turns one pack icon into the PNG HFW stores, following Icon style and the tile policy. Used by the app and by the daily calendar refresh. */
class PackIconEncoder(private val ctx: Context, private val repo: IconPackRepo) {
    /** The dark and the light tone of the system colour; plain grays where the system has none (before Android 12). */
    fun tones(): PackIconStyler.Tones = try {
        if (Build.VERSION.SDK_INT >= 31) {
            PackIconStyler.Tones(
                ctx.getColor(android.R.color.system_accent2_800) or (0xFF shl 24),
                ctx.getColor(android.R.color.system_accent2_100) or (0xFF shl 24),
            )
        } else PackIconStyler.Tones(GlyphColor.DARK_NEUTRAL, GlyphColor.LIGHT_NEUTRAL)
    } catch (_: Throwable) { PackIconStyler.Tones(GlyphColor.DARK_NEUTRAL, GlyphColor.LIGHT_NEUTRAL) }

    /** [square] puts the glyph on a rounded square tile (in any style but the launcher's) instead of the launcher's shape. */
    fun encode(pack: String, drawable: String, px: Int, style: PackStyle, fixed: Int, tiles: TilePolicy, square: Boolean = false): ByteArray? {
        val icon = repo.layers(pack, drawable) ?: return null
        return try {
            if (icon.flat != null) {
                // in a style other than the launcher's, a flat picture becomes an adaptive icon on a background; otherwise it goes as it is
                val styled = PackIconStyler.style(icon.flat, style, fixed, tones(), tiles)
                if (styled != null) {
                    try { layered(styled.fg, styled.color, styled.mono, square, px) } finally { styled.fg.recycle(); styled.mono?.recycle() }
                } else IconCodec.encodePng(icon.flat, px)
            } else {
                // an adaptive pack icon (Lawnicons, say) brings its own background; the tile policy decides whether the style replaces it
                val own = icon.backgroundColor
                val recolor = style != PackStyle.LAUNCHER && icon.foreground != null && when (tiles) {
                    TilePolicy.KEEP -> false
                    TilePolicy.ALL -> true
                    TilePolicy.NEUTRAL -> own != null && GlyphColor.isNeutral(own)
                }
                if (recolor) layered(icon.foreground!!, PackIconStyler.backgroundFor(icon.foreground, style, fixed, tones()), icon.monochrome, square, px)
                else IconCodec.encodeLayered(icon.foreground, icon.background, if (icon.background == null) own else null, icon.monochrome, px)
            }
        } finally {
            icon.flat?.recycle(); icon.foreground?.recycle(); icon.background?.recycle(); icon.monochrome?.recycle()
        }
    }

    private fun layered(fg: android.graphics.Bitmap, color: Int, mono: android.graphics.Bitmap?, square: Boolean, px: Int): ByteArray? {
        val sq = if (square) PackIconStyler.squareLayers(fg, color, mono) else null
        if (sq == null) return IconCodec.encodeLayered(fg, null, color, mono, px)
        return try { IconCodec.encodeLayered(sq.fg, sq.bg, null, sq.mono, px) } finally { sq.fg.recycle(); sq.bg.recycle(); sq.mono?.recycle() }
    }
}
