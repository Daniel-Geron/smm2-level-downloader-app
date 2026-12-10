package io.github.daniel_geron.smm2injector.archive

import java.io.IOException

/**
 * A small Zstandard decompressor (RFC 8878), for the game's .zs and .pack files. Plain Kotlin so
 * it runs the same on Android and PC. Dictionaries aren't supported (the game doesn't use them).
 */
object Zstd {
    private const val MAGIC = 0xFD2FB528.toInt()

    fun isZstd(data: ByteArray) = data.size >= 4 && le32(data, 0) == MAGIC

    fun decompress(src: ByteArray): ByteArray {
        val out = Output(src.size * 4)
        var pos = 0
        while (pos + 4 <= src.size) {
            val magic = le32(src, pos)
            if (magic and 0xFFFFFFF0.toInt() == 0x184D2A50) { // skippable frame
                pos += 8 + le32(src, pos + 4)
                continue
            }
            if (magic != MAGIC) throw IOException("Not a zstd frame")
            pos = Frame(src, pos + 4, out).decode()
        }
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- helpers

    private fun le32(b: ByteArray, p: Int) =
        (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or
            ((b[p + 2].toInt() and 0xFF) shl 16) or ((b[p + 3].toInt() and 0xFF) shl 24)

    private fun highBit(v: Int) = 31 - Integer.numberOfLeadingZeros(v)

    private class Output(initial: Int) {
        var buf = ByteArray(maxOf(initial, 1024))
        var size = 0

        fun ensure(extra: Int) {
            if (size + extra > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + extra))
        }

        fun write(src: ByteArray, from: Int, len: Int) {
            ensure(len)
            System.arraycopy(src, from, buf, size, len)
            size += len
        }

        fun copyMatch(offset: Int, length: Int) {
            if (offset <= 0 || offset > size) throw IOException("Bad zstd match offset")
            ensure(length)
            var from = size - offset
            if (offset >= length) {
                System.arraycopy(buf, from, buf, size, length)
                size += length
            } else {
                repeat(length) { buf[size++] = buf[from++] }
            }
        }

        fun toByteArray() = buf.copyOf(size)
    }

    /** Reads bits backwards from the end of [start, end), as zstd's FSE and Huffman streams are written. */
    private class BackwardBits(private val b: ByteArray, private val start: Int, end: Int) {
        /** Number of bits not read yet; reading below 0 gives zeros. */
        var remaining: Int

        init {
            if (end <= start) throw IOException("Empty zstd bitstream")
            val last = b[end - 1].toInt() and 0xFF
            if (last == 0) throw IOException("Bad zstd bitstream padding")
            remaining = (end - start - 1) * 8 + highBit(last)
        }

        private val limit = end

        /** The [n] bits (n <= 32) starting at bit [p], with bits outside the stream read as 0. */
        private fun bitsAt(p: Int, n: Int): Int {
            if (n == 0) return 0
            if (p < 0) return if (p + n <= 0) 0 else bitsAt(0, p + n) shl -p
            var v = 0L
            val first = start + (p ushr 3)
            for (i in 0 until 5) {
                val idx = first + i
                if (idx >= limit) break
                v = v or ((b[idx].toLong() and 0xFF) shl (8 * i))
            }
            return ((v ushr (p and 7)) and ((1L shl n) - 1)).toInt()
        }

        fun read(n: Int): Int {
            remaining -= n
            return bitsAt(remaining, n)
        }

        fun peek(n: Int): Int = bitsAt(remaining - n, n)

        fun skip(n: Int) {
            remaining -= n
        }
    }

    // ---------------------------------------------------------------- FSE

    private class FseTable(val log: Int, val symbol: IntArray, val bits: IntArray, val base: IntArray) {
        companion object {
            fun rle(symbol: Int) = FseTable(0, intArrayOf(symbol), intArrayOf(0), intArrayOf(0))

            fun build(norm: IntArray, symbolCount: Int, log: Int): FseTable {
                val size = 1 shl log
                val symbol = IntArray(size)
                val next = IntArray(symbolCount)
                var high = size - 1
                for (s in 0 until symbolCount) {
                    if (norm[s] == -1) {
                        symbol[high--] = s
                        next[s] = 1
                    } else {
                        next[s] = norm[s]
                    }
                }
                val step = (size shr 1) + (size shr 3) + 3
                val mask = size - 1
                var pos = 0
                for (s in 0 until symbolCount) {
                    repeat(maxOf(norm[s], 0)) {
                        symbol[pos] = s
                        do pos = (pos + step) and mask while (pos > high)
                    }
                }
                if (pos != 0) throw IOException("Bad zstd FSE table")
                val bits = IntArray(size)
                val base = IntArray(size)
                for (u in 0 until size) {
                    val s = symbol[u]
                    val n = next[s]++
                    bits[u] = log - highBit(n)
                    base[u] = (n shl bits[u]) - size
                }
                return FseTable(log, symbol, bits, base)
            }

            /** Reads a table description starting at [pos]; returns the table and the bytes used. */
            fun read(b: ByteArray, pos: Int, end: Int, maxSymbol: Int, maxLog: Int): Pair<FseTable, Int> {
                var bit = 0
                fun peek(): Int {
                    var v = 0L
                    val first = pos + (bit ushr 3)
                    for (i in 0 until 5) {
                        val idx = first + i
                        if (idx >= end) break
                        v = v or ((b[idx].toLong() and 0xFF) shl (8 * i))
                    }
                    return (v ushr (bit and 7)).toInt()
                }
                val log = (peek() and 0xF) + 5
                if (log > maxLog) throw IOException("zstd FSE table too large")
                bit += 4
                var remaining = (1 shl log) + 1
                var threshold = 1 shl log
                var nbBits = log + 1
                val norm = IntArray(maxSymbol + 1)
                var s = 0
                var prevZero = false
                while (remaining > 1 && s <= maxSymbol) {
                    if (prevZero) {
                        var n0 = s
                        while (true) {
                            val flag = peek() and 3
                            bit += 2
                            n0 += flag
                            if (flag != 3) break
                        }
                        if (n0 > maxSymbol + 1) throw IOException("Bad zstd FSE table")
                        while (s < n0) norm[s++] = 0
                        if (s > maxSymbol) break
                    }
                    val v = peek()
                    val max = 2 * threshold - 1 - remaining
                    var count: Int
                    if ((v and (threshold - 1)) < max) {
                        count = v and (threshold - 1)
                        bit += nbBits - 1
                    } else {
                        count = v and (2 * threshold - 1)
                        if (count >= threshold) count -= max
                        bit += nbBits
                    }
                    count--
                    remaining -= if (count < 0) -count else count
                    norm[s++] = count
                    prevZero = count == 0
                    while (remaining < threshold) {
                        nbBits--
                        threshold = threshold shr 1
                    }
                }
                if (remaining != 1) throw IOException("Bad zstd FSE table")
                return build(norm, s, log) to ((bit + 7) ushr 3)
            }
        }
    }

    private val LL_DEFAULT = intArrayOf(
        4, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 2, 1, 1, 1, 1, 1, -1, -1, -1, -1,
    )
    private val ML_DEFAULT = intArrayOf(
        1, 4, 3, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
        1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -1, -1, -1, -1, -1, -1, -1,
    )
    private val OF_DEFAULT = intArrayOf(
        1, 1, 1, 1, 1, 1, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -1, -1, -1, -1, -1,
    )
    private val llDefault by lazy { FseTable.build(LL_DEFAULT, LL_DEFAULT.size, 6) }
    private val mlDefault by lazy { FseTable.build(ML_DEFAULT, ML_DEFAULT.size, 6) }
    private val ofDefault by lazy { FseTable.build(OF_DEFAULT, OF_DEFAULT.size, 5) }

    private val LL_BASE = intArrayOf(
        0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18, 20, 22, 24, 28, 32, 40, 48, 64, 128, 256, 512,
        1024, 2048, 4096, 8192, 16384, 32768, 65536,
    )
    private val LL_BITS = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 4, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16,
    )
    private val ML_BASE = IntArray(53) { if (it < 32) it + 3 else 0 }.also {
        val tail = intArrayOf(35, 37, 39, 41, 43, 47, 51, 59, 67, 83, 99, 131, 259, 515, 1027, 2051, 4099, 8195, 16387, 32771, 65539)
        tail.copyInto(it, 32)
    }
    private val ML_BITS = IntArray(53).also {
        intArrayOf(1, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16).copyInto(it, 32)
    }

