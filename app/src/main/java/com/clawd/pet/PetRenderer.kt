package com.clawd.pet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

data class FrameKey(
    val eyes: String,
    val look: Int,
    val arms: String,
    val legs: String,
    val squash: Int,
    val blush: Boolean,
    val mouth: String?
)

object PetRenderer {

    const val GRID_W = 18
    const val GRID_H = 13

    val PALETTES = listOf(
        Triple("Claude", 0xFFD97757.toInt(), 0xFF1A1A1A.toInt()),
        Triple("Мятный", 0xFF4FBF98.toInt(), 0xFF12241D.toInt()),
        Triple("Лавандовый", 0xFF9B8AEE.toInt(), 0xFF1B1631.toInt()),
        Triple("Небесный", 0xFF4FA8E8.toInt(), 0xFF0E1C29.toInt()),
        Triple("Розовый", 0xFFEE85AE.toInt(), 0xFF2A1220.toInt()),
        Triple("Графит", 0xFF5E6670.toInt(), 0xFFF2F2F2.toInt())
    )

    private val PARTICLE_COLORS = mapOf(
        "heart" to 0xFFFF5C7A.toInt(),
        "zzz" to 0xFF8FA3BF.toInt(),
        "spark" to 0xFFFFC94D.toInt(),
        "note" to 0xFF6FB8FF.toInt()
    )

    private val POOP_COLORS = mapOf(
        'X' to 0xFF8A5A33.toInt(),
        'o' to 0xFFB27D4E.toInt(),
        'w' to 0xFFFFFFFF.toInt(),
        'k' to 0xFF1A1A1A.toInt()
    )

    private val PATTERNS = mapOf(
        "heart" to arrayOf(".XX.XX.", "XXXXXXX", "XXXXXXX", ".XXXXX.", "..XXX..", "...X..."),
        "zzz" to arrayOf("XXXXX", "...X.", "..X..", ".X...", "XXXXX"),
        "spark" to arrayOf("..X..", "..X..", "XX.XX", "..X..", "..X.."),
        "note" to arrayOf("..XXXXX", "..X...X", "..X...X", "..X...X", "XXX.XXX", "XXX.XXX"),
        "poop" to arrayOf(
            "....X....",
            "...XXo...",
            "..XXXXX..",
            ".XXXXXXo.",
            ".XwkXwkX.",
            "XXXXXXXXo",
            "XXXXXXXXX"
        )
    )

    private val particleCache = HashMap<String, Bitmap>()

    fun mixColor(a: Int, b: Int, t: Float): Int {
        var out = -0x1000000
        for (shift in intArrayOf(16, 8, 0)) {
            val ca = (a shr shift) and 0xFF
            val cb = (b shr shift) and 0xFF
            out = out or (((ca + ((cb - ca) * t).toInt()) and 0xFF) shl shift)
        }
        return out
    }

