package io.github.daniel_geron.smm2injector.archive

/**
 * Draws a level's start with the game's own graphics (see [GameGraphics]): the theme's background
 * and tileset, the ground, and each object's sprite. Object ids, flags and tileset layout come from
 * the community's documentation of the SMM2 course format and from checking real levels.
 */
internal object SpriteRenderer {
    private const val TILE = CourseThumbnail.TILE
    private const val WIDTH = CourseThumbnail.WIDTH.toFloat()
    private const val HEIGHT = CourseThumbnail.HEIGHT.toFloat()
    private const val VIEW_TILES = CourseThumbnail.VIEW_TILES

    /** The ground piece for each arrangement of neighbours, for ground the game builds itself (the start area). */
    private fun groundPiece(n: Boolean, e: Boolean, s: Boolean, w: Boolean, nw: Boolean, ne: Boolean, se: Boolean, sw: Boolean): Int {
        val edges = (if (n) 8 else 0) or (if (e) 4 else 0) or (if (s) 2 else 0) or (if (w) 1 else 0)
        return when (edges) {
            0 -> 24
            4 -> 25
            1 -> 27
            5 -> 26
            2 -> 28
            10 -> 29
            8 -> 30
            6 -> if (se) 58 else 34
            3 -> if (sw) 60 else 33
            12 -> if (ne) 64 else 32
            9 -> if (nw) 66 else 31
            7 -> if (se && sw) 59 else if (se) 44 else if (sw) 45 else 36
            14 -> if (ne && se) 61 else if (se) 40 else if (ne) 42 else 38
            11 -> if (nw && sw) 63 else if (sw) 41 else if (nw) 43 else 37
            13 -> if (ne && nw) 65 else if (ne) 46 else if (nw) 47 else 35
            else -> {
                val diag = (if (nw) 8 else 0) or (if (ne) 4 else 0) or (if (se) 2 else 0) or (if (sw) 1 else 0)
                intArrayOf(39, 49, 48, 52, 50, 57, 54, 70, 51, 55, 56, 69, 53, 68, 67, 62)[diag]
            }
        }
    }

