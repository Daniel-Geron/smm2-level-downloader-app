package io.github.daniel_geron.smm2injector.archive

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Reads a file of the user's RomFS dump by its path inside the dump, like "Model/M1_Field_plain.Nin_NX_NVN.zs". */
fun interface RomFs {
    fun read(path: String): ByteArray?
}

/**
 * The game's own graphics, imported from the user's RomFS dump of their copy of Super Mario Maker 2
 * and kept only in the app's private storage. Nothing from the game is included in the app.
 *
 * Holds, per game style (the 2D ones; 3D World uses 3D models, so it isn't supported): the
 * tilesets for each theme by day and night, the backgrounds, a few animated tiles and one frame
 * of each object's sprite. Also keeps the boot-scene layout, for skipping the intro.
 */
class GameGraphics private constructor(private val zip: ZipFile) : Closeable {
    private val cache = HashMap<String, Sprite?>()

    fun sprite(key: String): Sprite? = synchronized(cache) {
        cache.getOrPut(key) {
            val entry = zip.getEntry(key) ?: return@getOrPut null
            DataInputStream(BufferedInputStream(zip.getInputStream(entry))).use { input ->
                val w = input.readInt()
                val h = input.readInt()
                Sprite(w, h, IntArray(w * h) { input.readInt() })
            }
        }
    }

    fun field(style: String, theme: Int, night: Boolean): Sprite? =
        THEMES.getOrNull(theme)?.let { t -> (if (night) sprite("field/$style/${t}_D") else null) ?: sprite("field/$style/$t") }

    fun background(style: String, theme: Int, night: Boolean): Sprite? =
        THEMES.getOrNull(theme)?.let { t -> (if (night) sprite("bg/$style/${t}_D") else null) ?: sprite("bg/$style/$t") }

    fun anim(style: String, name: String): Sprite? = sprite("anim/$style/$name")

    fun obj(style: String, model: String): Sprite? = sprite("obj/$style/$model")

    /** The game's boot-scene layout, for [IntroSkip]. Null for graphics imported by older versions. */
    fun hasIntroLayout(): Boolean = zip.getEntry(INTRO_ENTRY) != null

