package io.github.daniel_geron.smm2injector.archive

import java.io.IOException

/** An image as ARGB pixels, row by row from the top. */
class Sprite(val width: Int, val height: Int, val argb: IntArray) {
    fun crop(x: Int, y: Int, w: Int, h: Int): Sprite {
        val out = IntArray(w * h)
        for (row in 0 until h) System.arraycopy(argb, (y + row) * width + x, out, row * w, w)
        return Sprite(w, h, out)
    }

    /** The smallest part holding every visible pixel, or null if it's fully transparent. */
    fun trimmed(): Sprite? {
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (argb[y * width + x] ushr 24 != 0) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return null
        return crop(minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    /** Halves the size (box filter), for the big NSMBU tilesets. */
    fun halved(): Sprite {
        val w = width / 2
        val h = height / 2
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for ((dx, dy) in QUAD) {
                val p = argb[(y * 2 + dy) * width + x * 2 + dx]
                val pa = p ushr 24
                a += pa
                r += (p shr 16 and 0xFF) * pa
                g += (p shr 8 and 0xFF) * pa
                b += (p and 0xFF) * pa
            }
            out[y * w + x] = if (a == 0) 0 else ((a / 4) shl 24) or ((r / a) shl 16) or ((g / a) shl 8) or (b / a)
        }
        return Sprite(w, h, out)
    }

    private companion object {
        val QUAD = listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1)
    }
}

/** Nintendo's SARC archives (the game's .pack files). */
object Sarc {
    fun isSarc(b: ByteArray) = b.size > 0x20 && b[0] == 'S'.code.toByte() && b[1] == 'A'.code.toByte() &&
        b[2] == 'R'.code.toByte() && b[3] == 'C'.code.toByte()

    /** The archive's files by name. */
    fun read(b: ByteArray): Map<String, ByteArray> =
        files(b).mapValues { (_, range) -> b.copyOfRange(range.first, range.last + 1) }

    /** Where each of the archive's files is in [b], by name. */
    fun files(b: ByteArray): Map<String, IntRange> {
        if (!isSarc(b)) throw IOException("Not a SARC archive")
        val dataStart = le32(b, 0x0C)
        if (String(b, 0x14, 4, Charsets.US_ASCII) != "SFAT") throw IOException("Bad SARC archive")
        val count = le16(b, 0x1A)
        val nameTable = 0x20 + count * 16 + 8
        val out = LinkedHashMap<String, IntRange>()
        for (i in 0 until count) {
            val node = 0x20 + i * 16
            val attr = le32(b, node + 4)
            val start = le32(b, node + 8)
            val end = le32(b, node + 12)
            val name = if (attr and 0x01000000 != 0) {
                val p = nameTable + (attr and 0xFFFF) * 4
                var e = p
                while (b[e].toInt() != 0) e++
                String(b, p, e - p, Charsets.UTF_8)
            } else {
                "file$i"
            }
            out[name] = (dataStart + start) until (dataStart + end)
        }
        return out
    }
}