    /** Draws the level with the game's graphics; false if they don't cover its style (3D World). */
    fun draw(c: ThumbCanvas, course: CourseThumbnail.Course, g: GameGraphics): Boolean {
        val style = course.style
        if (style !in GameGraphics.STYLES) return false
        val field = g.field(style, course.theme, course.night) ?: return false
        val ppt = GameGraphics.pixelsPerTile(style)
        val bottom = (course.startY - 2).coerceAtLeast(0)
        fun sx(tx: Float) = tx * TILE
        fun sy(ty: Float) = HEIGHT - (ty - bottom) * TILE
        fun visible(x: Float, y: Float, w: Float, h: Float) =
            x + w > -1 && x < VIEW_TILES + 1 && y + h > bottom - 1 && y < bottom + HEIGHT / TILE + 1

        fun cell(col: Int, row: Int, tx: Float, ty: Float, flipH: Boolean = false, flipV: Boolean = false) {
            if (col < 0 || row < 0 || (col + 1) * ppt > field.width || (row + 1) * ppt > field.height) return
            // Drawn a hair larger so neighbouring tiles don't show seams once scaled.
            c.drawSprite(field, col * ppt, row * ppt, ppt, ppt, sx(tx) - 0.3f, sy(ty + 1) - 0.3f, TILE + 0.6f, TILE + 0.6f, flipH, flipV)
        }

        fun sprite(s: Sprite, left: Float, bot: Float, w: Float, scale: Float, flipH: Boolean = false) {
            val pxScale = TILE / ppt * scale
            val dw = s.width * pxScale
            val dh = s.height * pxScale
            c.drawSprite(s, 0, 0, s.width, s.height, sx(left + w / 2) - dw / 2, sy(bot) - dh, dw, dh, flipH, false)
        }

        // Background.
        val bg = g.background(style, course.theme, course.night)
        c.fillRect(0f, 0f, WIDTH, HEIGHT, bg?.argb?.get(0)?.or(0xFF000000.toInt()) ?: CourseThumbnail.skyColor(course.theme))
        if (bg != null) {
            if (style == "WU") {
                // A far-away strip: stretch it over the screen's height.
                val h = HEIGHT
                val w = bg.width * h / bg.height
                c.drawSprite(bg, 0, 0, bg.width, bg.height, 0f, 0f, w, h, false, false)
            } else {
                // One texel per game pixel, its bottom 2 tiles under the level's floor and its
                // left 8 tiles in (measured against the game's own thumbnails); sky colour above it.
                val scale = TILE / 16
                val w = bg.width * scale
                val h = bg.height * scale
                val top = sy(-2f) - h
                var x = -128 * scale
                while (x < WIDTH) {
                    c.drawSprite(bg, 0, 0, bg.width, bg.height, x, top, w, h, false, false)
                    x += w
                }
            }
        }

        // Liquid, behind the ground. Castles always have lava and forests water; other themes only when raised.
        if (course.liquidHeight > 0 || course.theme == 2 || course.theme == 9) {
            val top = sy(course.liquidHeight + 0.68f)
            if (top < HEIGHT) {
                val (body, line) = when {
                    course.theme == 2 -> 0xFFD8501A.toInt() to 0xFFFFD040.toInt() // lava
                    course.night -> 0xFF5A2A8A.toInt() to 0xFFD0A0F0.toInt() // poison
                    else -> 0xFF006488.toInt() to 0xFFD0FFFF.toInt() // water
                }
                c.fillRect(0f, top, WIDTH, HEIGHT - top, body)
                c.fillRect(0f, top, WIDTH, 1.5f, 0xFF081018.toInt())
                c.fillRect(0f, top + 1.5f, WIDTH, 2.5f, line)
            }
        }

        // Ground: the stored tiles, plus the start area the game adds (7 tiles wide, startY tall).
        val ground = HashMap<Long, Int>()
        fun key(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xFFFFFFFFL)
        for (i in 0 until course.groundCount) ground[key(course.groundX(i), course.groundY(i))] = course.groundId(i)
        val start = ArrayList<Pair<Int, Int>>()
        for (x in 0 until 7) for (y in 0 until course.startY) if (key(x, y) !in ground) start += x to y
        for ((x, y) in start) ground[key(x, y)] = -1
        fun solid(x: Int, y: Int) = y < 0 || key(x, y) in ground || x < 0 && y < course.startY
        for ((k, id) in ground) {
            val x = (k shr 32).toInt()
            val y = k.toInt()
            if (!visible(x.toFloat(), y.toFloat(), 1f, 1f)) continue
            val piece = if (id >= 0) id else groundPiece(
                solid(x, y + 1), solid(x + 1, y), solid(x, y - 1), solid(x - 1, y),
                solid(x - 1, y + 1), solid(x + 1, y + 1), solid(x + 1, y - 1), solid(x - 1, y - 1),
            )
            val index = 184 + piece
            cell(index % 16, index / 16, x.toFloat(), y.toFloat())
        }

        // Objects, back to front.
        val interiorColor = field.argb[(15 * ppt + ppt / 2) * field.width + (6 * ppt + ppt / 2)] // ground piece 62
        val order = listOf(Layer.TERRAIN, Layer.PIPE, Layer.BLOCK, Layer.ITEM, Layer.ENEMY)
        for (layer in order) {
            for (i in 0 until course.objectCount) {
                val id = course.objectId(i)
                if (layerOf(id) != layer) continue
                val w = course.objectW(i)
                val h = course.objectH(i)
                val flag = course.objectFlag(i)
                // Objects sit on tile centres; even-sized ones are centred between tiles.
                val rx = course.objectRawX(i)
                val ry = course.objectRawY(i)
                val left = if (rx % 160 == 0) rx / 160f - w / 2f else Math.floorDiv(rx, 160).toFloat()
                val bot = if (ry % 160 == 0) ry / 160f - h / 2f else Math.floorDiv(ry, 160).toFloat()
                if (!visible(left, bot, w.toFloat(), h.toFloat())) continue
                val big = flag and 0x4000 != 0
                when (id) {
                    9 -> { // pipe
                        val dir = (flag shr 5) and 3
                        when (dir) {
                            2, 3 -> for (k in 0 until h) {
                                val up = dir == 2
                                val ty = if (up) bot + k else bot - k
                                val lip = k == h - 1
                                cell(14, if (lip) 0 else 1, left, ty, false, !up)
                                cell(15, if (lip) 0 else 1, left + 1, ty, false, !up)
                            }
                            else -> for (k in 0 until h) {
                                val right = dir == 0
                                val tx = if (right) left + k else left - k
                                val lip = k == h - 1
                                cell(if (lip) 11 else 12, 0, tx, bot + 1, right, false)
                                cell(if (lip) 11 else 12, 1, tx, bot, right, false)
                            }
                        }
                    }
                    16 -> { // semisolid platform, three looks
                        val v = ((flag shr 18) and 3).coerceAtMost(2)
                        for (row in 0 until h) for (col in 0 until w) {
                            val atlasRow = when {
                                row == h - 1 -> 3
                                row == 0 -> 6
                                else -> 4 + (row % 2)
                            }
                            val atlasCol = 7 + 3 * v + when (col) {
                                0 -> 0
                                w - 1 -> 2
                                else -> 1
                            }
                            cell(atlasCol, atlasRow, left + col, bot + row)
                        }
                    }
                    14 -> { // mushroom platform
                        val v = ((flag shr 18) and 3).coerceAtMost(2)
                        val stemX = left + (w - 1) / 2
                        for (row in 0 until h - 1) cell(6, if (row == h - 2) 1 else 2, stemX, bot + row)
                        for (col in 0 until w) cell(3 + if (col == 0) 0 else if (col == w - 1) 2 else 1, 2 + v, left + col, bot + h - 1)
                    }
                    17 -> for (col in 0 until w) cell(if (col == 0) 0 else if (col == w - 1) 2 else 1, 3, left + col, bot + h - 1)
                    53, 94 -> { // conveyor belts
                        val anim = g.anim(style, "conveyor")
                        if (anim != null) {
                            for (col in 0 until w) {
                                val third = if (col == 0) 0 else if (col == w - 1) 2 else 1
                                c.drawSprite(anim, third * ppt, 0, ppt, ppt.coerceAtMost(anim.height), sx(left + col) - 0.3f, sy(bot + 1) - 0.3f, TILE + 0.6f, TILE + 0.6f, false, false)
                            }
                        } else {
                            CourseThumbnail.drawShape(c, id, sx(left), sy(bot + h), w * TILE, h * TILE)
                        }
                    }
                    87, 88 -> { // slopes, drawn in the ground's colour
                        val rising = groundTop(ground, (left + w).toInt(), course) >= groundTop(ground, left.toInt() - 1, course)
                        val xs = floatArrayOf(sx(left), sx(left + w), if (rising) sx(left + w) else sx(left))
                        val ys = floatArrayOf(sy(bot), sy(bot), sy(bot + h))
                        c.fillPolygon(xs, ys, interiorColor or 0xFF000000.toInt())
                    }
                    else -> {
                        val tile = blockCell(id, flag)
                        val anim = animOf(id)?.let { g.anim(style, it) }
                        val model = modelOf(id, flag, style)?.let { g.obj(style, it) }
                        when {
                            anim != null -> for (col in 0 until w) for (row in 0 until h) {
                                c.drawSprite(anim, 0, 0, ppt.coerceAtMost(anim.width), ppt.coerceAtMost(anim.height), sx(left + col) - 0.3f, sy(bot + row + 1) - 0.3f, TILE + 0.6f, TILE + 0.6f, false, false)
                            }
                            tile != null -> for (col in 0 until w) for (row in 0 until h) cell(tile.first, tile.second, left + col, bot + row)
                            model != null -> sprite(model, left, bot, w.toFloat(), if (big) 2f else 1f)
                            layer != Layer.HIDDEN -> CourseThumbnail.drawShape(c, id, sx(left), sy(bot + h), w * TILE, h * TILE)
                        }
                    }
                }
            }
        }

        // The start sign.
        g.obj(style, "Object_yajirushi")?.let { sprite(it, 2f, course.startY.toFloat(), 1f, 1f) }

        return true
    }

