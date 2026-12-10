package io.github.daniel_geron.smm2injector.archive

import java.io.IOException
import java.security.SecureRandom
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption of Super Mario Maker 2 course files (course_data_XXX.bcd).
 *
 * Format and course key table from MariOver's SMM2/encryption.py (TheGreatRambler, MIT); key generation
 * matches smmdb (Tarnadas, MIT) and Kinnay's NintendoClients (MIT).
 *
 * A course file is: 0x10-byte header | AES-128-CBC encrypted course | IV | random seed | AES-CMAC.
 * The AES and CMAC keys are derived from the seed with sead::Random and a fixed key table.
 *
 * Coursebot thumbnails (course_thumb_XXX.btl) use the same scheme with their own key table and no
 * header, around 0x1BFD0 bytes of: a JPEG padded to 0x1BF9C bytes | that size (u32) |
 * HMAC-SHA256 of the padded JPEG | the 16-byte seed of the HMAC key (derived like the AES keys).
 * The game rejects a thumbnail without a valid HMAC and reports the course as corrupted.
 */
object CourseCrypto {
    const val DECRYPTED_SIZE = 0x5BFC0
    const val FILE_SIZE = 0x10 + DECRYPTED_SIZE + 0x30
    const val THUMBNAIL_SIZE = 0x1BFD0
    const val THUMBNAIL_FILE_SIZE = THUMBNAIL_SIZE + 0x30
    /** Room for the JPEG inside a thumbnail, before its HMAC trailer. */
    const val THUMBNAIL_JPEG_SIZE = 0x1BF9C

    private val random = SecureRandom()

    fun encrypt(decrypted: ByteArray): ByteArray {
        require(decrypted.size == DECRYPTED_SIZE) { "A course is $DECRYPTED_SIZE bytes, got ${decrypted.size}" }
        val crc = CRC32().apply { update(decrypted) }.value
        val header = ByteArray(0x10).also {
            putLe32(it, 0, 1)            // version
            putLe16(it, 4, 0x10)         // file type
            putLe16(it, 6, 1)
            putLe32(it, 8, crc.toInt())
            "SCDL".toByteArray(Charsets.US_ASCII).copyInto(it, 12)
        }
        return header + seal(KEY_TABLE, decrypted)
    }

    /** Decrypts a course file and verifies its CMAC; throws if the file is damaged. */
    fun decrypt(file: ByteArray): ByteArray {
        if (file.size != FILE_SIZE) throw IOException("Not a course file")
        return unseal(KEY_TABLE, file, 0x10, DECRYPTED_SIZE) ?: throw IOException("Course file checksum doesn't match")
    }

    /** Encrypts a JPEG into a course_thumb_XXX.btl file; null if it isn't a JPEG or doesn't fit. */
    fun encryptThumbnail(jpeg: ByteArray): ByteArray? {
        val isJpeg = jpeg.size > 4 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()
        if (!isJpeg || jpeg.size > THUMBNAIL_JPEG_SIZE) return null
        val plain = jpeg.copyOf(THUMBNAIL_SIZE)
        putLe32(plain, THUMBNAIL_JPEG_SIZE, THUMBNAIL_JPEG_SIZE)
        val seed = ByteArray(16).also(random::nextBytes)
        thumbnailHmac(plain, seed).copyInto(plain, THUMBNAIL_JPEG_SIZE + 4)
        seed.copyInto(plain, THUMBNAIL_JPEG_SIZE + 4 + 32)
        return seal(THUMBNAIL_KEY_TABLE, plain)
    }

    /** True if a decrypted thumbnail's HMAC trailer is valid (the game checks it). */
    fun thumbnailTrailerValid(plain: ByteArray): Boolean {
        if (plain.size != THUMBNAIL_SIZE || le32(plain, THUMBNAIL_JPEG_SIZE) != THUMBNAIL_JPEG_SIZE) return false
        val seed = plain.copyOfRange(THUMBNAIL_JPEG_SIZE + 36, THUMBNAIL_SIZE)
        return thumbnailHmac(plain, seed).contentEquals(plain.copyOfRange(THUMBNAIL_JPEG_SIZE + 4, THUMBNAIL_JPEG_SIZE + 36))
    }