/** A texture in a BNTX file (embedded in the game's .bfres models). */
class Texture(
    val name: String,
    val width: Int,
    val height: Int,
    val format: Int,
    private val blockHeight: Int,
    private val data: ByteArray,
    private val offset: Int,
) {
    /** Whether [decode] can read this texture's format. */
    val supported: Boolean get() = (format ushr 8) in setOf(0x0B, 0x1A, 0x1C, 0x20)

    fun decode(): Sprite {
        val type = format ushr 8
        if (type == 0x0B) {
            val linear = Swizzle.deswizzle(data, offset, width, height, 4, blockHeight)
            val argb = IntArray(width * height) {
                val p = it * 4
                ((linear[p + 3].toInt() and 0xFF) shl 24) or ((linear[p].toInt() and 0xFF) shl 16) or
                    ((linear[p + 1].toInt() and 0xFF) shl 8) or (linear[p + 2].toInt() and 0xFF)
            }
            return Sprite(width, height, argb)
        }
        val blockBytes = when (type) {
            0x1A -> 8
            0x1C, 0x20 -> 16
            else -> throw IOException("Unsupported texture format ${Integer.toHexString(format)}")
        }
        val bw = (width + 3) / 4
        val bh = (height + 3) / 4
        val linear = Swizzle.deswizzle(data, offset, bw, bh, blockBytes, blockHeight)
        val argb = IntArray(width * height)
        val block = IntArray(16)
        for (by in 0 until bh) for (bx in 0 until bw) {
            val p = (by * bw + bx) * blockBytes
            when (type) {
                0x1A -> Bcn.bc1(linear, p, block, true)
                0x1C -> Bcn.bc3(linear, p, block)
                else -> Bcn.bc7(linear, p, block)
            }
            for (y in 0 until 4) for (x in 0 until 4) {
                val px = bx * 4 + x
                val py = by * 4 + y
                if (px < width && py < height) argb[py * width + px] = block[y * 4 + x]
            }
        }
        return Sprite(width, height, argb)
    }
}

object Bntx {
    /** The textures of the BNTX inside [file] (a .bfres model or a BNTX itself), or empty if there's none. */
    fun textures(file: ByteArray): List<Texture> {
        val start = indexOf(file, BNTX_MAGIC)
        if (start < 0) return emptyList()
        val b = if (start == 0) file else file.copyOfRange(start, file.size)
        val count = le32(b, 0x24)
        val infoArray = le64(b, 0x28)
        return (0 until count).map { i ->
            val p = le64(b, infoArray + i * 8)
            if (String(b, p, 4, Charsets.US_ASCII) != "BRTI") throw IOException("Bad BNTX texture")
            val nameAt = le64(b, p + 0x60)
            val name = String(b, nameAt + 2, le16(b, nameAt), Charsets.UTF_8)
            Texture(
                name = name,
                width = le32(b, p + 0x24),
                height = le32(b, p + 0x28),
                format = le32(b, p + 0x1C),
                blockHeight = 1 shl (le32(b, p + 0x34) and 7),
                data = b,
                offset = le64(b, le64(b, p + 0x70)),
            )
        }
    }

    private val BNTX_MAGIC = byteArrayOf('B'.code.toByte(), 'N'.code.toByte(), 'T'.code.toByte(), 'X'.code.toByte(), 0, 0, 0, 0)

    private fun indexOf(b: ByteArray, pattern: ByteArray): Int {
        outer@ for (i in 0..b.size - pattern.size) {
            for (j in pattern.indices) if (b[i + j] != pattern[j]) continue@outer
            return i
        }
        return -1
    }
}

/** The Switch GPU's block-linear texture layout. */
object Swizzle {
    /** Reorders [width]x[height] elements of [bpe] bytes from block-linear to row-major. */
    fun deswizzle(src: ByteArray, offset: Int, width: Int, height: Int, bpe: Int, blockHeight: Int): ByteArray {
        val out = ByteArray(width * height * bpe)
        val gobsWide = (width * bpe + 63) / 64
        for (y in 0 until height) {
            val rowBase = (y / (8 * blockHeight)) * 512 * blockHeight * gobsWide + ((y % (8 * blockHeight)) / 8) * 512 +
                ((y % 8) / 2) * 64 + (y % 2) * 16
            for (x in 0 until width) {
                val xb = x * bpe
                val addr = offset + rowBase + (xb / 64) * 512 * blockHeight + ((xb % 64) / 32) * 256 +
                    ((xb % 32) / 16) * 32 + (xb % 16)
                if (addr + bpe <= src.size) System.arraycopy(src, addr, out, (y * width + x) * bpe, bpe)
            }
        }
        return out
    }
}