    fun particle(kind: String, unit: Int): Bitmap {
        val cacheKey = "$kind:$unit"
        particleCache[cacheKey]?.let { return it }
        val rows = PATTERNS[kind]!!
        val colors: Map<Char, Int>
        val s: Int
        if (kind == "poop") {
            colors = POOP_COLORS
            s = maxOf(2, (unit * 0.9f).toInt())
        } else {
            colors = mapOf('X' to PARTICLE_COLORS[kind]!!)
            s = maxOf(2, (unit * 0.75f).toInt())
        }
        val bmp = Bitmap.createBitmap(rows[0].length * s, rows.size * s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paints = HashMap<Char, Paint>()
        for ((ch, color) in colors) {
            val p = Paint()
            p.color = color
            paints[ch] = p
        }
        for ((rowIdx, row) in rows.withIndex()) {
            for ((colIdx, ch) in row.withIndex()) {
                paints[ch]?.let { p ->
                    canvas.drawRect(
                        (colIdx * s).toFloat(), (rowIdx * s).toFloat(),
                        ((colIdx + 1) * s).toFloat(), ((rowIdx + 1) * s).toFloat(), p
                    )
                }
            }
        }
        particleCache[cacheKey] = bmp
        return bmp
    }

    fun render(key: FrameKey, unit: Int, bodyColor: Int, eyeColor: Int, blushColor: Int): Bitmap {
        val s = unit
        val bmp = Bitmap.createBitmap(GRID_W * s, GRID_H * s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()

        fun px(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
            paint.color = color
            canvas.drawRect(
                (x0 * s).toFloat(), (y0 * s).toFloat(),
                (x1 * s).toFloat(), (y1 * s).toFloat(), paint
            )
        }

        var left = 3
        var right = 15
        var top = 3
        var bottom = 10
        if (key.squash > 0) {
            left = 2; right = 16; top = 5
        } else if (key.squash < 0) {
            left = 4; right = 14; top = 2
        }
        if (key.legs == "tuck") {
            top += 1; bottom += 1
        }

        if (key.legs != "dangle" && key.legs != "tuck") {
            val shadow = 0x40000000.toInt()
            px(left - 1, bottom + 1, right + 1, bottom + 2, shadow)
            px(left, bottom + 2, right, bottom + 3, shadow)
        }

        val heights = when (key.legs) {
            "stand" -> intArrayOf(2, 2, 2, 2)
            "walk1" -> intArrayOf(1, 2, 1, 2)
            "walk2" -> intArrayOf(2, 1, 2, 1)
            "dangle" -> intArrayOf(3, 3, 3, 3)
            "tuck" -> intArrayOf(1, 1, 1, 1)
            else -> intArrayOf(2, 2, 2, 2)
        }
        val cols = intArrayOf(left + 1, left + 3, right - 4, right - 2)
        for (i in cols.indices) {
            px(cols[i], bottom, cols[i] + 1, bottom + heights[i], bodyColor)
        }

        fun arm(side: Int, style: String) {
            if (style == "up") {
                if (side < 0) {
                    px(left - 2, top - 1, left - 1, top + 3, bodyColor)
                    px(left - 1, top + 2, left, top + 3, bodyColor)
                } else {
                    px(right + 1, top - 1, right + 2, top + 3, bodyColor)
                    px(right, top + 2, right + 1, top + 3, bodyColor)
                }
            } else if (style == "tuck") {
                if (side < 0) px(left - 1, top + 3, left, top + 5, bodyColor)
                else px(right, top + 3, right + 1, top + 5, bodyColor)
            } else {
                if (side < 0) px(left - 2, top + 3, left, top + 5, bodyColor)
                else px(right, top + 3, right + 2, top + 5, bodyColor)
            }
        }

        var leftArm = key.arms
        var rightArm = key.arms
        if (key.arms == "wave1") {
            leftArm = "up"; rightArm = "normal"
        } else if (key.arms == "wave2") {
            leftArm = "normal"; rightArm = "up"
        }
        arm(-1, leftArm)
        arm(1, rightArm)

        px(left, top, right, bottom, bodyColor)

        val dark = mixColor(bodyColor, 0xFF000000.toInt(), 0.18f)
        val darker = mixColor(bodyColor, 0xFF000000.toInt(), 0.30f)
        val edge = mixColor(bodyColor, 0xFF000000.toInt(), 0.12f)
        val light = mixColor(bodyColor, 0xFFFFFFFF.toInt(), 0.22f)
        val soft = mixColor(bodyColor, 0xFFFFFFFF.toInt(), 0.10f)
        px(left, bottom - 2, right, bottom, dark)
        px(left, bottom - 1, right, bottom, darker)
        px(right - 1, top, right, bottom, edge)
        px(left + 1, top, left + 5, top + 1, light)
        px(left, top, left + 1, bottom, soft)

        val ey = top + 2
        val eyePositions = arrayOf(
            Pair(-1, left + 3 + key.look),
            Pair(1, right - 4 + key.look)
        )
        for ((side, cx) in eyePositions) {
            when (key.eyes) {
                "blink" -> px(cx, ey + 1, cx + 1, ey + 2, eyeColor)
                "happy" -> {
                    px(cx - 1, ey + 1, cx, ey + 2, eyeColor)
                    px(cx, ey, cx + 1, ey + 1, eyeColor)
                    px(cx + 1, ey + 1, cx + 2, ey + 2, eyeColor)
                }
                "surprised" -> px(cx, ey - 1, cx + 1, ey + 2, eyeColor)
                "dizzy" -> {
                    val offsets = arrayOf(
                        intArrayOf(-1, -1), intArrayOf(1, -1), intArrayOf(0, 0),
                        intArrayOf(-1, 1), intArrayOf(1, 1)
                    )
                    for (d in offsets) {
                        px(cx + d[0], ey + d[1], cx + d[0] + 1, ey + d[1] + 1, eyeColor)
                    }
                }
                "sleep" -> px(cx - 1, ey + 1, cx + 2, ey + 2, eyeColor)
                "angry" -> {
                    px(cx, ey, cx + 1, ey + 2, eyeColor)
                    val brow = if (side < 0) cx - 1 else cx + 1
                    px(brow, ey - 1, brow + 1, ey, eyeColor)
                }
                else -> px(cx, ey, cx + 1, ey + 2, eyeColor)
            }
            if (key.blush) {
                if (side < 0) px(cx - 2, ey + 2, cx, ey + 3, blushColor)
                else px(cx + 1, ey + 2, cx + 3, ey + 3, blushColor)
            }
        }

        val mouth = key.mouth
        if (mouth != null) {
            val mx = (left + right) / 2
            val my = ey + 2
            if (mouth == "open") {
                px(mx - 1, my, mx + 1, maxOf(my + 1, minOf(my + 2, bottom)), eyeColor)
            } else {
                px(mx - 1, my, mx + 1, my + 1, eyeColor)
            }
        }
        return bmp
    }
}
