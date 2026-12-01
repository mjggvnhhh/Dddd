package com.clawd.farm

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class FarmView(
    context: Context,
    val sim: FarmSim,
    val onFarmEvent: (String) -> Unit,
    val onMessage: (String) -> Unit
) : View(context) {

    private val paint = Paint()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastFrame = 0L
    private var frameNow = 0L
    private var dragIdx = -1
    private val history = mutableListOf<FloatArray>()
    private val rainSeeds = List(50) { Triple(Math.random().toFloat(), Math.random().toFloat(), 0.6f + Math.random().toFloat() * 0.9f) }
    private val starSeeds = List(46) { Pair(Math.random(), Math.random()) }
    private val cloudSeeds = List(4) { Triple(Math.random().toFloat(), 0.06f + Math.random().toFloat() * 0.2f, 0.5f + Math.random().toFloat() * 0.6f) }

    private fun dp(v: Float): Float = sim.dp(v)
    private fun u(): Float = sim.unit

    init {
        textPaint.textSize = dp(13f)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        sim.setSize(w, h, resources.displayMetrics.density)
    }

    override fun onDraw(canvas: Canvas) {
        frameNow = System.currentTimeMillis()
        val dt = if (lastFrame == 0L) 0.016 else (frameNow - lastFrame) / 1000.0
        lastFrame = frameNow
        if (sim.worldW != width.toFloat() || sim.worldH != height.toFloat()) {
            sim.setSize(width, height, resources.displayMetrics.density)
        }
        sim.tick(dt, frameNow)
        drainEvents()
        drawWorld(canvas)
        postInvalidateOnAnimation()
    }

    private fun drainEvents() {
        if (sim.events.isNotEmpty()) {
            for (e in sim.events) onFarmEvent(e)
            sim.events.clear()
        }
    }

    private fun drawWorld(canvas: Canvas) {
        val day = sim.dayness()
        val farm = sim.farm()
        drawSky(canvas, farm, day)
        drawGround(canvas, farm, day)
        drawFence(canvas, farm)
        drawPlots(canvas)
        drawFoods(canvas)
        if (sim.moleActive) drawMole(canvas)
        for (c in sim.clawds) drawClawd(canvas, c)
        if (sim.rain) drawRain(canvas)
        drawTexts(canvas)
        if (sim.breedUntil > frameNow) {
            val left = (sim.breedUntil - frameNow) / 1000
            drawBadge(canvas, "Малыш через ${left / 60}:${"%02d".format(left % 60)}", width / 2f, dp(64f))
        }
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    private fun drawSky(canvas: Canvas, farm: FarmDef, day: Float) {
        val nightSky = lerpColor(0xFF0B1026.toInt(), farm.sky, 0.25f)
        val sky = lerpColor(nightSky, farm.sky, day)
        paint.color = sky
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        val starAlpha = (1f - day).coerceIn(0f, 1f)
        if (starAlpha > 0.05f) {
            paint.color = Color.WHITE
            paint.alpha = (starAlpha * 220).toInt()
            for ((i, s) in starSeeds.withIndex()) {
                if (i % 3 == 0 && (frameNow / 700 + i) % 5 == 0L) continue
                canvas.drawRect(
                    (s.first * width).toFloat(), (s.second * height * 0.55f).toFloat(),
                    (s.first * width).toFloat() + dp(2f), (s.second * height * 0.55f).toFloat() + dp(2f), paint
                )
            }
            paint.alpha = 255
        }

        val sunY = height * (0.10f + (1f - day) * 0.2f)
        if (day > 0.25f) {
            paint.color = 0xFFFFD75E.toInt()
            paint.alpha = (day * 255).toInt()
            canvas.drawCircle(width * 0.82f, sunY, dp(22f), paint)
            paint.alpha = 255
        } else {
            paint.color = 0xFFE8E4D0.toInt()
            canvas.drawCircle(width * 0.82f, sunY, dp(18f), paint)
            paint.color = sky
            canvas.drawCircle(width * 0.82f + dp(7f), sunY - dp(5f), dp(15f), paint)
        }

        paint.color = Color.WHITE
        paint.alpha = (90 + day * 90).toInt()
        for ((sx, sy, sc) in cloudSeeds) {
            val cx = ((sx * width + frameNow * 0.012f * sc) % (width + dp(160f))) - dp(80f)
            val cy = sy * height
            canvas.drawRoundRect(cx, cy, cx + dp(70f * sc), cy + dp(20f * sc), dp(10f * sc), dp(10f * sc), paint)
        }
        paint.alpha = 255
    }

    private fun drawGround(canvas: Canvas, farm: FarmDef, day: Float) {
        val dark = lerpColor(0xFF10131F.toInt(), farm.ground, 0.35f + day * 0.65f)
        val ground = lerpColor(0xFF20263B.toInt(), farm.ground, 0.35f + day * 0.65f)
        val accent = lerpColor(0xFF2A3048.toInt(), farm.accent, 0.35f + day * 0.65f)

        paint.color = dark
        canvas.drawCircle(width * 0.18f, sim.groundTop + dp(12f), dp(24f), paint)
        canvas.drawCircle(width * 0.55f, sim.groundTop + dp(12f), dp(18f), paint)
        canvas.drawCircle(width * 0.85f, sim.groundTop + dp(12f), dp(26f), paint)

        paint.color = ground
        canvas.drawRect(0f, sim.groundTop, width.toFloat(), height.toFloat(), paint)

        paint.color = accent
        var x = dp(4f)
        while (x < width) {
            canvas.drawRect(x, sim.groundTop, x + dp(6f), sim.groundTop + dp(4f), paint)
            x += dp(16f)
        }
        if (farm.name == "Луна") {
            paint.color = 0xFF565E78.toInt()
            canvas.drawCircle(width * 0.3f, sim.groundTop + dp(26f), dp(9f), paint)
            canvas.drawCircle(width * 0.7f, sim.groundTop + dp(38f), dp(6f), paint)
        }
    }

    private fun drawFence(canvas: Canvas, farm: FarmDef) {
        val color = if (farm.name == "Луна") 0xFF9AA4C0.toInt() else 0xFFB98A4E.toInt()
        paint.color = color
        var x = dp(8f)
        while (x < width) {
            canvas.drawRect(x, sim.groundTop - dp(26f), x + dp(5f), sim.groundTop, paint)
            x += dp(64f)
        }
        canvas.drawRect(0f, sim.groundTop - dp(22f), width.toFloat(), sim.groundTop - dp(19f), paint)
        canvas.drawRect(0f, sim.groundTop - dp(11f), width.toFloat(), sim.groundTop - dp(8f), paint)
    }

    private fun drawPlots(canvas: Canvas) {
        val pad = dp(10f)
        val size = dp(34f)
        for (i in sim.plots.indices) {
            val r = sim.plotRect(i, pad, size)
            paint.color = 0xFF8A5A33.toInt()
            canvas.drawRect(r[0], r[1], r[2], r[3], paint)
            paint.color = 0xFF6E4525.toInt()
            canvas.drawRect(r[0] + dp(2f), r[1] + dp(2f), r[2] - dp(2f), r[3] - dp(2f), paint)
            when (sim.plots[i][0].toInt()) {
                1 -> {
                    val cx = (r[0] + r[2]) / 2f
                    paint.color = 0xFF5EA838.toInt()
                    canvas.drawRect(cx - dp(2f), r[1] + dp(8f), cx + dp(2f), r[1] + dp(18f), paint)
                    canvas.drawRect(cx - dp(7f), r[1] + dp(6f), cx - dp(3f), r[1] + dp(10f), paint)
                    canvas.drawRect(cx + dp(3f), r[1] + dp(6f), cx + dp(7f), r[1] + dp(10f), paint)
                    val grow = if (sim.rain) FarmSim.GROW_MS / 2 else FarmSim.GROW_MS
                    val progress = ((frameNow - sim.plots[i][1]).toFloat() / grow).coerceIn(0f, 1f)
                    paint.color = 0x99000000.toInt()
                    canvas.drawRect(r[0] + dp(2f), r[3] - dp(5f), r[2] - dp(2f), r[3] - dp(2f), paint)
                    paint.color = 0xFF7ED957.toInt()
                    canvas.drawRect(r[0] + dp(2f), r[3] - dp(5f), r[0] + dp(2f) + (size - dp(4f)) * progress, r[3] - dp(2f), paint)
                }
                2 -> {
                    val cx = (r[0] + r[2]) / 2f
                    paint.color = 0xFFFF8C3A.toInt()
                    canvas.drawRect(cx - dp(3f), r[1] + dp(8f), cx + dp(3f), r[1] + dp(20f), paint)
                    paint.color = 0xFF5EA838.toInt()
                    canvas.drawRect(cx - dp(2f), r[1] + dp(4f), cx + dp(2f), r[1] + dp(9f), paint)
                }
            }
        }
    }

    private fun drawFoods(canvas: Canvas) {
        for (f in sim.foods) {
            paint.color = if (f.bonus) 0xFFFFC94D.toInt() else 0xFFB27D4E.toInt()
            canvas.drawRect(f.x - dp(6f), f.y - dp(6f), f.x + dp(6f), f.y + dp(6f), paint)
            paint.color = if (f.bonus) 0xFFB8860B.toInt() else 0xFF8A5A33.toInt()
            canvas.drawRect(f.x - dp(2f), f.y - dp(2f), f.x + dp(2f), f.y + dp(2f), paint)
        }
    }

    private fun drawMole(canvas: Canvas) {
        val y = sim.groundTop
        paint.color = 0xFF6E4525.toInt()
        canvas.drawCircle(sim.moleX, y + dp(4f), dp(16f), paint)
        paint.color = 0xFF8A8A8A.toInt()
        canvas.drawCircle(sim.moleX, y - dp(10f), dp(11f), paint)
        paint.color = Color.BLACK
        canvas.drawRect(sim.moleX - dp(5f), y - dp(13f), sim.moleX - dp(2f), y - dp(10f), paint)
        canvas.drawRect(sim.moleX + dp(2f), y - dp(13f), sim.moleX + dp(5f), y - dp(10f), paint)
        paint.color = 0xFFFF7BAC.toInt()
        canvas.drawRect(sim.moleX - dp(2f), y - dp(9f), sim.moleX + dp(2f), y - dp(6f), paint)
        drawBadge(canvas, "Крот! +20", sim.moleX, y - dp(34f))
    }

    private fun drawClawd(canvas: Canvas, c: Clawd) {
        val u = u()
        val now = frameNow
        canvas.save()
        if (c.state == "tumble") {
            val angle = ((now - c.stateUntil + 900) / 4f) % 360f
            canvas.rotate(angle, c.x, c.y - 6 * u)
        } else if (c.state == "dizzy") {
            canvas.rotate(sin(now * 0.012f) * 8f, c.x, c.y - 6 * u)
        }
        val bodyColor = sim.BODY_COLORS[c.color % sim.BODY_COLORS.size]
        val eyeColor = 0xFF1A1A1A.toInt()

        val left = c.x - 9 * u
        val top = c.y - 13 * u
        val bodyL = left + 3 * u
        val bodyR = left + 15 * u
        val bodyT = top + 3 * u
        val bodyB = top + 10 * u

        val walking = c.state == "walk"
        val phase = if (walking) ((now / 130) % 2).toInt() else 0
        val legXs = floatArrayOf(bodyL + u, bodyL + 3 * u, bodyR - 4 * u, bodyR - 2 * u)
        for ((li, lx) in legXs.withIndex()) {
            val h = (when {
                !c.onGround -> 3
                walking && (li + phase) % 2 == 0 -> 1
                else -> 2
            }) * u
            paint.color = bodyColor
            canvas.drawRect(lx, bodyB, lx + u, bodyB + h, paint)
        }

        paint.color = bodyColor
        canvas.drawRect(bodyL, bodyT, bodyR, bodyB, paint)

        if (c.level >= 8) {
            paint.color = 0xFFFFC94D.toInt()
            canvas.drawRect(bodyL + 3 * u, bodyT - 2 * u, bodyL + 4 * u, bodyT, paint)
            canvas.drawRect(bodyL + 5 * u, bodyT - 3 * u, bodyL + 6 * u, bodyT, paint)
            canvas.drawRect(bodyL + 7 * u, bodyT - 2 * u, bodyL + 8 * u, bodyT, paint)
        }

        val armsUp = c.state == "cheer" || c.state == "tumble" || !c.onGround
        paint.color = bodyColor
        if (armsUp) {
            canvas.drawRect(bodyL - 2 * u, bodyT - u, bodyL - u, bodyT + 3 * u, paint)
            canvas.drawRect(bodyL - u, bodyT + 2 * u, bodyL, bodyT + 3 * u, paint)
            canvas.drawRect(bodyR + u, bodyT - u, bodyR + 2 * u, bodyT + 3 * u, paint)
            canvas.drawRect(bodyR, bodyT + 2 * u, bodyR + u, bodyT + 3 * u, paint)
        } else if (c.state != "sleep") {
            canvas.drawRect(bodyL - 2 * u, bodyT + 3 * u, bodyL, bodyT + 5 * u, paint)
            canvas.drawRect(bodyR, bodyT + 3 * u, bodyR + 2 * u, bodyT + 5 * u, paint)
        }

        val ey = bodyT + 2 * u
        val look = if (c.face > 0) u else 0f
        val cx1 = bodyL + 3 * u + look
        val cx2 = bodyR - 4 * u + look
        paint.color = eyeColor
        when {
            c.state == "dizzy" -> {
                for (d in listOf(-1f to -1f, 1f to -1f, 0f to 0f, -1f to 1f, 1f to 1f)) {
                    canvas.drawRect(cx1 + d.first * u, ey + d.second * u, cx1 + d.first * u + u, ey + d.second * u + u, paint)
                    canvas.drawRect(cx2 + d.first * u, ey + d.second * u, cx2 + d.first * u + u, ey + d.second * u + u, paint)
                }
            }
            c.state == "eat" || c.state == "cheer" -> {
                canvas.drawRect(cx1 - u, ey + u, cx1, ey + 2 * u, paint)
                canvas.drawRect(cx1, ey, cx1 + u, ey + u, paint)
                canvas.drawRect(cx1 + u, ey + u, cx1 + 2 * u, ey + 2 * u, paint)
                canvas.drawRect(cx2 - u, ey + u, cx2, ey + 2 * u, paint)
                canvas.drawRect(cx2, ey, cx2 + u, ey + u, paint)
                canvas.drawRect(cx2 + u, ey + u, cx2 + 2 * u, ey + 2 * u, paint)
            }
            c.state == "tumble" -> {
                canvas.drawRect(cx1, ey - u, cx1 + u, ey + 2 * u, paint)
                canvas.drawRect(cx2, ey - u, cx2 + u, ey + 2 * u, paint)
            }
            else -> {
                canvas.drawRect(cx1, ey, cx1 + u, ey + 2 * u, paint)
                canvas.drawRect(cx2, ey, cx2 + u, ey + 2 * u, paint)
            }
        }
        if (c.state == "eat") {
            val mx = left + 9 * u
            val my = ey + 2 * u
            canvas.drawRect(mx - u, my, mx + u, my + 2 * u, paint)
        }

        canvas.restore()

        if (c.badgeUntil > now) {
            drawBadge(canvas, "ур. ${c.level}", c.x, c.y - 17 * u)
        } else if (c.state == "dizzy") {
            drawBadge(canvas, "@_@", c.x, c.y - 17 * u)
        }
    }

    private fun drawBadge(canvas: Canvas, text: String, cx: Float, cy: Float) {
        val tw = textPaint.measureText(text)
        paint.color = 0xCC000000.toInt()
        canvas.drawRoundRect(cx - tw / 2 - dp(6f), cy - dp(12f), cx + tw / 2 + dp(6f), cy + dp(6f), dp(5f), dp(5f), paint)
        textPaint.color = Color.WHITE
        canvas.drawText(text, cx - tw / 2, cy + dp(1f), textPaint)
    }

    private fun drawRain(canvas: Canvas) {
        paint.color = 0xAA9EC8F0.toInt()
        for ((sx, sy, sp) in rainSeeds) {
            val x = (sx * width + frameNow * 0.03f) % width
            val y = (sy * height + frameNow * sp) % height
            canvas.drawRect(x, y, x + dp(1.5f), y + dp(14f), paint)
        }
    }

    private fun drawTexts(canvas: Canvas) {
        for (t in sim.texts) {
            val age = (frameNow - t.born) / 1200f
            textPaint.color = 0xFFFFFFFF.toInt()
            textPaint.alpha = ((1f - age) * 255).toInt()
            canvas.drawText(t.text, t.x - textPaint.measureText(t.text) / 2, t.y - age * dp(34f), textPaint)
        }
        textPaint.alpha = 255
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (sim.moleActive && abs(x - sim.moleX) < dp(28f) && y > sim.groundTop - dp(56f)) {
                    sim.tapMole()
                    return true
                }
                val pad = dp(10f)
                val size = dp(34f)
                for (i in sim.plots.indices) {
                    val r = sim.plotRect(i, pad, size)
                    if (x >= r[0] - dp(6f) && x <= r[2] + dp(6f) && y >= r[1] - dp(10f) && y <= r[3] + dp(6f)) {
                        val msg = sim.tapPlot(i, pad, size)
                        if (msg != null) onMessage(msg)
                        return true
                    }
                }
                for (i in sim.clawds.indices.reversed()) {
                    val c = sim.clawds[i]
                    if (abs(x - c.x) < 10 * u() && y > c.y - 14 * u() && y < c.y + 2 * u()) {
                        dragIdx = i
                        sim.dragIdx = i
                        history.clear()
                        history.add(floatArrayOf(frameNow.toFloat(), x, y))
                        c.badgeUntil = frameNow + 1_500
                        return true
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragIdx >= 0) {
                    sim.dragX = x.coerceIn(2 * u(), width - 2 * u())
                    sim.dragY = y.coerceIn(dp(20f), sim.groundTop)
                    history.add(floatArrayOf(frameNow.toFloat(), x, y))
                    while (history.size > 2 && frameNow - history[0][0] > 100) history.removeAt(0)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragIdx >= 0) {
                    val c = sim.clawds[dragIdx]
                    if (history.size >= 2 && frameNow - history.last()[0] < 100) {
                        val a = history.first()
                        val b = history.last()
                        val dt = (b[0] - a[0]) / 1000f
                        if (dt > 0.005f) {
                            val vx = ((b[1] - a[1]) / dt).coerceIn(-dp(3000f), dp(3000f))
                            val vy = ((b[2] - a[2]) / dt).coerceIn(-dp(3000f), dp(3000f))
                            c.vx = vx
                            c.vy = vy
                        }
                    } else {
                        c.vy = -dp(500f)
                    }
                    c.onGround = false
                    dragIdx = -1
                    sim.dragIdx = -1
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
