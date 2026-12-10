package io.github.daniel_geron.smm2injector.archive

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What to put in a slot's Coursebot picture when injecting a level. */
enum class ThumbnailMode(val label: String) {
    /** The level's own thumbnail from MariOver, or a sketch if there's none (archive levels). */
    REAL("Real thumbnail"),
    SKETCH("Level sketch"),
    CARD("Name card"),
    KEEP("Keep old picture"),
}

/** The drawing calls a thumbnail needs, done with Java2D on PC and android.graphics on Android. */
interface ThumbCanvas {
    fun fillRect(x: Float, y: Float, w: Float, h: Float, argb: Int)
    fun fillOval(x: Float, y: Float, w: Float, h: Float, argb: Int)
    fun fillPolygon(xs: FloatArray, ys: FloatArray, argb: Int)
    fun textWidth(text: String, size: Float, bold: Boolean): Float
    /** Draws [text] with its left end at [x] and its baseline at [baseline]. */
    fun drawText(text: String, x: Float, baseline: Float, size: Float, argb: Int, bold: Boolean)
    /** Draws part of [sprite] (source rectangle in its pixels) into the destination rectangle, unsmoothed. */
    fun drawSprite(sprite: Sprite, sx: Int, sy: Int, sw: Int, sh: Int, dx: Float, dy: Float, dw: Float, dh: Float, flipH: Boolean, flipV: Boolean)
}

/**
 * Draws a Coursebot picture for a level without using its real thumbnail (the 2022 archive has
 * none, and users can also pick these instead of the real one): either a card with the level's name or a sketch of the level's start, drawn from the
 * course data with plain shapes, or with the game's own graphics when the user imported them from their RomFS dump ([GameGraphics]).
 *
 * Course layout from the community's SMM2 level format documentation (Toost and MariOver):
 * the header is 0x200 bytes, then the main area, whose objects are 0x20 bytes each from 0x48
 * (positions in tenths of a pixel, centred) and whose ground tiles are 4 bytes each from 0x247A4.
 */
object CourseThumbnail {
    const val WIDTH = 640
    const val HEIGHT = 360

    private const val AREA = 0x200
    private const val OBJECTS = 0x48
    private const val GROUND = 0x247A4
    private const val MAX_OBJECTS = 2600
    private const val MAX_GROUND = 4000

    /** The start view is 24 tiles wide, like the game's camera. */
    internal const val VIEW_TILES = 24f
    internal const val TILE = WIDTH / VIEW_TILES
    private const val VIEW_HEIGHT = HEIGHT / TILE

    class Course(decrypted: ByteArray) {
        private val b = ByteBuffer.wrap(decrypted).order(ByteOrder.LITTLE_ENDIAN)
        private val d = decrypted
        val name: String = String(d, 0xF4, 0x42, Charsets.UTF_16LE).substringBefore('\u0000').trim()
        val style: String = String(d, 0xF1, 2, Charsets.US_ASCII)
        val startY: Int = d[0].toInt() and 0xFF
        val theme: Int = d[AREA].toInt() and 0xFF
        val liquidHeight: Int = d[AREA + 7].toInt() and 0xFF
        val objectCount: Int = b.getInt(AREA + 0x1C).coerceIn(0, MAX_OBJECTS)
        val groundCount: Int = b.getInt(AREA + 0x3C).coerceIn(0, MAX_GROUND)

        fun objectX(i: Int) = b.getInt(AREA + OBJECTS + i * 0x20) / 160f
        fun objectY(i: Int) = b.getInt(AREA + OBJECTS + i * 0x20 + 4) / 160f
        fun objectW(i: Int) = (d[AREA + OBJECTS + i * 0x20 + 10].toInt() and 0xFF).coerceIn(1, 32)
        fun objectH(i: Int) = (d[AREA + OBJECTS + i * 0x20 + 11].toInt() and 0xFF).coerceIn(1, 32)
        fun objectId(i: Int) = b.getShort(AREA + OBJECTS + i * 0x20 + 0x18).toInt()
        fun objectRawX(i: Int) = b.getInt(AREA + OBJECTS + i * 0x20)
        fun objectRawY(i: Int) = b.getInt(AREA + OBJECTS + i * 0x20 + 4)
        fun objectFlag(i: Int) = b.getInt(AREA + OBJECTS + i * 0x20 + 12)
        fun groundId(i: Int) = d[AREA + GROUND + i * 4 + 2].toInt() and 0xFF
        val night: Boolean = d[AREA + 0x18].toInt() and 2 != 0
        fun groundX(i: Int) = d[AREA + GROUND + i * 4].toInt() and 0xFF
        fun groundY(i: Int) = d[AREA + GROUND + i * 4 + 1].toInt() and 0xFF
    }