    private fun groundTop(ground: Map<Long, Int>, x: Int, course: CourseThumbnail.Course): Int {
        var top = 0
        for (k in ground.keys) if ((k shr 32).toInt() == x) top = maxOf(top, k.toInt() + 1)
        return if (x in 0 until 7) maxOf(top, course.startY) else top
    }

    /** Every model drawn as a sprite, so the import keeps only these. */
    val MODELS: Set<String> = setOf(
        "Enemy_bombhei",
        "Enemy_bros",
        "Enemy_bros_mega",
        "Enemy_bubble",
        "Enemy_bunbun",
        "Enemy_choropoo",
        "Enemy_dossun",
        "Enemy_fishbone",
        "Enemy_gabonball",
        "Enemy_gesso",
        "Enemy_hanachan",
        "Enemy_iggy",
        "Enemy_jugem",
        "Enemy_jugem_cloud",
        "Enemy_kameck",
        "Enemy_karon",
        "Enemy_killer_houdai",
        "Enemy_killermagnum",
        "Enemy_koopa",
        "Enemy_koopaJr",
        "Enemy_koopaclown",
        "Enemy_koopamecha",
        "Enemy_kuribo",
        "Enemy_kutsu_kuriboA",
        "Enemy_kutsu_kuriboB",
        "Enemy_larry",
        "Enemy_lemmy",
        "Enemy_ludwig",
        "Enemy_met",
        "Enemy_morton",
        "Enemy_netchi",
        "Enemy_nokonokoA",
        "Enemy_nokonokoB",
        "Enemy_packun",
        "Enemy_packunblack",
        "Enemy_packunfire",
        "Enemy_poo",
        "Enemy_pukupukuA",
        "Enemy_pukupukuB",
        "Enemy_roy",
        "Enemy_sambo",
        "Enemy_senkan_houdai",
        "Enemy_teresa",
        "Enemy_togemetA",
        "Enemy_togemetB",
        "Enemy_togezo",
        "Enemy_wanwan",
        "Enemy_wendy",
        "Item_flower",
        "Item_kinoko",
        "Item_kinoko1up",
        "Item_special",
        "Item_star",
        "Object_block_chikuwa",
        "Object_block_pow",
        "Object_block_tuta",
        "Object_burner",
        "Object_coin10",
        "Object_coinrotate_pink",
        "Object_daikonbou",
        "Object_door",
        "Object_firebar",
        "Object_goalpole",
        "Object_icicle",
        "Object_jumpstep",
        "Object_jumpstep2",
        "Object_key",
        "Object_lift_unite",
        "Object_lift_yougan",
        "Object_middle_flag",
        "Object_moon",
        "Object_pswitch",
        "Object_saw",
        "Object_seesaw",
        "Object_stone",
        "Object_sun",
        "Object_swingcrane",
        "Object_tornado",
        "Object_yajirushi",
    )