    // ---------------------------------------------------------------- Huffman

    private class Huffman(val maxBits: Int, val symbol: IntArray, val length: IntArray) {
        fun decodeStream(src: ByteArray, start: Int, end: Int, out: ByteArray, outPos: Int, count: Int) {
            val bits = BackwardBits(src, start, end)
            for (i in 0 until count) {
                val v = bits.peek(maxBits)
                out[outPos + i] = symbol[v].toByte()
                bits.skip(length[v])
            }
            if (bits.remaining != 0) throw IOException("Bad zstd Huffman stream")
        }

        companion object {
            /** Reads a Huffman tree description at [pos]; returns the table and the bytes used. */
            fun read(b: ByteArray, pos: Int, end: Int): Pair<Huffman, Int> {
                val header = b[pos].toInt() and 0xFF
                val weights = IntArray(256)
                var count: Int
                val used: Int
                if (header >= 128) {
                    count = header - 127
                    used = 1 + (count + 1) / 2
                    for (i in 0 until count) {
                        val byte = b[pos + 1 + i / 2].toInt() and 0xFF
                        weights[i] = if (i % 2 == 0) byte shr 4 else byte and 0xF
                    }
                } else {
                    // Weights compressed with FSE, two interleaved states.
                    val (table, descSize) = FseTable.read(b, pos + 1, pos + 1 + header, 255, 6)
                    val bits = BackwardBits(b, pos + 1 + descSize, pos + 1 + header)
                    var s1 = bits.read(table.log)
                    var s2 = bits.read(table.log)
                    count = 0
                    while (true) {
                        if (count >= 255) throw IOException("Bad zstd Huffman weights")
                        weights[count++] = table.symbol[s1]
                        s1 = table.base[s1] + bits.read(table.bits[s1])
                        if (bits.remaining < 0) {
                            weights[count++] = table.symbol[s2]
                            break
                        }
                        weights[count++] = table.symbol[s2]
                        s2 = table.base[s2] + bits.read(table.bits[s2])
                        if (bits.remaining < 0) {
                            weights[count++] = table.symbol[s1]
                            break
                        }
                    }
                    used = 1 + header
                }
                // The last weight is implied: it makes the total a power of two.
                var total = 0
                for (i in 0 until count) if (weights[i] > 0) total += 1 shl (weights[i] - 1)
                if (total == 0) throw IOException("Bad zstd Huffman weights")
                val maxBits = highBit(total) + 1
                val rest = (1 shl maxBits) - total
                if (rest and (rest - 1) != 0) throw IOException("Bad zstd Huffman weights")
                weights[count++] = highBit(rest) + 1
                if (maxBits > 11) throw IOException("zstd Huffman table too large")

                val size = 1 shl maxBits
                val symbol = IntArray(size)
                val length = IntArray(size)
                var p = 0
                for (w in 1..maxBits) {
                    for (s in 0 until count) {
                        if (weights[s] != w) continue
                        val n = 1 shl (w - 1)
                        val len = maxBits + 1 - w
                        for (k in 0 until n) {
                            symbol[p + k] = s
                            length[p + k] = len
                        }
                        p += n
                    }
                }
                if (p != size) throw IOException("Bad zstd Huffman table")
                return Huffman(maxBits, symbol, length) to used
            }
        }
    }