    private class Theme(val sky: Int, val ground: Int, val groundEdge: Int, val liquid: Int, val text: Int, val label: String)

    private val themes = listOf(
        Theme(0xFF6B8CFF.toInt(), 0xFFC4703A.toInt(), 0xFF7A3E16.toInt(), 0xAA3070E0.toInt(), 0xFFFFFFFF.toInt(), "Overworld"),
        Theme(0xFF141A2E.toInt(), 0xFF4E7AB0.toInt(), 0xFF22406A.toInt(), 0xAA60B030.toInt(), 0xFFFFFFFF.toInt(), "Underground"),
        Theme(0xFF2A2A30.toInt(), 0xFF9C9CA4.toInt(), 0xFF55555E.toInt(), 0xCCE05010.toInt(), 0xFFFFFFFF.toInt(), "Castle"),
        Theme(0xFF8EB4E8.toInt(), 0xFFA8743E.toInt(), 0xFF5E3C1C.toInt(), 0xAA3070E0.toInt(), 0xFFFFFFFF.toInt(), "Airship"),
        Theme(0xFF2050B8.toInt(), 0xFFE0A070.toInt(), 0xFF8A5030.toInt(), 0x00000000, 0xFFFFFFFF.toInt(), "Underwater"),
        Theme(0xFF1E2238.toInt(), 0xFF7A6448.toInt(), 0xFF3E3022.toInt(), 0xAA6040A0.toInt(), 0xFFFFFFFF.toInt(), "Ghost House"),
        Theme(0xFFA8D0F0.toInt(), 0xFFF0F6FF.toInt(), 0xFF8AA8C8.toInt(), 0xAA3070E0.toInt(), 0xFF20304A.toInt(), "Snow"),
        Theme(0xFFF2D48A.toInt(), 0xFFD89A50.toInt(), 0xFF8E5A26.toInt(), 0xAA3070E0.toInt(), 0xFF4A2A10.toInt(), "Desert"),
        Theme(0xFF7CCBF6.toInt(), 0xFFF8F8F8.toInt(), 0xFF9AB8D0.toInt(), 0xAA3070E0.toInt(), 0xFF20304A.toInt(), "Sky"),
        Theme(0xFF2E7A3A.toInt(), 0xFF8A6030.toInt(), 0xFF4A3014.toInt(), 0xAA3070E0.toInt(), 0xFFFFFFFF.toInt(), "Forest"),
    )

    private fun themeOf(course: Course) = themes.getOrElse(course.theme) { themes[0] }
    internal fun skyColor(theme: Int) = themes.getOrElse(theme) { themes[0] }.sky
    internal fun liquidColor(theme: Int) = themes.getOrElse(theme) { themes[0] }.liquid

    /** Draws object [id] as a plain shape, for objects without a sprite. */
    internal fun drawShape(c: ThumbCanvas, id: Int, x: Float, y: Float, w: Float, h: Float) {
        val kind = kindOf(id)
        if (kind != Kind.SLOPE) drawObject(c, kind, id, x, y, w, h)
    }

    private fun styleLabel(style: String) = when (style) {
        "M1" -> "Super Mario Bros."
        "M3" -> "Super Mario Bros. 3"
        "MW" -> "Super Mario World"
        "WU" -> "New Super Mario Bros. U"
        "3W" -> "Super Mario 3D World"
        else -> ""
    }

    // ---------------------------------------------------------------- name card

