package com.clawd.farm

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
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
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var lastFrame = 0L
    private var frameNow = 0L
    private var dragIdx = -1
    private val history = mutableListOf<FloatArray>()
    private val rainSeeds = List(50) { Triple(Math.random().toFloat(), Math.random().toFloat(), 0.6f + Math.random().toFloat() * 0.9f) }
    private val starSeeds = List(46) { Pair(Math.random(), Math.random()) }
    private val cloudSeeds = List(4) { Triple(Math.random().toFloat(), 0.06f + Math.random().toFloat() * 0.2f, 0.5f + Math.random().toFloat() * 0.6f) }
    private val snowSeeds = List(40) { Triple(Math.random().toFloat(), Math.random().toFloat(), Math.random().toFloat()) }
    private val decorPos = List(9) { Triple(Math.random().toFloat(), Math.random().toFloat(), Math.random().toFloat()) }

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
        if (farm.snow) drawSnow(canvas)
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

    private fun shade(color: Int, k: Float): Int = lerpColor(0xFF0E1020.toInt(), color, k)

    private fun emoji(canvas: Canvas, s: String, x: Float, y: Float, size: Float, alpha: Int = 255) {
        emojiPaint.textSize = size
        emojiPaint.textAlign = Paint.Align.CENTER
        emojiPaint.alpha = alpha
        canvas.drawText(s, x, y, emojiPaint)
    }

    private fun drawSky(canvas: Canvas, farm: FarmDef, day: Float) {
        val k = 0.35f + day * 0.65f
        paint.shader = LinearGradient(
            0f, 0f, 0f, sim.groundTop,
            shade(farm.skyTop, k), shade(farm.skyBot, k), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), sim.groundTop, paint)
        paint.shader = null

        val starAlpha = if (farm.stars) 1f else ((0.45f - day) * 3f).coerceIn(0f, 1f)
        if (starAlpha > 0.05f) {
            for ((i, st) in starSeeds.withIndex()) {
                val tw = 0.5f + 0.5f * sin(frameNow * 0.002f + i)
                paint.color = (((60 + 140 * tw).toInt() * starAlpha).toInt() shl 24) or 0xFFFFFF
                canvas.drawCircle(
                    (st.first * width).toFloat(),
                    (st.second * sim.groundTop * 0.8f).toFloat(), dp(1.4f), paint
                )
            }
        }

        val sunX = width * 0.82f
        val sunY = height * 0.12f
        if (farm.stars) {
            emoji(canvas, "\uD83C\uDF0D", sunX, sunY + dp(20f), dp(56f))
        } else if (day > 0.3f) {
            paint.color = 0x55FFF59D
            canvas.drawCircle(sunX, sunY, dp(40f), paint)
            paint.color = 0xFFFFEB3B.toInt()
            canvas.drawCircle(sunX, sunY, dp(26f), paint)
        } else {
            paint.color = 0xFFE8E4D0.toInt()
            canvas.drawCircle(sunX, sunY, dp(18f), paint)
            paint.color = shade(farm.skyTop, k)
            canvas.drawCircle(sunX + dp(7f), sunY - dp(5f), dp(15f), paint)
        }

        if (!farm.stars) {
            paint.color = if (day > 0.5f) 0xCCFFFFFF.toInt() else 0x66FFFFFF
            for (cl in cloudSeeds) {
                val cx = ((cl.first * width + frameNow * 0.012f * cl.third) % (width + dp(160f))) - dp(80f)
                val cy = cl.second * sim.groundTop * 0.5f + dp(20f)
                canvas.drawCircle(cx, cy, dp(11f), paint)
                canvas.drawCircle(cx + dp(16f), cy - dp(7f), dp(14f), paint)
                canvas.drawCircle(cx + dp(34f), cy, dp(11f), paint)
                canvas.drawRect(cx, cy, cx + dp(34f), cy + dp(11f), paint)
            }
        }
    }

    private fun drawGround(canvas: Canvas, farm: FarmDef, day: Float) {
        val k = 0.35f + day * 0.65f

        for (layer in 0..1) {
            path.reset()
            val base = sim.groundTop - dp(if (layer == 0) 34f else 18f)
            path.moveTo(0f, sim.groundTop + dp(2f))
            var xx = 0f
            while (xx <= width) {
                path.lineTo(xx, base - sin(xx / dp(70f) + layer * 2f) * dp(if (layer == 0) 9f else 6f))
                xx += dp(10f)
            }
            path.lineTo(width.toFloat(), sim.groundTop + dp(2f))
            path.close()
            paint.color = shade(if (layer == 0) farm.hillA else farm.hillB, k)
            canvas.drawPath(path, paint)
        }

        paint.color = shade(farm.ground, k)
        canvas.drawRect(0f, sim.groundTop, width.toFloat(), height.toFloat(), paint)
        var by = sim.groundTop
        var bhh = dp(6f)
        var band = 0
        while (by < height) {
            if (band % 2 == 0) {
                paint.color = 0x14FFFFFF
                canvas.drawRect(0f, by, width.toFloat(), minOf(height.toFloat(), by + bhh), paint)
            }
            by += bhh
            bhh *= 1.13f
            band++
        }

        emoji(canvas, farm.props, width * 0.1f, sim.groundTop - dp(2f), dp(34f))
        emoji(canvas, farm.props, width * 0.88f, sim.groundTop - dp(1f), dp(26f))
        for ((i, d) in decorPos.withIndex()) {
            val dx = d.first * width
            val dy = sim.groundTop + dp(10f) + d.second * (height - sim.groundTop - dp(16f)).coerceAtLeast(dp(4f))
            emoji(canvas, farm.decor[(i * 2 + (d.third * 3).toInt()) % farm.decor.size], dx, dy, dp(12f))
        }
    }

    private fun drawFence(canvas: Canvas, farm: FarmDef) {
        val k = 0.35f + sim.dayness() * 0.65f
        var fx = dp(2f)
        while (fx < width) {
            paint.color = shade(farm.fence, k)
            canvas.drawRoundRect(fx, sim.groundTop - dp(30f), fx + dp(8f), sim.groundTop, dp(3f), dp(3f), paint)
            paint.color = shade(farm.fenceDark, k)
            canvas.drawRect(fx + dp(5f), sim.groundTop - dp(28f), fx + dp(8f), sim.groundTop, paint)
            fx += dp(38f)
        }
        paint.color = shade(farm.fence, k)
        canvas.drawRect(0f, sim.groundTop - dp(24f), width.toFloat(), sim.groundTop - dp(18f), paint)
        canvas.drawRect(0f, sim.groundTop - dp(12f), width.toFloat(), sim.groundTop - dp(6f), paint)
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
            paint.color = 0x33000000
            canvas.drawOval(f.x - dp(9f), sim.groundTop - dp(3f), f.x + dp(9f), sim.groundTop + dp(3f), paint)
            emoji(canvas, if (f.bonus) "\uD83C\uDF6C" else "\uD83C\uDF6A", f.x, f.y + dp(7f), dp(18f))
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

        val hgt = ((sim.groundTop - c.y) / dp(300f)).coerceIn(0f, 1f)
        paint.color = ((0x40 * (1f - hgt * 0.6f)).toInt() shl 24)
        val half = 9 * u * (1f - hgt * 0.35f)
        canvas.drawOval(c.x - half, sim.groundTop - dp(3f), c.x + half, sim.groundTop + dp(3f), paint)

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

        if (c.level >= 8) emoji(canvas, "👑", c.x, c.y - 15 * u, dp(13f))
        if (c.badgeUntil > now) {
            drawBadge(canvas, "ур. ${c.level}", c.x, c.y - 19 * u)
        } else if (c.state == "dizzy") {
            emoji(canvas, "💫", c.x, c.y - 17 * u, dp(15f))
        }
    }

    private fun drawSnow(canvas: Canvas) {
        paint.color = 0xCCFFFFFF.toInt()
        for ((i, f) in snowSeeds.withIndex()) {
            val y = (f.second * height + frameNow * (18f + f.third * 26f)) % height
            val x = ((f.first * width + sin(frameNow * 0.0012f + i) * dp(8f)) + width) % width
            canvas.drawCircle(x, y, dp(1.2f) + dp(1.6f) * f.third, paint)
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