    private enum class Layer { TERRAIN, PIPE, BLOCK, ITEM, ENEMY, HIDDEN }

    private fun layerOf(id: Int) = when (id) {
        14, 16, 17, 53, 94, 87, 88, 11, 36, 49, 71, 91 -> Layer.TERRAIN
        9 -> Layer.PIPE
        4, 5, 6, 21, 22, 23, 43, 63, 79, 99, 100, 108, 110, 112, 119, 13, 47 -> Layer.BLOCK
        8, 70, 92, 10, 18, 19, 20, 33, 34, 35, 44, 81, 95, 116, 55, 27, 90, 64, 118, 54, 24, 83, 68, 76, 105 -> Layer.ITEM
        29, 59, 66, 67, 89, 101, 109, 69, 26, 37, 38, 93, 107, 84, 85, 7 -> Layer.HIDDEN
        else -> Layer.ENEMY
    }

    /** Tileset cells for the plain blocks. */
    private fun blockCell(id: Int, flag: Int): Pair<Int, Int>? = when (id) {
        4 -> 1 to 0 // brick
        5 -> 2 to 0 // ? block
        6 -> 6 to 0 // hard block
        23 -> 4 to 0 // note block
        22 -> 6 to 6 // cloud
        63 -> 8 to 7 // ice block
        99 -> 2 to 23 // ON/OFF switch
        100 -> if (flag and 0x4 != 0) 3 to 22 else 2 to 21 // dotted-line blocks (red solid, blue outline)
        79 -> 0 to 43 // P block
        8 -> 7 to 0 // coin
        else -> null
    }