    fun drawCard(c: ThumbCanvas, course: Course, code: String) {
        val theme = themeOf(course)
        c.fillRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), theme.sky)
        // A strip of ground along the bottom, so the card reads as the level's theme.
        drawGroundRow(c, theme, HEIGHT - TILE * 2, 2)

        val name = course.name.ifEmpty { "Untitled level" }
        val lines = wrap(c, name, 46f, WIDTH - 80f)
        val size = if (lines.size <= 2) 46f else 34f
        val shown = if (lines.size <= 2) lines else wrap(c, name, size, WIDTH - 80f).take(3)
        val lineHeight = size * 1.25f
        var y = 150f - (shown.size - 1) * lineHeight / 2
        for (line in shown) {
            val fitted = fit(c, line, size, WIDTH - 60f)
            val w = c.textWidth(line, fitted, true)
            shadowText(c, line, (WIDTH - w) / 2, y, fitted, theme.text, true)
            y += lineHeight
        }
        val codeSize = 30f
        val codeW = c.textWidth(code, codeSize, true)
        shadowText(c, code, (WIDTH - codeW) / 2, y + 22f, codeSize, theme.text, true)
        val label = listOf(styleLabel(course.style), theme.label).filter { it.isNotEmpty() }.joinToString(" · ")
        val labelW = c.textWidth(label, 20f, false)
        shadowText(c, label, (WIDTH - labelW) / 2, 48f, 20f, theme.text, false)
    }

    private fun shadowText(c: ThumbCanvas, text: String, x: Float, y: Float, size: Float, argb: Int, bold: Boolean) {
        val shadow = if (argb == 0xFFFFFFFF.toInt()) 0x99000000.toInt() else 0x66FFFFFF
        c.drawText(text, x + 2, y + 2, size, shadow, bold)
        c.drawText(text, x, y, size, argb, bold)
    }

    /** Splits [text] into lines that fit [width]; text without spaces (e.g. Japanese) breaks anywhere. */
    private fun wrap(c: ThumbCanvas, text: String, size: Float, width: Float): List<String> {
        val words = if (' ' in text) text.split(' ').filter { it.isNotEmpty() } else text.map { it.toString() }
        val sep = if (' ' in text) " " else ""
        val lines = mutableListOf<String>()
        var line = ""
        for (word in words) {
            val candidate = if (line.isEmpty()) word else line + sep + word
            if (line.isNotEmpty() && c.textWidth(candidate, size, true) > width) {
                lines += line
                line = word
            } else {
                line = candidate
            }
        }
        if (line.isNotEmpty()) lines += line
        return lines
    }

    private fun fit(c: ThumbCanvas, text: String, size: Float, width: Float): Float {
        val w = c.textWidth(text, size, true)
        return if (w <= width) size else size * width / w
    }

    // ---------------------------------------------------------------- level sketch

    /** Draws the level's start: with the game's own graphics if [graphics] has its style, otherwise with shapes. */
    fun drawSketch(c: ThumbCanvas, course: Course, graphics: GameGraphics? = null) {
        if (graphics != null && runCatching { SpriteRenderer.draw(c, course, graphics) }.getOrDefault(false)) return
        val theme = themeOf(course)
        c.fillRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), theme.sky)
        // Keep the start's ground near the bottom, like the game's camera.
        val bottom = (course.startY - 2).coerceAtLeast(0).toFloat()
        fun sx(tx: Float) = tx * TILE
        fun sy(ty: Float) = HEIGHT - (ty - bottom) * TILE
        fun visible(x: Float, y: Float, w: Float, h: Float) =
            x + w > 0 && x < VIEW_TILES && y + h > bottom && y < bottom + VIEW_HEIGHT

        // Ground: the start area is built in (7 tiles wide, startY tall); the rest is stored per tile.
        for (x in 0 until 7) for (y in 0 until course.startY) groundTile(c, theme, sx(x.toFloat()), sy(y + 1f))
        for (i in 0 until course.groundCount) {
            val x = course.groundX(i)
            val y = course.groundY(i)
            if (visible(x.toFloat(), y.toFloat(), 1f, 1f)) groundTile(c, theme, sx(x.toFloat()), sy(y + 1f))
        }

        // Objects, drawn in layers so items and enemies stay on top of blocks.
        val order = listOf(Kind.SLOPE, Kind.PIPE, Kind.PLATFORM, Kind.BLOCK, Kind.OTHER, Kind.COIN, Kind.ITEM, Kind.ENEMY, Kind.GOAL)
        for (kind in order) {
            for (i in 0 until course.objectCount) {
                val k = kindOf(course.objectId(i))
                if (k != kind) continue
                val w = course.objectW(i).toFloat()
                val h = course.objectH(i).toFloat()
                val left = course.objectX(i) - w / 2
                val bot = course.objectY(i) - h / 2
                if (!visible(left, bot, w, h)) continue
                if (k == Kind.SLOPE) {
                    // Slopes rise towards the side whose ground is higher.
                    val rising = groundTop(course, (left + w).toInt()) >= groundTop(course, left.toInt() - 1)
                    val xs = floatArrayOf(sx(left), sx(left + w), if (rising) sx(left + w) else sx(left))
                    val ys = floatArrayOf(sy(bot), sy(bot), sy(bot + h))
                    c.fillPolygon(xs, ys, theme.groundEdge)
                    continue
                }
                drawObject(c, k, course.objectId(i), sx(left), sy(bot + h), w * TILE, h * TILE)
            }
        }

        if (course.liquidHeight > 0 && theme.liquid != 0) {
            val top = sy(course.liquidHeight.toFloat())
            if (top < HEIGHT) c.fillRect(0f, top, WIDTH.toFloat(), HEIGHT - top, theme.liquid)
        }

        // The player at the start.
        val px = sx(2.5f) + TILE * 0.1f
        val py = sy(course.startY.toFloat())
        c.fillRect(px, py - TILE * 1.4f, TILE * 0.8f, TILE * 0.5f, 0xFFE02020.toInt())
        c.fillRect(px + TILE * 0.1f, py - TILE * 0.9f, TILE * 0.6f, TILE * 0.4f, 0xFFF8C090.toInt())
        c.fillRect(px, py - TILE * 0.5f, TILE * 0.8f, TILE * 0.5f, 0xFF2048C8.toInt())
    }

    /** The height of the ground in column [x], or 0 if there's none. */
    private fun groundTop(course: Course, x: Int): Int {
        var top = if (x in 0 until 7) course.startY else 0
        for (i in 0 until course.groundCount) if (course.groundX(i) == x) top = maxOf(top, course.groundY(i) + 1)
        return top
    }

    private fun groundTile(c: ThumbCanvas, theme: Theme, x: Float, top: Float) {
        c.fillRect(x, top, TILE, TILE, theme.groundEdge)
        c.fillRect(x + 1.5f, top + 1.5f, TILE - 3f, TILE - 3f, theme.ground)
    }

    private fun drawGroundRow(c: ThumbCanvas, theme: Theme, top: Float, rows: Int) {
        for (r in 0 until rows) for (x in 0 until VIEW_TILES.toInt()) groundTile(c, theme, x * TILE, top + r * TILE)
    }

    private enum class Kind { SLOPE, BLOCK, PIPE, PLATFORM, COIN, ITEM, ENEMY, GOAL, OTHER, NONE }

    // Object ids follow the community's list of SMM2 object ids.
    private val blocks = setOf(4, 5, 6, 21, 22, 23, 37, 43, 63, 79, 85, 99, 100, 108, 110, 112, 119, 127, 128, 131)
    private val platforms = setOf(11, 14, 16, 17, 36, 49, 53, 71, 80, 91, 94, 132)
    private val coins = setOf(8, 70, 92)
    private val items = setOf(10, 18, 19, 20, 33, 34, 35, 44, 81, 95, 116, 129, 130)
    private val enemies = setOf(
        0, 1, 2, 3, 12, 15, 25, 28, 30, 32, 39, 40, 41, 45, 46, 48, 51, 52, 56, 57, 58, 60, 61, 62, 65, 72,
        74, 77, 78, 86, 96, 98, 102, 103, 104, 107, 111, 114, 117, 120, 121, 122, 123, 124, 125, 126,
    )
    private val hidden = setOf(59, 64, 66, 67, 89, 101, 109, 29)

    private fun kindOf(id: Int) = when (id) {
        in hidden -> Kind.NONE
        9 -> Kind.PIPE
        87, 88 -> Kind.SLOPE
        27, 90 -> Kind.GOAL
        in blocks -> Kind.BLOCK
        in platforms -> Kind.PLATFORM
        in coins -> Kind.COIN
        in items -> Kind.ITEM
        in enemies -> Kind.ENEMY
        else -> Kind.OTHER
    }

    private fun blockColor(id: Int) = when (id) {
        4 -> 0xFFB85A24.toInt() // brick
        5, 119 -> 0xFFF4B020.toInt() // ? and ! blocks
        6, 37 -> 0xFF8E6A48.toInt() // hard block
        23 -> 0xFFF4F4F4.toInt() // note block
        22 -> 0xFFFFFFFF.toInt() // cloud
        63 -> 0xFFA8E4FF.toInt() // ice
        99, 131 -> 0xFFE03030.toInt() // ON/OFF, red POW box
        100 -> 0xFF3060E0.toInt() // dotted-line block
        21 -> 0xFFE8B040.toInt() // donut block
        43, 110 -> 0xFFB0B0B8.toInt() // spikes
        112 -> 0xFFB07840.toInt() // crate
        else -> 0xFFC89060.toInt()
    }

    private fun drawObject(c: ThumbCanvas, kind: Kind, id: Int, x: Float, y: Float, w: Float, h: Float) {
        when (kind) {
            Kind.BLOCK -> {
                val cols = (w / TILE).toInt().coerceAtLeast(1)
                val rows = (h / TILE).toInt().coerceAtLeast(1)
                for (i in 0 until cols) for (j in 0 until rows) {
                    val bx = x + i * TILE
                    val by = y + j * TILE
                    c.fillRect(bx + 1, by + 1, TILE - 2, TILE - 2, 0xFF3A2A1A.toInt())
                    c.fillRect(bx + 2.5f, by + 2.5f, TILE - 5, TILE - 5, blockColor(id))
                }
            }
            Kind.PIPE -> {
                c.fillRect(x, y, w, h, 0xFF1E6A1E.toInt())
                c.fillRect(x + 3, y + 3, w - 6, h - 6, 0xFF38B838.toInt())
            }
            Kind.PLATFORM -> {
                val color = when (id) {
                    11, 36 -> 0xFFD0D0D0.toInt()
                    14 -> 0xFFE04848.toInt()
                    17, 49 -> 0xFFB07038.toInt()
                    53, 94 -> 0xFF606068.toInt()
                    else -> 0xFFE8C070.toInt()
                }
                val thickness = if (id == 16 || id == 14) h.coerceAtMost(TILE) else h
                c.fillRect(x, y, w, thickness, 0xFF3A2A1A.toInt())
                c.fillRect(x + 2, y + 2, w - 4, thickness - 4, color)
            }
            Kind.COIN -> {
                val s = minOf(w, h) * 0.7f
                c.fillOval(x + (w - s) / 2, y + (h - s) / 2, s, s, 0xFF8A6000.toInt())
                c.fillOval(x + (w - s) / 2 + 2, y + (h - s) / 2 + 2, s - 4, s - 4, if (id == 92) 0xFFE84040.toInt() else 0xFFFFD020.toInt())
            }
            Kind.ITEM -> {
                val color = when (id) {
                    20, 44 -> 0xFFE83838.toInt()
                    33 -> 0xFF38C038.toInt()
                    34 -> 0xFFF08020.toInt()
                    35 -> 0xFFFFE030.toInt()
                    95 -> 0xFFF0C020.toInt()
                    10 -> 0xFFD04040.toInt()
                    else -> 0xFF4080F0.toInt()
                }
                c.fillRect(x + w * 0.15f, y + h * 0.15f, w * 0.7f, h * 0.7f, 0xFF202020.toInt())
                c.fillRect(x + w * 0.15f + 2, y + h * 0.15f + 2, w * 0.7f - 4, h * 0.7f - 4, color)
            }
            Kind.ENEMY -> {
                c.fillOval(x + w * 0.08f, y + h * 0.12f, w * 0.84f, h * 0.88f, 0xFF301010.toInt())
                c.fillOval(x + w * 0.08f + 2, y + h * 0.12f + 2, w * 0.84f - 4, h * 0.88f - 4, 0xFFC83C28.toInt())
                val eye = minOf(w, h) * 0.16f
                c.fillOval(x + w * 0.3f, y + h * 0.35f, eye, eye * 1.3f, 0xFFFFFFFF.toInt())
                c.fillOval(x + w * 0.7f - eye, y + h * 0.35f, eye, eye * 1.3f, 0xFFFFFFFF.toInt())
            }
            Kind.GOAL -> {
                val poleX = x + w / 2 - 2
                c.fillRect(poleX, y, 4f, h, 0xFF404040.toInt())
                c.fillPolygon(
                    floatArrayOf(poleX, poleX, poleX - TILE),
                    floatArrayOf(y + 4, y + 4 + TILE * 0.8f, y + 4 + TILE * 0.4f),
                    if (id == 90) 0xFFE03030.toInt() else 0xFF30B030.toInt(),
                )
            }
            Kind.OTHER -> {
                val color = when (id) {
                    55 -> 0xFFB06A30.toInt() // door
                    97 -> 0xFF9050C0.toInt() // warp box
                    else -> 0xFF707080.toInt()
                }
                c.fillRect(x + 2, y + 2, w - 4, h - 4, 0xFF303038.toInt())
                c.fillRect(x + 4, y + 4, w - 8, h - 8, color)
            }
            Kind.SLOPE, Kind.NONE -> Unit
        }
    }
}