    // ---------------------------------------------------------------- frames and blocks

    private class Frame(private val b: ByteArray, private var pos: Int, private val out: Output) {
        private var huffman: Huffman? = null
        private var llTable: FseTable? = null
        private var ofTable: FseTable? = null
        private var mlTable: FseTable? = null
        private val rep = intArrayOf(1, 4, 8)
        private val literals = ByteArray(1 shl 17)

        fun decode(): Int {
            val desc = b[pos++].toInt() and 0xFF
            val fcsFlag = desc shr 6
            val singleSegment = (desc shr 5) and 1 == 1
            val checksum = (desc shr 2) and 1 == 1
            val dictIdSize = intArrayOf(0, 1, 2, 4)[desc and 3]
            if (!singleSegment) pos++ // window descriptor
            if (dictIdSize > 0) {
                var id = 0
                for (i in 0 until dictIdSize) id = id or ((b[pos + i].toInt() and 0xFF) shl (8 * i))
                if (id != 0) throw IOException("zstd dictionaries aren't supported")
                pos += dictIdSize
            }
            val fcsSize = when (fcsFlag) {
                0 -> if (singleSegment) 1 else 0
                1 -> 2
                2 -> 4
                else -> 8
            }
            if (fcsSize > 0) {
                var fcs = 0L
                for (i in 0 until fcsSize) fcs = fcs or ((b[pos + i].toLong() and 0xFF) shl (8 * i))
                if (fcsSize == 2) fcs += 256
                if (fcs in 1..Int.MAX_VALUE.toLong()) out.ensure(fcs.toInt())
                pos += fcsSize
            }
            while (true) {
                val h = (b[pos].toInt() and 0xFF) or ((b[pos + 1].toInt() and 0xFF) shl 8) or ((b[pos + 2].toInt() and 0xFF) shl 16)
                pos += 3
                val last = h and 1 == 1
                val type = (h shr 1) and 3
                val size = h ushr 3
                when (type) {
                    0 -> {
                        out.write(b, pos, size)
                        pos += size
                    }
                    1 -> {
                        out.ensure(size)
                        val v = b[pos++]
                        repeat(size) { out.buf[out.size++] = v }
                    }
                    2 -> {
                        compressedBlock(pos, pos + size)
                        pos += size
                    }
                    else -> throw IOException("Bad zstd block")
                }
                if (last) break
            }
            if (checksum) pos += 4
            return pos
        }

