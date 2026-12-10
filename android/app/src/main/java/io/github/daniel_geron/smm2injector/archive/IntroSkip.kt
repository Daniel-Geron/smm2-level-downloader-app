package io.github.daniel_geron.smm2injector.archive

import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Skips the animation that plays when Super Mario Maker 2 starts (the yellow screen where the logo
 * is drawn), by installing an emulator mod: a copy of the game's boot-scene layout whose intro
 * animations are one frame long. The game then goes straight to the title screen.
 *
 * The layout comes from the user's own RomFS dump (it's stored with the imported game graphics);
 * nothing from the game is included in the app.
 */
object IntroSkip {
    /** The layout's path inside the game's RomFS. */
    const val LAYOUT_PATH = "Layout/Boot_BootScene_00.Nin_NX_NVN.szs"

    /** Folder name of the mod, as shown in the emulator's list of add-ons. */
    const val MOD_NAME = "Skip intro"

    private const val INNER_ARCHIVE = "Boot_BootScene_00.arc"

    /** Animations that keep their length: the title screen's loop and its "press a button" part. */
    private val KEEP = setOf("Loop", "InMain")

    /** Returns the boot layout [original] (a .szs file) with the intro animations cut to one frame. */
    fun patch(original: ByteArray): ByteArray {
        val outer = Yaz0.decompress(original)
        val innerRange = Sarc.files(outer)[INNER_ARCHIVE] ?: throw IOException("This isn't Super Mario Maker 2's boot layout")
        val inner = outer.copyOfRange(innerRange.first, innerRange.last + 1)
        var patched = 0
        for ((name, range) in Sarc.files(inner)) {
            if (!name.endsWith(".bflan")) continue
            val anim = name.substringAfterLast('/').removeSuffix(".bflan").substringAfter("Boot_BootScene_00_")
            if (anim in KEEP || !anim.startsWith("In")) continue
            val pai1 = indexOf(inner, PAI1, range.first, range.last + 1)
            if (pai1 < 0) continue
            // pai1: magic, section size, then the animation's length in frames (u16).
            val at = innerRange.first + pai1 + 8
            outer[at] = 1
            outer[at + 1] = 0
            patched++
        }
        if (patched == 0) throw IOException("The intro animations weren't found in the boot layout")
        return Yaz0.storeUncompressed(outer)
    }

    private val PAI1 = "pai1".toByteArray(Charsets.US_ASCII)

    private fun indexOf(b: ByteArray, needle: ByteArray, from: Int, to: Int): Int {
        outer@ for (i in from..to - needle.size) {
            for (j in needle.indices) if (b[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}

/** Nintendo's Yaz0 compression, used for .szs files. */
object Yaz0 {
    fun isYaz0(b: ByteArray) = b.size >= 16 && b[0] == 'Y'.code.toByte() && b[1] == 'a'.code.toByte() &&
        b[2] == 'z'.code.toByte() && b[3] == '0'.code.toByte()

    fun decompress(b: ByteArray): ByteArray {
        if (!isYaz0(b)) throw IOException("Not a Yaz0 file")
        val size = ((b[4].toInt() and 0xFF) shl 24) or ((b[5].toInt() and 0xFF) shl 16) or
            ((b[6].toInt() and 0xFF) shl 8) or (b[7].toInt() and 0xFF)
        val out = ByteArray(size)
        var src = 16
        var dst = 0
        try {
            while (dst < size) {
                val flags = b[src++].toInt() and 0xFF
                for (bit in 7 downTo 0) {
                    if (dst >= size) break
                    if (flags and (1 shl bit) != 0) {
                        out[dst++] = b[src++]
                    } else {
                        val b1 = b[src++].toInt() and 0xFF
                        val b2 = b[src++].toInt() and 0xFF
                        val dist = ((b1 and 0x0F) shl 8 or b2) + 1
                        var len = b1 ushr 4
                        len = if (len == 0) (b[src++].toInt() and 0xFF) + 0x12 else len + 2
                        if (dist > dst) throw IOException("Bad Yaz0 data")
                        repeat(len) { if (dst < size) { out[dst] = out[dst - dist]; dst++ } }
                    }
                }
            }
        } catch (e: IndexOutOfBoundsException) {
            throw IOException("Bad Yaz0 data")
        }
        return out
    }

    /** A valid Yaz0 file holding [data] without compressing it (the game reads it the same). */
    fun storeUncompressed(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(16 + data.size + data.size / 8 + 1)
        out.write("Yaz0".toByteArray(Charsets.US_ASCII))
        out.write(data.size ushr 24); out.write(data.size ushr 16); out.write(data.size ushr 8); out.write(data.size)
        out.write(ByteArray(8))
        var i = 0
        while (i < data.size) {
            val n = minOf(8, data.size - i)
            out.write(0xFF)
            out.write(data, i, n)
            i += n
        }
        return out.toByteArray()
    }
}
