package org.noelo.kuna.engine.loader

/** Bounds-checked, endian-aware reader over a raw file buffer. Never throws. */
class ByteReader(val data: ByteArray, val littleEndian: Boolean = true) {

    val size: Int get() = data.size

    fun has(offset: Long, len: Int): Boolean =
        offset >= 0 && len >= 0 && offset + len <= data.size

    fun u8(offset: Long): Int {
        if (!has(offset, 1)) return 0
        return data[offset.toInt()].toInt() and 0xFF
    }

    fun u16(offset: Long): Int {
        if (!has(offset, 2)) return 0
        val a = data[offset.toInt()].toInt() and 0xFF
        val b = data[offset.toInt() + 1].toInt() and 0xFF
        return if (littleEndian) (b shl 8) or a else (a shl 8) or b
    }

    fun u32(offset: Long): Long {
        if (!has(offset, 4)) return 0
        var v = 0L
        for (i in 3 downTo 0) {
            val shift = if (littleEndian) i else 3 - i
            v = (v shl 8) or ((data[offset.toInt() + shift].toLong()) and 0xFF)
        }
        return v
    }

    fun u64(offset: Long): Long {
        if (!has(offset, 8)) return 0
        var v = 0L
        for (i in 7 downTo 0) {
            val shift = if (littleEndian) i else 7 - i
            v = (v shl 8) or ((data[offset.toInt() + shift].toLong()) and 0xFF)
        }
        return v
    }

    fun s32(offset: Long): Int = u32(offset).toInt()

    /** NUL-terminated ASCII string at [offset], or "" when out of bounds. */
    fun cString(offset: Long, max: Int = 4096): String {
        if (!has(offset, 1)) return ""
        val sb = StringBuilder()
        var i = offset.toInt()
        while (i < data.size && sb.length < max) {
            val c = data[i].toInt() and 0xFF
            if (c == 0) break
            sb.append(c.toChar())
            i++
        }
        return sb.toString()
    }

    fun slice(offset: Long, len: Long): ByteArray {
        if (offset < 0 || len < 0 || offset >= data.size) return ByteArray(0)
        val start = offset.toInt()
        val end = minOf(data.size.toLong(), offset + len).toInt()
        if (end <= start) return ByteArray(0)
        return data.copyOfRange(start, end)
    }

    fun ascii(offset: Long, len: Int): String {
        if (!has(offset, len)) return ""
        val sb = StringBuilder(len)
        for (i in 0 until len) sb.append((data[offset.toInt() + i].toInt() and 0xFF).toChar())
        return sb.toString()
    }
}
