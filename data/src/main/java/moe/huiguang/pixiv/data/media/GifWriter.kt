/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import java.io.OutputStream

/** Full-frame GIF89a stream with independent local palettes and infinite playback. */
internal class GifWriter(private val out: OutputStream, private val width: Int, private val height: Int) {
    private val palette = FramePalette()
    private val codes = GifCodes(out)
    private var remainderMs = 0

    init {
        require(width in 1..65535 && height in 1..65535)
        out.write("GIF89a".toByteArray())
        word(width)
        word(height)
        out.write(byteArrayOf(0x70, 0, 0, 0x21, 0xff.toByte(), 11))
        out.write("NETSCAPE2.0".toByteArray())
        out.write(byteArrayOf(3, 1, 0, 0, 0))
    }

    private fun word(value: Int) {
        out.write(value)
        out.write(value ushr 8)
    }

    fun frame(argb: IntArray, delayMs: Int) {
        require(argb.size == width * height && delayMs in 1..655350)
        val duration = delayMs + remainderMs
        val ticks = ((duration + 5) / 10).coerceIn(1, 65535)
        remainderMs = (duration - ticks * 10).coerceIn(-5, 5)
        out.write(byteArrayOf(0x21, 0xf9.toByte(), 4, 4))
        word(ticks)
        out.write(byteArrayOf(0, 0, 0x2c, 0, 0, 0, 0))
        word(width)
        word(height)
        out.write(0x87)
        palette.build(argb)
        out.write(palette.rgb)
        codes.compress(argb, palette)
    }

    fun finish() = out.write(0x3b)
}

/** Split occupied RGB555 bins along their widest channel, retaining true mean RGB values. */
private class FramePalette {
    val rgb = ByteArray(768)
    private val count = IntArray(32768)
    private val red = IntArray(32768)
    private val green = IntArray(32768)
    private val blue = IntArray(32768)
    private val indices = IntArray(32768)
    private val bins = IntArray(32768)

    private fun bin(c: Int) = ((c ushr 9) and 0x7c00) or ((c ushr 6) and 0x3e0) or ((c ushr 3) and 31)
    fun index(c: Int) = indices[bin(c)]

    fun build(pixels: IntArray) {
        count.fill(0)
        rgb.fill(0)
        var n = 0
        for (c in pixels) {
            val b = bin(c)
            if (count[b]++ == 0) {
                bins[n++] = b
                red[b] = 0
                green[b] = 0
                blue[b] = 0
            }
            red[b] += (c ushr 16) and 255
            green[b] += (c ushr 8) and 255
            blue[b] += c and 255
        }
        split(0, n, 0, minOf(n, 256))
    }

    private fun split(start: Int, end: Int, first: Int, slots: Int) {
        if (slots == 1) {
            var r = 0
            var g = 0
            var b = 0
            var total = 0
            for (i in start until end) {
                val key = bins[i]
                indices[key] = first
                r += red[key]
                g += green[key]
                b += blue[key]
                total += count[key]
            }
            rgb[first * 3] = (r / total).toByte()
            rgb[first * 3 + 1] = (g / total).toByte()
            rgb[first * 3 + 2] = (b / total).toByte()
            return
        }
        var channel = 0
        var range = 0
        var pivot = 0
        for (shift in 0..10 step 5) {
            var lo = 31
            var hi = 0
            for (i in start until end) {
                val v = (bins[i] ushr shift) and 31
                lo = minOf(lo, v)
                hi = maxOf(hi, v)
            }
            if (hi - lo > range) {
                channel = shift
                range = hi - lo
                pivot = (hi + lo) / 2
            }
        }
        var mid = start
        for (i in start until end) {
            if (((bins[i] ushr channel) and 31) <= pivot) {
                val tmp = bins[mid]
                bins[mid++] = bins[i]
                bins[i] = tmp
            }
        }
        val left = (slots / 2).coerceIn(maxOf(1, slots - (end - mid)), minOf(slots - 1, mid - start))
        split(start, mid, first, left)
        split(mid, end, first + left, slots - left)
    }
}

/** GIF LZW: a 12-bit dictionary and little-endian codes packed into 255-byte sub-blocks. */
private class GifCodes(private val out: OutputStream) {
    private val keys = IntArray(8192)
    private val values = IntArray(8192)
    private val block = ByteArray(255)
    private var used = 0
    private var pending = 0
    private var bits = 0
    private var width = 9
    private var next = 258

    fun compress(colors: IntArray, palette: FramePalette) {
        out.write(8)
        width = 9
        clear()
        var prefix = palette.index(colors[0])
        for (i in 1 until colors.size) {
            val suffix = palette.index(colors[i])
            val key = (prefix shl 8) or suffix
            var slot = (key * -1640531527) ushr 19
            while (keys[slot] != -1 && keys[slot] != key) slot = (slot + 1) and 8191
            if (keys[slot] == key) {
                prefix = values[slot]
            } else {
                emit(prefix)
                if (next < 4096) {
                    keys[slot] = key
                    values[slot] = next++
                } else {
                    clear()
                }
                prefix = suffix
            }
        }
        emit(prefix)
        emit(257)
        if (bits > 0) append(pending)
        bits = 0
        pending = 0
        if (used > 0) flush()
        out.write(0)
    }

    private fun clear() {
        // The clear code itself must use the dictionary width before reset.
        emit(256)
        keys.fill(-1)
        next = 258
        width = 9
    }

    private fun emit(code: Int) {
        pending = pending or (code shl bits)
        bits += width
        while (bits >= 8) {
            append(pending)
            bits -= 8
            pending = pending ushr 8
        }
        if (next == (1 shl width) && width < 12) width++
    }

    private fun append(value: Int) {
        block[used++] = value.toByte()
        if (used == block.size) flush()
    }

    private fun flush() {
        out.write(used)
        out.write(block, 0, used)
        used = 0
    }
}
