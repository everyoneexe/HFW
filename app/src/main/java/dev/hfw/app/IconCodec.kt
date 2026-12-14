package dev.hfw.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import dev.hfw.state.LayeredIcon
import dev.hfw.state.Limits
import dev.hfw.state.Silhouette
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Turns a user-picked image into the PNG the hook accepts (square, bounded size) and decodes stored PNGs safely. */
object IconCodec {
    /** Decodes with a bounded size so a huge photo cannot exhaust the manager's memory. */
    fun decodeSampled(open: () -> InputStream?, maxSide: Int = 1024): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
        else {
            var sample = 1
            while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
            open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }
    } catch (_: Throwable) {
        null
    }

    /** Centre-crops to a square and scales to [px]; falls back to smaller sizes until the PNG fits the hook's limit. */
    fun encodePng(src: Bitmap, px: Int): ByteArray? {
        val side = minOf(src.width, src.height)
        if (side <= 0) return null
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        try {
            for (size in listOf(px, 384, 256, 192, 128).filter { it <= px.coerceAtMost(Limits.MAX_ICON_PX) }.distinct()) {
                val scaled = Bitmap.createScaledBitmap(square, size, size, true)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (scaled !== square) scaled.recycle()
                if (out.size() <= Limits.MAX_ICON_BYTES) return out.toByteArray()
            }
            return null
        } finally {
            if (square !== src) square.recycle()
        }
    }

    /** True for a picture that fills its frame, false for an icon or logo with transparent room (see [ImageKind]). */
    fun looksLikePicture(src: Bitmap): Boolean = try {
        val small = Bitmap.createScaledBitmap(src, 64, 64, false)
        val px = IntArray(64 * 64)
        small.getPixels(px, 0, 64, 0, 0, 64, 64)
        if (small !== src) small.recycle()
        ImageKind.isPicture(IntArray(px.size) { px[it] ushr 24 })
    } catch (_: Throwable) {
        false
    }

    /**
     * A picture as a foreground layer that shows whole: centre-cropped to a square and drawn at [fraction] of the 72 dp window
     * the mask can reveal, with transparent room around it so a background colour or image shows.
     */
    fun inset(src: Bitmap, fraction: Float): Bitmap? = try {
        val side = minOf(src.width, src.height)
        val out = Bitmap.createBitmap(LAYER_PX, LAYER_PX, Bitmap.Config.ARGB_8888)
        val target = (LAYER_PX * 2 / 3f * fraction).toInt()
        val from = (LAYER_PX - target) / 2
        Canvas(out).drawBitmap(
            src,
            Rect((src.width - side) / 2, (src.height - side) / 2, (src.width + side) / 2, (src.height + side) / 2),
            Rect(from, from, from + target, from + target),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
        )
        out
    } catch (_: Throwable) {
        null
    }

    /** A filled-tile pack icon turned into adaptive layers: the tile as foreground, its colour behind it, the glyph as themed layer. */
    class TileLayers(val fg: Bitmap, val color: Int, val mono: Bitmap)

    /** Null when [flat] is not a filled tile (see [TileIcon]); the caller then keeps it a flat icon. */
    fun tileLayers(flat: Bitmap): TileLayers? = try {
        val size = minOf(flat.width, flat.height)
        val px = IntArray(size * size)
        flat.getPixels(px, 0, size, 0, 0, size, size)
        val info = TileIcon.analyze(px, size)
        if (info == null) null else {
            val crop = Bitmap.createBitmap(flat, info.left, info.top, info.side, info.side)
            // the tile fills the 72 dp window exactly: a round mask then shows tile colour only, the glyph keeps its place
            val fg = inset(crop, 1f)
            if (crop !== flat) crop.recycle()
            if (fg == null) null else {
                val layer = IntArray(fg.width * fg.height)
                fg.getPixels(layer, 0, fg.width, 0, 0, fg.width, fg.height)
                val alpha = TileIcon.glyphAlpha(layer, info.color)
                val mono = Bitmap.createBitmap(IntArray(alpha.size) { alpha[it] shl 24 }, fg.width, fg.height, Bitmap.Config.ARGB_8888)
                TileLayers(fg, info.color, mono)
            }
        }
    } catch (_: Throwable) {
        null
    }

    /** How much of the visible window a picture fills when it must show whole. */
    const val FIT_FRACTION = 0.7f

    /** Side of one adaptive layer in px: 108 dp at xxxhdpi. */
    const val LAYER_PX = 432

    /**
     * An adaptive custom icon: [fg] over a background ([bg] image or solid [bgColor]), plus an optional [mono] layer for themed
     * icons. The PNG is the flat rendering (what a non-adaptive icon slot shows) carrying the layers inside; see [LayeredIcon].
     * Layers are shrunk step by step until the whole file fits the limit.
     */
    fun encodeLayered(fg: Bitmap?, bg: Bitmap?, bgColor: Int?, mono: Bitmap?, flatPx: Int): ByteArray? {
        if (fg == null && bg == null && bgColor == null && mono == null) return null
        // every layer is optional; the flat picture shows whatever was given (it is what the app list and a non-layered icon slot use)
        val flatBitmap = composeFlat(fg ?: mono, bg, bgColor, flatPx.coerceIn(128, Limits.MAX_ICON_PX)) ?: return null
        try {
            val flat = encodePng(flatBitmap, flatBitmap.width) ?: return null
            for (size in listOf(LAYER_PX, 324, 216)) {
                val fgPng = if (fg != null) layerPng(fg, size) ?: continue else null
                val bgPng = if (bg != null) layerPng(bg, size) ?: continue else if (bgColor != null) solidPng(bgColor) else null
                // no monochrome file: a clean one-colour shape of the foreground, not its soft shadows
                val monoPng = if (mono != null) layerPng(mono, size) ?: continue else if (fg != null) silhouettePng(fg, size) ?: continue else null
                val out = LayeredIcon.attach(flat, LayeredIcon.Layers(fgPng, bgPng, monoPng, if (bg == null) bgColor else null), Limits.LAYERED_TARGET_BYTES)
                if (out != null) return out
            }
            return null
        } finally {
            flatBitmap.recycle()
        }
    }

    /**
     * What a launcher that ignores layers should show: the 72 dp window in the middle of the 108 dp layers (the part an
     * adaptive mask can reveal), background first, foreground on top.
     */
    fun composeFlat(fg: Bitmap?, bg: Bitmap?, bgColor: Int?, px: Int): Bitmap? = try {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (bg != null) drawWindow(canvas, bg, px, paint) else if (bgColor != null) canvas.drawColor(bgColor)
        if (fg != null) drawWindow(canvas, fg, px, paint)
        out
    } catch (_: Throwable) {
        null
    }

    /** Centre square of [src], then its middle two thirds, stretched over the canvas. */
    private fun drawWindow(canvas: Canvas, src: Bitmap, px: Int, paint: Paint) {
        val side = minOf(src.width, src.height)
        val win = side * 2 / 3
        if (win <= 0) return
        val left = (src.width - win) / 2
        val top = (src.height - win) / 2
        canvas.drawBitmap(src, Rect(left, top, left + win, top + win), Rect(0, 0, px, px), paint)
    }

    private fun layerPng(src: Bitmap, size: Int): ByteArray? {
        val side = minOf(src.width, src.height)
        if (side <= 0) return null
        val square = if (src.width == src.height) src else Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val scaled = if (square.width == size) square else Bitmap.createScaledBitmap(square, size, size, true)
        return try {
            ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally {
            if (scaled !== square) scaled.recycle()
            if (square !== src) square.recycle()
        }
    }

    /** [src] as a [size] px layer reduced to one black shape (see [Silhouette]); null when it cannot be read. */
    private fun silhouettePng(src: Bitmap, size: Int): ByteArray? {
        val side = minOf(src.width, src.height)
        if (side <= 0) return null
        val square = if (src.width == src.height) src else Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val scaled = if (square.width == size) square else Bitmap.createScaledBitmap(square, size, size, true)
        var shape: Bitmap? = null
        return try {
            val px = IntArray(size * size)
            scaled.getPixels(px, 0, size, 0, 0, size, size)
            val mask = Silhouette.mask(IntArray(px.size) { px[it] ushr 24 }, size, size, closeRadius = maxOf(2, size / 100))
            val made = Bitmap.createBitmap(IntArray(mask.size) { mask[it] shl 24 }, size, size, Bitmap.Config.ARGB_8888)
            shape = made
            ByteArrayOutputStream().also { made.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            shape?.recycle()
            if (scaled !== square) scaled.recycle()
            if (square !== src) square.recycle()
        }
    }

    /** A background colour as a tiny PNG: a layer stretches over its whole 108 dp box, so 16 px of one colour is enough. */
    private fun solidPng(color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        return try {
            ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally {
            bmp.recycle()
        }
    }

    fun decodePng(bytes: ByteArray): Bitmap? = try {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, b)
        if (b.outWidth <= 0 || b.outWidth > Limits.MAX_ICON_PX || b.outHeight <= 0 || b.outHeight > Limits.MAX_ICON_PX) null
        else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Throwable) {
        null
    }
}