    private fun animOf(id: Int) = when (id) {
        43 -> "toge" // spike trap
        else -> null
    }

    /** Model name (without the style prefix) for objects drawn with their sprite. */
    private fun modelOf(id: Int, flag: Int, style: String): String? = when (id) {
        0 -> "Enemy_kuribo"
        1 -> if (flag and 0x4 != 0) "Enemy_nokonokoB" else "Enemy_nokonokoA"
        2 -> if (flag and 0x4 != 0) "Enemy_packunfire" else "Enemy_packun"
        3 -> if (flag and 0x4000 != 0) "Enemy_bros_mega" else "Enemy_bros"
        10 -> if (flag and 0x4 != 0) "Object_jumpstep2" else "Object_jumpstep"
        11 -> "Object_lift_unite"
        12 -> "Enemy_dossun"
        13 -> "Enemy_killer_houdai"
        15 -> "Enemy_bombhei"
        18 -> "Object_pswitch"
        19 -> "Object_block_pow"
        20 -> "Item_kinoko"
        21 -> "Object_block_chikuwa"
        24 -> "Object_firebar"
        25 -> "Enemy_togezo"
        27 -> "Object_goalpole"
        28 -> "Enemy_met"
        30 -> "Enemy_jugem"
        31 -> "Enemy_jugem_cloud"
        32 -> "Enemy_killermagnum"
        33 -> "Item_kinoko1up"
        34 -> "Item_flower"
        35 -> "Item_star"
        36 -> "Object_lift_yougan"
        39 -> "Enemy_kameck"
        40 -> if (flag and 0x4 != 0) "Enemy_togemetB" else "Enemy_togemetA"
        41 -> "Enemy_teresa"
        42 -> "Enemy_koopaclown"
        44 -> "Item_kinoko"
        45 -> if (flag and 0x4 != 0) "Enemy_kutsu_kuriboB" else "Enemy_kutsu_kuriboA"
        46 -> "Enemy_karon"
        47 -> "Enemy_senkan_houdai"
        48 -> "Enemy_gesso"
        52 -> "Enemy_hanachan"
        54 -> "Object_burner"
        55 -> "Object_door"
        56 -> if (flag and 0x4 != 0) "Enemy_pukupukuB" else "Enemy_pukupukuA"
        57 -> "Enemy_packunblack"
        58 -> "Enemy_poo"
        60 -> "Enemy_bubble"
        61 -> "Enemy_wanwan"
        62 -> "Enemy_koopa"
        64 -> "Object_block_tuta"
        68 -> "Object_saw"
        70 -> "Object_coin10"
        74 -> "Enemy_gabonball"
        75 -> "Object_stone"
        76 -> "Object_tornado"
        77 -> "Enemy_bunbun"
        78 -> "Enemy_sambo"
        81 -> "Item_special"
        83 -> "Object_daikonbou"
        90 -> "Object_middle_flag"
        91 -> "Object_seesaw"
        92 -> "Object_coinrotate_pink"
        95 -> "Object_key"
        98 -> "Enemy_koopaJr"
        102 -> "Enemy_choropoo"
        103 -> "Enemy_fishbone"
        104 -> if (flag and 0x4 != 0) "Object_moon" else "Object_sun"
        105 -> "Object_swingcrane"
        111 -> "Enemy_koopamecha"
        114 -> "Enemy_netchi"
        118 -> "Object_icicle"
        120 -> "Enemy_lemmy"
        121 -> "Enemy_morton"
        122 -> "Enemy_larry"
        123 -> "Enemy_wendy"
        124 -> "Enemy_iggy"
        125 -> "Enemy_roy"
        126 -> "Enemy_ludwig"
        else -> null
    }
}
