package dev.hfw.state

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

/**
 * An adaptive custom icon travels through the normal icon pipeline (provider, rule store, backups, size limits) as
 * one ordinary PNG: the picture is the flat fallback (also the preview), and a private ancillary chunk (`hfLy`)
 * carries the layers as PNGs of their own. Decoders that do not know the chunk skip it, so every existing consumer
 * keeps working; only the overlay builder in system_server looks inside.
 *
 * Chunk data: version(1) flags(1) [bgColor(4)] then, in order fg, bg, mono: length(4) + PNG bytes, for each flagged layer.
 */
object LayeredIcon {
    class Layers(
        val fg: ByteArray?,
        val bg: ByteArray?,
        val mono: ByteArray?,
        /** Set when the background is one solid colour (ARGB): lets colour-typed layer resources be overlaid exactly. */
        val bgColor: Int? = null,
    )

    private const val VERSION = 1
    private const val F_FG = 1
    private const val F_BG = 2
    private const val F_MONO = 4
    private const val F_COLOR = 8

    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val TYPE = byteArrayOf('h'.code.toByte(), 'f'.code.toByte(), 'L'.code.toByte(), 'y'.code.toByte())
    private val IEND = byteArrayOf('I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte())

    fun isPng(b: ByteArray): Boolean = b.size > SIGNATURE.size && SIGNATURE.indices.all { b[it] == SIGNATURE[it] }

    /** [flat] plus the layers, or null when [flat] is not a PNG, no layer is given or the result would exceed [maxBytes]. */
    fun attach(flat: ByteArray, layers: Layers, maxBytes: Int = Limits.MAX_ICON_BYTES): ByteArray? {
        if (!isPng(flat)) return null
        val parts = listOf(F_FG to layers.fg, F_BG to layers.bg, F_MONO to layers.mono)
        if (parts.all { it.second == null } && layers.bgColor == null) return null
        if (parts.any { it.second != null && !isPng(it.second!!) }) return null
        var flags = 0
        for ((f, b) in parts) if (b != null) flags = flags or f
        if (layers.bgColor != null) flags = flags or F_COLOR
        val data = ByteArrayOutputStream()
        data.write(VERSION)
        data.write(flags)
        if (layers.bgColor != null) writeInt(data, layers.bgColor)
        for ((_, b) in parts) if (b != null) { writeInt(data, b.size); data.write(b) }
        val body = data.toByteArray()
        val end = iendOffset(flat) ?: return null
        val out = ByteArrayOutputStream(flat.size + body.size + 12)
        out.write(flat, 0, end)
        writeChunk(out, TYPE, body)
        out.write(flat, end, flat.size - end)
        return if (out.size() <= maxBytes) out.toByteArray() else null
    }

    /** The layers carried by [png], or null for an ordinary icon (or a malformed chunk). */
    fun read(png: ByteArray): Layers? {
        if (!isPng(png)) return null
        var pos = SIGNATURE.size
        while (pos + 12 <= png.size) {
            val len = readInt(png, pos)
            if (len < 0 || len > png.size - pos - 12) return null
            val typeAt = pos + 4
            if (matches(png, typeAt, IEND)) return null
            if (matches(png, typeAt, TYPE)) return parse(png, pos + 8, len)
            pos += 12 + len
        }
        return null
    }

    private fun parse(b: ByteArray, start: Int, len: Int): Layers? {
        val end = start + len
        if (len < 2 || b[start].toInt() != VERSION) return null
        val flags = b[start + 1].toInt()
        var p = start + 2
        var color: Int? = null
        if (flags and F_COLOR != 0) {
            if (p + 4 > end) return null
            color = readInt(b, p)
            p += 4
        }
        fun layer(flag: Int): ByteArray? {
            if (flags and flag == 0) return null
            if (p + 4 > end) throw IllegalArgumentException()
            val n = readInt(b, p)
            p += 4
            if (n <= 0 || n > end - p) throw IllegalArgumentException()
            val out = b.copyOfRange(p, p + n)
            p += n
            if (!isPng(out)) throw IllegalArgumentException()
            return out
        }
        return try {
            val fg = layer(F_FG)
            val bg = layer(F_BG)
            val mono = layer(F_MONO)
            if (fg == null && bg == null && mono == null && color == null) null else Layers(fg, bg, mono, color)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun iendOffset(png: ByteArray): Int? {
        var pos = SIGNATURE.size
        while (pos + 12 <= png.size) {
            val len = readInt(png, pos)
            if (len < 0 || len > png.size - pos - 12) return null
            if (matches(png, pos + 4, IEND)) return pos
            pos += 12 + len
        }
        return null
    }

    private fun matches(b: ByteArray, at: Int, t: ByteArray) = t.indices.all { b[at + it] == t[it] }

    private fun readInt(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun writeInt(o: ByteArrayOutputStream, v: Int) {
        o.write(v ushr 24); o.write(v ushr 16); o.write(v ushr 8); o.write(v)
    }

    private fun writeChunk(o: ByteArrayOutputStream, type: ByteArray, data: ByteArray) {
        writeInt(o, data.size)
        o.write(type)
        o.write(data)
        val crc = CRC32()
        crc.update(type)
        crc.update(data)
        writeInt(o, crc.value.toInt())
    }
}