    private fun thumbnailHmac(plain: ByteArray, seed: ByteArray): ByteArray {
        val key = createKey(THUMBNAIL_KEY_TABLE, SeadRandom(seed))
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            update(plain, 0, THUMBNAIL_JPEG_SIZE)
            doFinal()
        }
    }

    /** Decrypts a course_thumb_XXX.btl file into the padded JPEG; throws if the file is damaged. */
    fun decryptThumbnail(file: ByteArray): ByteArray {
        if (file.size != THUMBNAIL_FILE_SIZE) throw IOException("Not a thumbnail file")
        return unseal(THUMBNAIL_KEY_TABLE, file, 0, THUMBNAIL_SIZE) ?: throw IOException("Thumbnail checksum doesn't match")
    }

    /** Encrypts [plain] and appends IV | seed | CMAC. */
    private fun seal(table: LongArray, plain: ByteArray): ByteArray {
        val seed = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(16).also(random::nextBytes)
        val rand = SeadRandom(seed)
        val aesKey = createKey(table, rand)
        val cmacKey = createKey(table, rand)
        val encrypted = Cipher.getInstance("AES/CBC/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
            doFinal(plain)
        }
        return encrypted + iv + seed + cmac(cmacKey, plain)
    }

    /** Decrypts [size] bytes at [offset], followed by IV | seed | CMAC; null if the CMAC doesn't match. */
    private fun unseal(table: LongArray, file: ByteArray, offset: Int, size: Int): ByteArray? {
        val footer = offset + size
        val iv = file.copyOfRange(footer, footer + 16)
        val rand = SeadRandom(file.copyOfRange(footer + 16, footer + 32))
        val aesKey = createKey(table, rand)
        val cmacKey = createKey(table, rand)
        val decrypted = Cipher.getInstance("AES/CBC/NoPadding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
            doFinal(file, offset, size)
        }
        return decrypted.takeIf { cmac(cmacKey, it).contentEquals(file.copyOfRange(footer + 32, footer + 48)) }
    }

    private fun createKey(table: LongArray, rand: SeadRandom): ByteArray {
        val key = ByteArray(16)
        for (i in 0 until 4) {
            var value = 0
            for (j in 0 until 4) {
                val index = rand.next() ushr 26
                val shift = (rand.next() ushr 27) and 0x18
                value = (value shl 8) or ((table[index] ushr shift).toInt() and 0xFF)
            }
            putLe32(key, i * 4, value)
        }
        return key
    }

    /** AES-CMAC (RFC 4493) for input that is a whole number of blocks. */
    private fun cmac(key: ByteArray, data: ByteArray): ByteArray {
        require(data.size % 16 == 0)
        val ecb = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }
        val k1 = shiftLeftXor(ecb.doFinal(ByteArray(16)))
        val msg = data.copyOf()
        for (i in 0 until 16) msg[msg.size - 16 + i] = (msg[msg.size - 16 + i].toInt() xor k1[i].toInt()).toByte()
        val cbc = Cipher.getInstance("AES/CBC/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ByteArray(16)))
            doFinal(msg)
        }
        return cbc.copyOfRange(cbc.size - 16, cbc.size)
    }

    private fun shiftLeftXor(block: ByteArray): ByteArray {
        val out = ByteArray(16)
        var carry = 0
        for (i in 15 downTo 0) {
            val b = block[i].toInt() and 0xFF
            out[i] = ((b shl 1) or carry).toByte()
            carry = b ushr 7
        }
        if (block[0].toInt() and 0x80 != 0) out[15] = (out[15].toInt() xor 0x87).toByte()
        return out
    }

    /** sead::Random, Nintendo's xorshift128 generator. */
    private class SeadRandom(seed: ByteArray) {
        private val s = IntArray(4) { le32(seed, it * 4) }

        init {
            if (s.all { it == 0 }) {
                s[0] = 1; s[1] = 0x6C078967; s[2] = 0x714ACB41; s[3] = 0x48077044
            }
        }

        fun next(): Int {
            var t = s[0] xor (s[0] shl 11)
            t = t xor (t ushr 8) xor s[3] xor (s[3] ushr 19)
            s[0] = s[1]; s[1] = s[2]; s[2] = s[3]; s[3] = t
            return t
        }
    }

    private fun le32(b: ByteArray, p: Int): Int =
        (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or
            ((b[p + 2].toInt() and 0xFF) shl 16) or ((b[p + 3].toInt() and 0xFF) shl 24)

    private fun putLe32(b: ByteArray, p: Int, v: Int) {
        for (i in 0 until 4) b[p + i] = (v ushr (8 * i)).toByte()
    }

    private fun putLe16(b: ByteArray, p: Int, v: Int) {
        b[p] = v.toByte(); b[p + 1] = (v ushr 8).toByte()
    }

    private val KEY_TABLE = longArrayOf(
        0x7AB1C9D2, 0xCA750936, 0x3003E59C, 0xF261014B, 0x2E25160A, 0xED614811, 0xF1AC6240,
        0xD59272CD, 0xF38549BF, 0x6CF5B327, 0xDA4DB82A, 0x820C435A, 0xC95609BA, 0x19BE08B0,
        0x738E2B81, 0xED3C349A, 0x045275D1, 0xE0A73635, 0x1DEBF4DA, 0x9924B0DE, 0x6A1FC367,
        0x71970467, 0xFC55ABEB, 0x368D7489, 0x0CC97D1D, 0x17CC441E, 0x3528D152, 0xD0129B53,
        0xE12A69E9, 0x13D1BDB7, 0x32EAA9ED, 0x42F41D1B, 0xAEA5F51F, 0x42C5D23C, 0x7CC742ED,
        0x723BA5F9, 0xDE5B99E3, 0x2C0055A4, 0xC38807B4, 0x4C099B61, 0xC4E4568E, 0x8C29C901,
        0xE13B34AC, 0xE7C3F212, 0xB67EF941, 0x08038965, 0x8AFD1E6A, 0x8E5341A3, 0xA4C61107,
        0xFBAF1418, 0x9B05EF64, 0x3C91734E, 0x82EC6646, 0xFB19F33E, 0x3BDE6FE2, 0x17A84CCA,
        0xCCDF0CE9, 0x50E4135C, 0xFF2658B2, 0x3780F156, 0x7D8F5D68, 0x517CBED1, 0x1FCDDF0D,
        0x77A58C94
    )

    /** Thumbnail key table, from the game's code (it sits right after the course key table). */
    private val THUMBNAIL_KEY_TABLE = longArrayOf(
        0x39B399D2, 0xFAE40B38, 0x851BC213, 0x8CB4E3D9, 0x7ED1C46A, 0xE8050462, 0xD8D24F76,
        0xB52886FC, 0x67890BF0, 0xF5329CB0, 0xD597FB28, 0x2B8EE0EA, 0x47574C51, 0x0F7569D9,
        0xCF1163AE, 0xE4A153BF, 0xD1FAE468, 0xD4C64738, 0x360106F5, 0xDD7EB113, 0xC296F3E2,
        0x2C58F258, 0x79B554E1, 0x85DF9D06, 0xAA307330, 0x01410F69, 0xB2F2C573, 0x82B93EB1,
        0xF351A11C, 0x63098693, 0x885B5DA5, 0x8872A8ED, 0xACD9CB13, 0xED7FBCAD, 0xE6A41EC2,
        0x5F44E79F, 0x8346F5B5, 0x389FE6ED, 0x507124B5, 0xE9B23EAA, 0x577113F0, 0xA95ED917,
        0x2F62D158, 0x47843F86, 0xC65637D0, 0x2F272052, 0xBA4A4CC4, 0xB5F146F6, 0x501B87A7,
        0x51FC3A93, 0x6EDE3F02, 0x3D265728, 0x9B809440, 0x75B89229, 0xF6A280CC, 0x8537FA68,
        0x5B5ED19A, 0x6FC05BB6, 0xF4EF5261, 0xAA1B7D4F, 0xFCB26110, 0x00AD3D74, 0xC0E73A4B,
        0xF132E7C7
    )
}