/** Block-compressed texture decoders (BC1, BC3 and BC7), each writing a 4x4 block of ARGB pixels. */
object Bcn {
    private fun rgb565(c: Int): IntArray {
        val r = c shr 11 and 0x1F
        val g = c shr 5 and 0x3F
        val b = c and 0x1F
        return intArrayOf((r shl 3) or (r shr 2), (g shl 2) or (g shr 4), (b shl 3) or (b shr 2))
    }

    fun bc1(d: ByteArray, p: Int, out: IntArray, allowTransparent: Boolean) {
        val c0 = le16(d, p)
        val c1 = le16(d, p + 2)
        val a = rgb565(c0)
        val b = rgb565(c1)
        val colors = IntArray(4)
        colors[0] = argb(255, a[0], a[1], a[2])
        colors[1] = argb(255, b[0], b[1], b[2])
        if (c0 > c1 || !allowTransparent) {
            colors[2] = argb(255, (2 * a[0] + b[0]) / 3, (2 * a[1] + b[1]) / 3, (2 * a[2] + b[2]) / 3)
            colors[3] = argb(255, (a[0] + 2 * b[0]) / 3, (a[1] + 2 * b[1]) / 3, (a[2] + 2 * b[2]) / 3)
        } else {
            colors[2] = argb(255, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2)
            colors[3] = 0
        }
        val idx = le32(d, p + 4)
        for (i in 0 until 16) out[i] = colors[(idx ushr (2 * i)) and 3]
    }

    fun bc3(d: ByteArray, p: Int, out: IntArray) {
        bc1(d, p + 8, out, false)
        val a0 = d[p].toInt() and 0xFF
        val a1 = d[p + 1].toInt() and 0xFF
        val alphas = IntArray(8)
        alphas[0] = a0
        alphas[1] = a1
        if (a0 > a1) {
            for (i in 1..6) alphas[i + 1] = ((7 - i) * a0 + i * a1) / 7
        } else {
            for (i in 1..4) alphas[i + 1] = ((5 - i) * a0 + i * a1) / 5
            alphas[6] = 0
            alphas[7] = 255
        }
        var bits = 0L
        for (i in 0 until 6) bits = bits or ((d[p + 2 + i].toLong() and 0xFF) shl (8 * i))
        for (i in 0 until 16) {
            val a = alphas[((bits ushr (3 * i)) and 7).toInt()]
            out[i] = (out[i] and 0xFFFFFF) or (a shl 24)
        }
    }

    // ---------------------------------------------------------------- BC7

    private class Bits(private val d: ByteArray, private val p: Int) {
        private var pos = 0
        fun read(n: Int): Int {
            var v = 0
            for (i in 0 until n) {
                val bit = pos + i
                v = v or (((d[p + (bit ushr 3)].toInt() ushr (bit and 7)) and 1) shl i)
            }
            pos += n
            return v
        }
    }

    // Per mode: subsets, partition bits, rotation bits, index selection bits, color bits, alpha bits,
    // endpoint p-bits, shared p-bits, index bits, second index bits.
    private val MODES = arrayOf(
        intArrayOf(3, 4, 0, 0, 4, 0, 1, 0, 3, 0),
        intArrayOf(2, 6, 0, 0, 6, 0, 0, 1, 3, 0),
        intArrayOf(3, 6, 0, 0, 5, 0, 0, 0, 2, 0),
        intArrayOf(2, 6, 0, 0, 7, 0, 1, 0, 2, 0),
        intArrayOf(1, 0, 2, 1, 5, 6, 0, 0, 2, 3),
        intArrayOf(1, 0, 2, 0, 7, 8, 0, 0, 2, 2),
        intArrayOf(1, 0, 0, 0, 7, 7, 1, 0, 4, 0),
        intArrayOf(2, 6, 0, 0, 5, 5, 1, 0, 2, 0),
    )

    private val WEIGHTS = arrayOf(
        intArrayOf(),
        intArrayOf(),
        intArrayOf(0, 21, 43, 64),
        intArrayOf(0, 9, 18, 27, 37, 46, 55, 64),
        intArrayOf(0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64),
    )