        private fun compressedBlock(start: Int, end: Int) {
            var p = start
            // Literals section.
            val b0 = b[p].toInt() and 0xFF
            val litType = b0 and 3
            val sizeFormat = (b0 shr 2) and 3
            val litCount: Int
            if (litType == 0 || litType == 1) {
                val headerSize: Int
                when (sizeFormat) {
                    0, 2 -> {
                        litCount = b0 shr 3
                        headerSize = 1
                    }
                    1 -> {
                        litCount = (b0 shr 4) + ((b[p + 1].toInt() and 0xFF) shl 4)
                        headerSize = 2
                    }
                    else -> {
                        litCount = (b0 shr 4) + ((b[p + 1].toInt() and 0xFF) shl 4) + ((b[p + 2].toInt() and 0xFF) shl 12)
                        headerSize = 3
                    }
                }
                p += headerSize
                if (litType == 0) {
                    System.arraycopy(b, p, literals, 0, litCount)
                    p += litCount
                } else {
                    literals.fill(b[p], 0, litCount)
                    p += 1
                }
            } else {
                val b1 = b[p + 1].toInt() and 0xFF
                val b2 = b[p + 2].toInt() and 0xFF
                val streams: Int
                val compSize: Int
                when (sizeFormat) {
                    0, 1 -> {
                        streams = if (sizeFormat == 0) 1 else 4
                        litCount = (b0 shr 4) or ((b1 and 0x3F) shl 4)
                        compSize = (b1 shr 6) or (b2 shl 2)
                        p += 3
                    }
                    2 -> {
                        val b3 = b[p + 3].toInt() and 0xFF
                        streams = 4
                        litCount = (b0 shr 4) or (b1 shl 4) or ((b2 and 3) shl 12)
                        compSize = (b2 shr 2) or (b3 shl 6)
                        p += 4
                    }
                    else -> {
                        val b3 = b[p + 3].toInt() and 0xFF
                        val b4 = b[p + 4].toInt() and 0xFF
                        streams = 4
                        litCount = (b0 shr 4) or (b1 shl 4) or ((b2 and 0x3F) shl 12)
                        compSize = (b2 shr 6) or (b3 shl 2) or (b4 shl 10)
                        p += 5
                    }
                }
                val litEnd = p + compSize
                if (litType == 2) {
                    val (table, used) = Huffman.read(b, p, litEnd)
                    huffman = table
                    p += used
                }
                val table = huffman ?: throw IOException("zstd literals reuse a missing table")
                if (streams == 1) {
                    table.decodeStream(b, p, litEnd, literals, 0, litCount)
                } else {
                    val s1 = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)
                    val s2 = (b[p + 2].toInt() and 0xFF) or ((b[p + 3].toInt() and 0xFF) shl 8)
                    val s3 = (b[p + 4].toInt() and 0xFF) or ((b[p + 5].toInt() and 0xFF) shl 8)
                    var sp = p + 6
                    val per = (litCount + 3) / 4
                    val sizes = intArrayOf(s1, s2, s3, litEnd - sp - s1 - s2 - s3)
                    for (i in 0 until 4) {
                        val n = if (i < 3) per else litCount - 3 * per
                        table.decodeStream(b, sp, sp + sizes[i], literals, i * per, n)
                        sp += sizes[i]
                    }
                }
                p = litEnd
            }

