package dev.hfw.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import java.io.ByteArrayOutputStream

/** Renders the rounded "HFW" icon with arbitrary background, outline, and fill colors. */
object HfwIconRenderer {
    fun renderBitmap(sizePx: Int, bg: Int, outline: Int, fill: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if ((bg ushr 24) != 0) canvas.drawColor(bg)

        val scale = sizePx / 108f
        val path = Path().apply {
            // H
            moveTo(30f * scale, 44f * scale); lineTo(30f * scale, 64f * scale)
            moveTo(40f * scale, 44f * scale); lineTo(40f * scale, 64f * scale)
            moveTo(30f * scale, 54f * scale); lineTo(40f * scale, 54f * scale)
            // F
            moveTo(48f * scale, 64f * scale); lineTo(48f * scale, 44f * scale); lineTo(57f * scale, 44f * scale)
            moveTo(48f * scale, 53.5f * scale); lineTo(55.5f * scale, 53.5f * scale)
            // W
            moveTo(64f * scale, 44f * scale)
            lineTo(67f * scale, 64f * scale)
            lineTo(71f * scale, 51f * scale)
            lineTo(75f * scale, 64f * scale)
            lineTo(78f * scale, 44f * scale)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        paint.color = outline
        paint.strokeWidth = 9.5f * scale
        canvas.drawPath(path, paint)

        paint.color = fill
        paint.strokeWidth = 5f * scale
        canvas.drawPath(path, paint)
        return bmp
    }

    fun renderPng(sizePx: Int, bg: Int, outline: Int, fill: Int): ByteArray {
        val bmp = renderBitmap(sizePx, bg, outline, fill)
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray()
        }
    }
}