    private val PARTITION2 = intArrayOf(
        52428, 34952, 61166, 60616, 51328, 65260, 65224, 60544, 51200, 65516, 65152, 59392, 65512, 65280, 65520, 61440,
        63248, 142, 28928, 2254, 140, 29456, 12544, 36046, 2188, 12560, 26214, 13932, 6120, 4080, 29070, 14748,
        43690, 61680, 23130, 13260, 15420, 21930, 38550, 42330, 29646, 5064, 12876, 15324, 27030, 49980, 39270, 1632,
        626, 1252, 20032, 10016, 51510, 37740, 14790, 25500, 37686, 40134, 33150, 59160, 52464, 4044, 30532, 60962,
    )

    private val PARTITION3 = longArrayOf(
        2858963024, 1784303680, 1515864576, 1414570152, 2779054080, 2694860880, 1431675040, 1515868240,
        2857697280, 2857719040, 2863289600, 2425393296, 2492765332, 2762253476, 2846200912, 705315408,
        2777960512, 172118100, 2779096320, 1436590240, 2829603924, 1785348160, 2762231808, 437912832,
        5285028, 2862977168, 342452500, 1768494080, 2693105056, 2860651540, 1352967248, 1784283648,
        2846195712, 1351655592, 2829094992, 606348324, 11162880, 613566756, 608801316, 1352993360,
        1342874960, 2863285316, 1717960704, 2778768800, 1352683680, 1764256040, 1152035396, 1717986816,
        2856600644, 1420317864, 2508232064, 2526451200, 2824098984, 2157286784, 2853442580, 2526412800,
        2863272980, 2689618080, 2695210400, 2516582400, 1082146944, 2846402984, 2863311428, 709513812,
    )

    private val ANCHOR2 = intArrayOf(
        15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15,
        15, 2, 8, 2, 2, 8, 8, 15, 2, 8, 2, 2, 8, 8, 2, 2,
        15, 15, 6, 8, 2, 8, 15, 15, 2, 8, 2, 2, 2, 15, 15, 6,
        6, 2, 6, 8, 15, 15, 2, 2, 15, 15, 15, 15, 15, 2, 2, 15,
    )
    private val ANCHOR3A = intArrayOf(
        3, 3, 15, 15, 8, 3, 15, 15, 8, 8, 6, 6, 6, 5, 3, 3,
        3, 3, 8, 15, 3, 3, 6, 10, 5, 8, 8, 6, 8, 5, 15, 15,
        8, 15, 3, 5, 6, 10, 8, 15, 15, 3, 15, 5, 15, 15, 15, 15,
        3, 15, 5, 5, 5, 8, 5, 10, 5, 10, 8, 13, 15, 12, 3, 3,
    )
    private val ANCHOR3B = intArrayOf(
        15, 8, 8, 3, 15, 15, 3, 8, 15, 15, 15, 15, 15, 15, 15, 8,
        15, 8, 15, 3, 15, 8, 15, 8, 3, 15, 6, 10, 15, 15, 10, 8,
        15, 3, 15, 10, 10, 8, 9, 10, 6, 15, 8, 15, 3, 6, 6, 8,
        15, 3, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 3, 15, 15, 8,
    )

    private fun subsetOf(subsets: Int, partition: Int, pixel: Int) = when (subsets) {
        2 -> (PARTITION2[partition] ushr pixel) and 1
        3 -> ((PARTITION3[partition] ushr (2 * pixel)) and 3).toInt()
        else -> 0
    }

    private fun isAnchor(subsets: Int, partition: Int, pixel: Int) = pixel == 0 || when (subsets) {
        2 -> pixel == ANCHOR2[partition]
        3 -> pixel == ANCHOR3A[partition] || pixel == ANCHOR3B[partition]
        else -> false
    }

    private fun unquantize(v: Int, bits: Int): Int {
        val x = v shl (8 - bits)
        return x or (x ushr bits)
    }