            // Sequences section.
            var seqCount = b[p++].toInt() and 0xFF
            if (seqCount >= 128) {
                seqCount = if (seqCount < 255) {
                    ((seqCount - 128) shl 8) + (b[p++].toInt() and 0xFF)
                } else {
                    val v = (b[p].toInt() and 0xFF) + ((b[p + 1].toInt() and 0xFF) shl 8) + 0x7F00
                    p += 2
                    v
                }
            }
            if (seqCount == 0) {
                out.write(literals, 0, litCount)
                return
            }
            val modes = b[p++].toInt() and 0xFF
            fun table(mode: Int, default: () -> FseTable, previous: FseTable?, maxSymbol: Int, maxLog: Int): FseTable =
                when (mode) {
                    0 -> default()
                    1 -> FseTable.rle(b[p++].toInt() and 0xFF)
                    2 -> {
                        val (t, used) = FseTable.read(b, p, end, maxSymbol, maxLog)
                        p += used
                        t
                    }
                    else -> previous ?: throw IOException("zstd sequences reuse a missing table")
                }
            val ll = table(modes shr 6, { llDefault }, llTable, 35, 9).also { llTable = it }
            val of = table((modes shr 4) and 3, { ofDefault }, ofTable, 31, 8).also { ofTable = it }
            val ml = table((modes shr 2) and 3, { mlDefault }, mlTable, 52, 9).also { mlTable = it }

            val bits = BackwardBits(b, p, end)
            var llState = bits.read(ll.log)
            var ofState = bits.read(of.log)
            var mlState = bits.read(ml.log)
            var litPos = 0
            for (i in 0 until seqCount) {
                val ofCode = of.symbol[ofState]
                val mlCode = ml.symbol[mlState]
                val llCode = ll.symbol[llState]
                if (ofCode > 31 || mlCode > 52 || llCode > 35) throw IOException("Bad zstd sequence")
                val ofValue = (1 shl ofCode) + bits.read(ofCode)
                val matchLength = ML_BASE[mlCode] + bits.read(ML_BITS[mlCode])
                val litLength = LL_BASE[llCode] + bits.read(LL_BITS[llCode])

                val offset: Int
                if (ofValue > 3) {
                    offset = ofValue - 3
                    rep[2] = rep[1]
                    rep[1] = rep[0]
                    rep[0] = offset
                } else {
                    val idx = ofValue - 1 + if (litLength == 0) 1 else 0
                    when (idx) {
                        0 -> offset = rep[0]
                        1 -> {
                            offset = rep[1]
                            rep[1] = rep[0]
                            rep[0] = offset
                        }
                        else -> {
                            offset = if (idx == 3) rep[0] - 1 else rep[2]
                            rep[2] = rep[1]
                            rep[1] = rep[0]
                            rep[0] = offset
                        }
                    }
                }

                if (litPos + litLength > litCount) throw IOException("Bad zstd sequence")
                out.write(literals, litPos, litLength)
                litPos += litLength
                out.copyMatch(offset, matchLength)

                if (i < seqCount - 1) {
                    llState = ll.base[llState] + bits.read(ll.bits[llState])
                    mlState = ml.base[mlState] + bits.read(ml.bits[mlState])
                    ofState = of.base[ofState] + bits.read(of.bits[ofState])
                }
            }
            out.write(literals, litPos, litCount - litPos)
        }
    }
}