    fun introLayout(): ByteArray? = zip.getEntry(INTRO_ENTRY)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }

    override fun close() = zip.close()

    companion object {
        /** Bumped when the stored contents change, so older imports are redone. */
        const val VERSION = 1

        /** The 2D game styles, by their two-letter code in course files. */
        val STYLES = listOf("M1", "M3", "MW", "WU")

        /** Theme names in the game's files, by theme number in course files. */
        val THEMES = listOf("plain", "underground", "castle", "airship", "water", "hauntedhouse", "snow", "desert", "athletic", "woods")

        /** Tileset and sprite pixels per tile, as stored (NSMBU's are halved when imported). */
        fun pixelsPerTile(style: String) = if (style == "WU") 32 else 16

        private const val INTRO_ENTRY = "intro/boot-layout.szs"

        private val ANIMS = listOf("toge", "conveyor", "block_hatena", "coin")

        /** Opens imported graphics, or returns null if there are none or they're from an older version. */
        fun open(file: File): GameGraphics? {
            if (!file.isFile) return null
            return runCatching {
                val zip = ZipFile(file)
                val version = zip.getEntry("version")?.let { e -> zip.getInputStream(e).use { String(it.readBytes()) } }
                if (version != VERSION.toString()) {
                    zip.close()
                    null
                } else {
                    GameGraphics(zip)
                }
            }.getOrNull()
        }

        /**
         * Reads the graphics from [romfs] and writes them to [dest]. [progress] gets (done, total).
         * Throws if the dump doesn't look like Super Mario Maker 2.
         */
        fun import(romfs: RomFs, dest: File, progress: (Int, Int) -> Unit) {
            fun unzs(b: ByteArray) = if (Zstd.isZstd(b)) Zstd.decompress(b) else b
            if (romfs.read("Model/M1_Field_plain.Nin_NX_NVN.zs") == null) {
                throw IOException(
                    "This folder doesn't look like a Super Mario Maker 2 RomFS dump. Choose the \"romfs\" " +
                        "folder (the one with the Model and Pack folders in it)."
                )
            }
            val total = STYLES.size * (THEMES.size * 4 + 2)
            var done = 0
            fun step() = progress(++done, total)

            val tmp = File(dest.path + ".tmp")
            dest.parentFile?.mkdirs()
            ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                zip.setLevel(Deflater.BEST_SPEED)
                fun put(key: String, sprite: Sprite) {
                    zip.putNextEntry(ZipEntry(key))
                    val out = DataOutputStream(zip)
                    out.writeInt(sprite.width)
                    out.writeInt(sprite.height)
                    for (p in sprite.argb) out.writeInt(p)
                    out.flush()
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("version"))
                zip.write(VERSION.toString().toByteArray())
                zip.closeEntry()

                romfs.read(IntroSkip.LAYOUT_PATH)?.let { layout ->
                    zip.putNextEntry(ZipEntry(INTRO_ENTRY))
                    zip.write(layout)
                    zip.closeEntry()
                }

                for (style in STYLES) {
                    for (theme in THEMES) for (suffix in listOf("", "_D")) {
                        // Tileset.
                        romfs.read("Model/${style}_Field_$theme$suffix.Nin_NX_NVN.zs")?.let { file ->
                            Bntx.textures(unzs(file)).firstOrNull { it.supported }?.decode()?.let { s ->
                                put("field/$style/$theme$suffix", if (style == "WU") s.halved() else s)
                            }
                        }
                        step()
                        // Background: a picture for the pixel styles, a far-away strip for NSMBU.
                        val bgFile = if (style == "WU") "Model/WU_S_DV_$theme$suffix.Nin_NX_NVN.zs" else "Model/${style}_DV_$theme$suffix.Nin_NX_NVN.zs"
                        romfs.read(bgFile)?.let { file ->
                            val textures = Bntx.textures(unzs(file)).filter { it.supported }
                            val tex = textures.firstOrNull { it.name.endsWith("_00") || it.name.endsWith(".00") } ?: textures.firstOrNull()
                            tex?.decode()?.let { put("bg/$style/$theme$suffix", it) }
                        }
                        step()
                    }

                    // Animated tiles (spikes, conveyors...), one frame each.
                    romfs.read("Pack/${style}_FieldAnime_Normal.pack")?.let { packFile ->
                        val pack = unzs(packFile)
                        for ((name, range) in Sarc.files(pack)) {
                            val short = name.substringAfterLast('/').removePrefix("${style}_Field_anime_").substringBefore("_N.")
                            if (short !in ANIMS) continue
                            val textures = Bntx.textures(unzs(pack.copyOfRange(range.first, range.last + 1)))
                            val tex = textures.firstOrNull { it.name == "wait.0" || it.name == "wait.00" || it.name == "wait_Alb.00" } ?: continue
                            val s = tex.decode()
                            put("anim/$style/$short", if (style == "WU") s.halved() else s)
                        }
                    }
                    step()

                    // Object sprites: one frame per model.
                    romfs.read("Pack/${style}_Model.pack")?.let { packFile ->
                        val pack = unzs(packFile)
                        for ((name, range) in Sarc.files(pack)) {
                            val model = name.substringAfterLast('/').removePrefix("${style}_").substringBefore(".Nin_NX_NVN")
                            if (model !in SpriteRenderer.MODELS) continue
                            val textures = Bntx.textures(unzs(pack.copyOfRange(range.first, range.last + 1)))
                            val tex = pickFrame(textures, emptyList()) ?: continue
                            val s = tex.decode().trimmed() ?: continue
                            put("obj/$style/$model", if (style == "WU") s.halved() else s)
                        }
                    }
                    step()
                }
            }
            if (dest.exists() && !dest.delete()) throw IOException("Couldn't replace the old graphics file")
            if (!tmp.renameTo(dest)) throw IOException("Couldn't save the graphics file")
        }

        /**
         * Adds the boot-scene [layout] to graphics imported by an older version, which didn't keep it.
         * [file] must not be open.
         */
        fun addIntroLayout(file: File, layout: ByteArray) {
            IntroSkip.patch(layout) // Throws if it isn't the right file.
            val tmp = File(file.path + ".tmp")
            ZipFile(file).use { src ->
                ZipOutputStream(tmp.outputStream().buffered()).use { out ->
                    out.setLevel(Deflater.BEST_SPEED)
                    for (entry in src.entries()) {
                        if (entry.name == INTRO_ENTRY) continue
                        out.putNextEntry(ZipEntry(entry.name))
                        src.getInputStream(entry).use { it.copyTo(out) }
                        out.closeEntry()
                    }
                    out.putNextEntry(ZipEntry(INTRO_ENTRY))
                    out.write(layout)
                    out.closeEntry()
                }
            }
            if (!file.delete()) throw IOException("Couldn't replace the old graphics file")
            if (!tmp.renameTo(file)) throw IOException("Couldn't save the graphics file")
        }

        /** Suggested name for a copy of the graphics saved to move them to another device. */
        const val EXPORT_NAME = "smm2-game-graphics.zip"

        /**
         * Installs a graphics file saved by another copy of the app (the PC app's "Save for phone…")
         * as [dest]. Throws if [input] isn't one, or is from a different version.
         */
        fun install(input: InputStream, dest: File) {
            val tmp = File(dest.path + ".tmp")
            dest.parentFile?.mkdirs()
            tmp.outputStream().use { input.copyTo(it) }
            val check = open(tmp)
            if (check == null) {
                tmp.delete()
                throw IOException(
                    "That isn't a game graphics file from this version of the app. Save it again with " +
                        "\"Save for phone…\" in the latest PC app."
                )
            }
            check.close()
            if (dest.exists() && !dest.delete()) throw IOException("Couldn't replace the old graphics file")
            if (!tmp.renameTo(dest)) throw IOException("Couldn't save the graphics file")
        }

        /** The texture showing the object in its usual state: the preferred animation's first frame. */
        private fun pickFrame(textures: List<Texture>, preferred: List<String>): Texture? {
            // NSMBU sprites come with normal maps etc.; only the colour ("Alb") textures are pictures.
            val pictures = textures.filter { it.supported && (it.format ushr 8 != 0x1D) && !it.name.contains("_Nrm") && !it.name.contains("_Spm") && !it.name.contains("_Msk") && !it.name.contains("_Emm") }
            fun frameOf(anim: String) = pictures
                .filter { it.name.substringBefore('.').removeSuffix("_Alb") == anim }
                .minByOrNull { it.name }
            for (anim in preferred + listOf("wait", "walk", "fly", "swim_wait", "search", "body")) frameOf(anim)?.let { return it }
            return pictures.firstOrNull { !it.name.startsWith("damage") && !it.name.startsWith("dead") } ?: pictures.firstOrNull()
        }
    }
}