    fun bc7(d: ByteArray, p: Int, out: IntArray) {
        val first = d[p].toInt() and 0xFF
        if (first == 0) {
            out.fill(0)
            return
        }
        val mode = Integer.numberOfTrailingZeros(first)
        val m = MODES[mode]
        val subsets = m[0]
        val bits = Bits(d, p)
        bits.read(mode + 1)
        val partition = bits.read(m[1])
        val rotation = bits.read(m[2])
        val indexSelection = bits.read(m[3])
        val endpoints = subsets * 2
        val color = Array(endpoints) { IntArray(4) }
        for (c in 0 until 3) for (e in 0 until endpoints) color[e][c] = bits.read(m[4])
        if (m[5] > 0) for (e in 0 until endpoints) color[e][3] = bits.read(m[5])
        var colorBits = m[4]
        var alphaBits = m[5]
        if (m[6] > 0) {
            for (e in 0 until endpoints) {
                val pb = bits.read(1)
                for (c in 0 until 4) color[e][c] = (color[e][c] shl 1) or pb
            }
            colorBits++
            if (alphaBits > 0) alphaBits++
        } else if (m[7] > 0) {
            for (s in 0 until subsets) {
                val pb = bits.read(1)
                for (e in s * 2 until s * 2 + 2) for (c in 0 until 4) color[e][c] = (color[e][c] shl 1) or pb
            }
            colorBits++
            if (alphaBits > 0) alphaBits++
        }
        for (e in 0 until endpoints) {
            for (c in 0 until 3) color[e][c] = unquantize(color[e][c], colorBits)
            color[e][3] = if (alphaBits > 0) unquantize(color[e][3], alphaBits) else 255
        }

        val indexBits = m[8]
        val index = IntArray(16)
        for (i in 0 until 16) index[i] = bits.read(if (isAnchor(subsets, partition, i)) indexBits - 1 else indexBits)
        val index2 = IntArray(16)
        if (m[9] > 0) for (i in 0 until 16) index2[i] = bits.read(if (i == 0) m[9] - 1 else m[9])

        for (i in 0 until 16) {
            val s = subsetOf(subsets, partition, i)
            val e0 = color[s * 2]
            val e1 = color[s * 2 + 1]
            val px = IntArray(4)
            if (m[9] > 0) {
                val colorIdx = if (indexSelection == 0) index[i] else index2[i]
                val alphaIdx = if (indexSelection == 0) index2[i] else index[i]
                val cw = WEIGHTS[if (indexSelection == 0) indexBits else m[9]][colorIdx]
                val aw = WEIGHTS[if (indexSelection == 0) m[9] else indexBits][alphaIdx]
                for (c in 0 until 3) px[c] = ((64 - cw) * e0[c] + cw * e1[c] + 32) shr 6
                px[3] = ((64 - aw) * e0[3] + aw * e1[3] + 32) shr 6
            } else {
                val w = WEIGHTS[indexBits][index[i]]
                for (c in 0 until 4) px[c] = ((64 - w) * e0[c] + w * e1[c] + 32) shr 6
            }
            when (rotation) {
                1 -> px[0] = px[3].also { px[3] = px[0] }
                2 -> px[1] = px[3].also { px[3] = px[1] }
                3 -> px[2] = px[3].also { px[3] = px[2] }
            }
            out[i] = argb(px[3], px[0], px[1], px[2])
        }
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
}

private fun le16(b: ByteArray, p: Int) = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)

private fun le32(b: ByteArray, p: Int) =
    (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or
        ((b[p + 2].toInt() and 0xFF) shl 16) or ((b[p + 3].toInt() and 0xFF) shl 24)

private fun le64(b: ByteArray, p: Int): Int {
    val v = (le32(b, p).toLong() and 0xFFFFFFFFL) or (le32(b, p + 4).toLong() shl 32)
    if (v < 0 || v > Int.MAX_VALUE) throw IOException("Bad offset in game file")
    return v.toInt()
}
