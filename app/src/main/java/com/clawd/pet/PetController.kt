package com.clawd.pet

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class PetController(private val service: PetService, private val prefs: SharedPreferences) {

    companion object {
        const val TAG = "Clawd"
        const val EARTH_G = 9.81f
        const val SHAKE_JERK = 14f
        const val SHAKE_HITS = 4
        const val SHAKE_WINDOW = 0.9
        const val TILT_DEAD = 0.22f
        const val PEEK_AFTER = 45.0
        const val PEEK_HIDDEN_UNITS = 3
        const val PEEK_OUT_UNITS = 7
        const val MAX_PARTICLES = 14
        const val MAX_POOPS = 3
        const val MAX_FRAME_CACHE = 48
    }

    private val handler = Handler(Looper.getMainLooper())
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val audio = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val density = service.resources.displayMetrics.density
    private val rnd = Random()
    private val tickRunnable = Runnable { tick() }

    private val SIZE_DP = floatArrayOf(3f, 4f, 5f)
    private val SLEEP_SECONDS = intArrayOf(60, 180, 600, 0)

    private var unit = 4
    private var petW = 72
    private var petH = 52

    private var petView: ImageView? = null
    private var petParams: WindowManager.LayoutParams? = null
    private var fxRoot: FrameLayout? = null
    private var bubble: TextView? = null
    private val particles = ArrayList<ImageView>()
    private val poops = ArrayList<ImageView>()
    private val frames = HashMap<FrameKey, Bitmap>()
    private var frameKey: FrameKey? = null

    private var running = false
    private var removed = false

    private var cfgSize = 1
    private var cfgColor = 0
    private var cfgGravity = false
    private var cfgWander = true
    private var cfgPhrases = true
    private var cfgSleep = 1
    private var cfgHaptics = true
    private var cfgDance = true
    private var cfgShake = true
    private var cfgPoop = true

    private var state = "idle"
    private var x = 0f
    private var y = 0f
    private var vx = 0f
    private var vy = 0f
    private var posReady = false
    private var lastTick = 0.0
    private var lastInteraction = 0.0
    private var nextAction = 0.0
    private var nextBlink = 0.0
    private var blinkUntil = 0.0
    private var look = 0
    private var expr: String? = null
    private var exprUntil = 0.0
    private var squashUntil = 0.0
    private var waveUntil = 0.0
    private var hopActive = false
    private var hopOff = 0f
    private var hopVy = 0f
    private var walkTarget = 0f
    private var walkIn = false
    private var lastTap = 0.0
    private val recentTaps = ArrayList<Double>()
    private var nextHeart = 0.0
    private var nextZ = 0.0
    private var bubbleVisible = false
    private var bubbleFadeIn = false
    private var bubbleUntil = 0.0
    private var bubbleGen = 0
    private var lastPhrase: String? = null
    private var boundsCache: FloatArray? = null
    private var boundsTime = 0.0
    private var rotation = 0
    private var greetPending = false
    private var media: String? = null
    private var mediaCheck = 0.0
    private var nextNote = 0.0
    private var accelPrev: FloatArray? = null
    private val shakeHits = ArrayList<Double>()
    private var shakePending = 0f
    private var shakeDizzy = false
    private var tilt = 0f
    private var slideV = 0f
    private var nextSlideSay = 0.0
    private var hangStart = 0.0
    private var hangUntil = 0.0
    private var peekSide = 0
    private var peekPending = 0
    private var peekPhase = "hide"
    private var peekPhaseUntil = 0.0
    private var peekEnd = 0.0
    private var peekMoving = false
    private var nextPoop = 0.0
    private var nextPeek = 0.0
    private var nextMsgReact = 0.0
    private var nextSentReact = 0.0
    private var nextFarmReact = 0.0

    private var touch: TouchState? = null
    private var sensorManager: SensorManager? = null
    private var sensorListener: SensorEventListener? = null

    private class Sample(val t: Long, val sx: Float, val sy: Float)

    private class TouchState {
        var t0 = 0.0
        var x0 = 0f
        var y0 = 0f
        var ox = 0f
        var oy = 0f
        var anchor = 0f
        var dir = 0
        var vx = 0f
        val hist = ArrayList<Sample>()
    }

    private fun now(): Double = SystemClock.elapsedRealtime() / 1000.0

    private fun dpF(v: Int): Float = v * density
    private fun dpF(v: Float): Float = v * density
    private fun dpI(v: Int): Int = (v * density).toInt()

    fun start() {
        loadCfg()
        val t = now()
        lastTick = t
        lastInteraction = t
        nextAction = t + 4.0
        nextBlink = t + 2.0
        nextPeek = t + PEEK_AFTER
        nextPoop = t + rnd.nextInt(121) + 180.0
        greetPending = true
        attach()
        if (petView == null) {
            handler.postDelayed({
                if (!removed && petView == null) {
                    attach()
                    if (petView != null) {
                        running = true
                        startSensor()
                        schedule(16)
                    }
                }
            }, 700)
            return
        }
        running = true
        startSensor()
        schedule(16)
    }

    fun stop() {
        removed = true
        running = false
        handler.removeCallbacks(tickRunnable)
        stopSensor()
        savePosition()
        detach()
    }

    fun reload() {
        if (removed) return
        loadCfg()
        detach()
        attach()
        schedule(16)
    }

    fun recenter() {
        if (removed) return
        if (petView == null) attach()
        if (petView == null) return
        val t = now()
        if (!running) {
            running = true
            lastTick = t
            startSensor()
        }
        val bc = bounds(t)
        x = (bc[0] + bc[1]) / 2f
        y = (bc[2] + bc[3]) / 2f
        posReady = true
        state = "idle"
        vx = 0f
        vy = 0f
        slideV = 0f
        peekSide = 0
        peekPending = 0
        lastInteraction = t
        hop(dpF(500))
        for (i in 0 until 3) spawnParticle("spark")
        say("hello")
        savePosition()
        schedule(16)
    }

    private fun loadCfg() {
        cfgSize = prefs.getInt("size", 1)
        cfgColor = prefs.getInt("color", 0)
        cfgGravity = prefs.getBoolean("gravity", false)
        cfgWander = prefs.getBoolean("wander", true)
        cfgPhrases = prefs.getBoolean("phrases", true)
        cfgSleep = prefs.getInt("sleep", 1)
        cfgHaptics = prefs.getBoolean("haptics", true)
        cfgDance = prefs.getBoolean("dance", true)
        cfgShake = prefs.getBoolean("shake", true)
        cfgPoop = prefs.getBoolean("poop", true)
    }

    private fun attach() {
        if (petView != null) return
        unit = max(2, dpI(SIZE_DP[cfgSize.coerceIn(0, SIZE_DP.size - 1)].toInt()))
        petW = PetRenderer.GRID_W * unit
        petH = PetRenderer.GRID_H * unit

        val iv = ImageView(service)
        iv.scaleType = ImageView.ScaleType.FIT_XY
        iv.setOnTouchListener { _, event ->
            try {
                onTouch(event)
            } catch (e: Exception) {
                Log.e(TAG, "touch error", e)
                false
            }
        }
        val pp = WindowManager.LayoutParams(
            petW, petH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        pp.gravity = Gravity.TOP or Gravity.START
        try {
            wm.addView(iv, pp)
        } catch (e: Exception) {
            Log.e(TAG, "attach pet error", e)
            return
        }
        petView = iv
        petParams = pp

        val root = FrameLayout(service)
        val b = TextView(service)
        b.textSize = 13f
        b.maxWidth = dpI(220)
        b.setPadding(dpI(10), dpI(6), dpI(10), dpI(6))
        b.typeface = Typeface.DEFAULT_BOLD
        b.visibility = View.GONE
        root.addView(
            b,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        val fp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            wm.addView(root, fp)
        } catch (e: Exception) {
            Log.e(TAG, "attach fx error", e)
            try {
                wm.removeView(iv)
            } catch (e2: Exception) {
            }
            petView = null
            petParams = null
            return
        }
        fxRoot = root
        bubble = b
        frameKey = null
        posReady = false
    }

    private fun detach() {
        for (v in poops) {
            try {
                wm.removeView(v)
            } catch (e: Exception) {
            }
        }
        poops.clear()
        for (v in particles) {
            try {
                (v.parent as? ViewGroup)?.removeView(v)
            } catch (e: Exception) {
            }
        }
        particles.clear()
        val root = fxRoot
        if (root != null) {
            try {
                wm.removeView(root)
            } catch (e: Exception) {
            }
        }
        fxRoot = null
        bubble = null
        val pv = petView
        if (pv != null) {
            try {
                wm.removeView(pv)
            } catch (e: Exception) {
            }
        }
        petView = null
        petParams = null
        frameKey = null
        touch = null
        if (state == "press" || state == "drag" || state == "pet" || state == "hang" || state == "peek") {
            state = "idle"
        }
    }

    private fun schedule(delay: Long) {
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, delay)
    }

    private fun tick() {
        if (!running || removed) return
        try {
            step()
        } catch (e: Exception) {
            Log.e(TAG, "tick error", e)
        }
        if (running && !removed) schedule(nextDelay())
    }

    private fun nextDelay(): Long {
        if (petView == null) return 1000
        val t = now()
        val busy = state == "press" || state == "drag" || state == "pet" || state == "fly" ||
            state == "walk" || hopActive || bubbleFadeIn || walkIn || peekMoving || slideV != 0f ||
            shakePending != 0f || t < squashUntil || (expr == "dizzy" && t < exprUntil)
        if (busy) return 16
        if (state == "hang" || state == "peek") return 33
        if (state == "sleep") return 250
        if (media != null && state == "idle") return 33
        return 80
    }

    private fun bounds(t: Double): FloatArray {
        val cached = boundsCache
        if (cached != null && t - boundsTime < 0.4) return cached
        var width = 1080
        var height = 1920
        var topInset = 0
        var bottomInset = 0
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val metrics = wm.currentWindowMetrics
                width = metrics.bounds.width()
                height = metrics.bounds.height()
                val bars = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars())
                topInset = bars.top
                bottomInset = bars.bottom
            } else {
                val size = Point()
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getRealSize(size)
                width = size.x
                height = size.y
                val res = service.resources
                topInset = res.getIdentifier("status_bar_height", "dimen", "android")
                bottomInset = res.getIdentifier("navigation_bar_height", "dimen", "android")
            }
        } catch (e: Exception) {
            Log.e(TAG, "bounds error", e)
        }
        try {
            val display: Display? = if (Build.VERSION.SDK_INT >= 30) service.display else wm.defaultDisplay
            display?.let { rotation = it.rotation }
        } catch (e: Exception) {
        }
        val bc = floatArrayOf(
            0f,
            (width - petW).toFloat(),
            topInset.toFloat(),
            max(topInset, height - bottomInset - petH).toFloat(),
            width.toFloat(),
            height.toFloat()
        )
        boundsCache = bc
        boundsTime = t
        return bc
    }

    private fun step() {
        val t = now()
        val dt = (t - lastTick).coerceIn(0.0, 0.05)
        lastTick = t
        if (petView == null || fxRoot == null) return
        val b = bounds(t)
        if (!posReady) {
            restorePosition(b[0], b[1], b[2], b[3])
            posReady = true
            if (greetPending) {
                greetPending = false
                hop(dpF(420))
                say("hello")
            }
        }
        pollMedia(t)
        val gravity = cfgGravity
        if (state == "press") {
            val tc = touch
            if (tc != null && t - tc.t0 >= 0.4) startPet(t)
        }
        if (shakePending > 0f && state != "press" && state != "drag" && state != "pet") {
            applyShake(t, gravity)
        }
        when (state) {
            "pet" -> if (t >= nextHeart) {
                nextHeart = t + 0.45
                spawnParticle("heart")
                haptic(4)
            }
            "fly" -> stepFly(dt, t, gravity, b)
            "hang" -> stepHang(t, b)
            "peek" -> stepPeek(dt, t, b[4])
            "idle", "walk", "sleep" -> stepGround(dt, t, gravity, b)
        }
        if (hopActive) {
            val d = dt.toFloat()
            hopOff += hopVy * d
            hopVy += dpF(2600) * d
            if (hopOff >= 0f) {
                hopOff = 0f
                hopVy = 0f
                hopActive = false
                squashUntil = t + 0.1
            }
        }
        render(t)
        updateBubble(t, b[4], b[2])
    }

    private fun stepGround(dt: Double, t: Double, gravity: Boolean, b: FloatArray) {
        walkIn = false
        val minX = b[0]
        val maxX = b[1]
        val minY = b[2]
        val maxY = b[3]
        if (state != "walk") {
            if (x < minX - 0.5f || x > maxX + 0.5f) {
                val step = dpF(60) * dt.toFloat()
                if (x < minX) {
                    x = min(minX, x + step)
                    look = 1
                } else {
                    x = max(maxX, x - step)
                    look = -1
                }
                walkIn = true
            } else {
                x = x.coerceIn(minX, maxX)
            }
        }

        if (gravity) {
            if (y < maxY - 0.5f && !hopActive) {
                fall(0f)
                return
            }
            y = min(y, maxY)
            if (stepSlide(dt, t, minX, maxX)) return
        } else {
            y = y.coerceIn(minY, maxY)
            slideV = 0f
        }

        if (state == "walk") {
            val dir = if (walkTarget > x) 1 else -1
            look = dir
            x += dir * dpF(42) * dt.toFloat()
            val reached = (dir > 0 && x >= walkTarget) || (dir < 0 && x <= walkTarget)
            val hitEdge = (dir < 0 && x <= minX) || (dir > 0 && x >= maxX)
            if (reached || hitEdge) {
                x = x.coerceIn(minX, maxX)
                state = "idle"
                nextAction = t + rnd.nextDouble() * 3.5 + 2.5
                val side = peekPending
                peekPending = 0
                val edge = dpF(4)
                if (side != 0 && ((side < 0 && x <= minX + edge) || (side > 0 && x >= maxX - edge))) {
                    startPeek(t, side)
                    return
                }
                savePosition()
            }
            return
        }

        if (state == "sleep") {
            if (t >= nextZ) {
                nextZ = t + 1.6
                spawnParticle("zzz")
            }
            return
        }

        if (t >= nextBlink) {
            blinkUntil = t + 0.13
            nextBlink = t + (if (rnd.nextDouble() < 0.15) 0.35 else rnd.nextDouble() * 3.5 + 2.0)
        }

        val timeout = SLEEP_SECONDS[cfgSleep.coerceIn(0, SLEEP_SECONDS.size - 1)].toDouble()
        if (timeout > 0 && t - lastInteraction > timeout && !hopActive && !walkIn && media == null) {
            state = "sleep"
            look = 0
            nextZ = t + 0.6
            hideBubble()
            return
        }

        if (cfgPoop && t >= nextPoop && !hopActive && !walkIn) {
            doPoop(t, minX, maxX)
            return
        }

        if (media != null) {
            if (t >= nextNote) {
                nextNote = t + 0.8
                spawnParticle("note")
            }
            return
        }

        if (t < nextAction || hopActive || walkIn) return
        nextAction = t + rnd.nextDouble() * 5.5 + 3.5
        val roll = rnd.nextDouble()
        if (!cfgWander) {
            if (roll < 0.5) look = rnd.nextInt(3) - 1
            return
        }
        if (t >= nextPeek && t - lastInteraction > PEEK_AFTER && roll < 0.3) {
            val side = if (x - minX < maxX - x) -1 else 1
            walkTarget = if (side < 0) minX else maxX
            peekPending = side
            state = "walk"
            return
        }
        if (roll < 0.38) {
            val distance = (rnd.nextFloat() * dpF(120) + dpF(40)) * (if (rnd.nextBoolean()) 1 else -1)
            val target = (x + distance).coerceIn(minX, maxX)
            if (abs(target - x) > dpF(12)) {
                walkTarget = target
                state = "walk"
            }
        } else if (roll < 0.58) {
            look = rnd.nextInt(3) - 1
        } else if (roll < 0.72) {
            say("idle")
        } else if (roll < 0.84) {
            hop(dpF(360))
        } else {
            waveUntil = t + 1.6
        }
    }

    private fun fall(v: Float) {
        state = "fly"
        vx = v + slideV
        vy = 0f
        slideV = 0f
    }

    private fun tiltAccel(): Float {
        if (sensorListener == null) return 0f
        val tl = tilt
        if (abs(tl) <= TILT_DEAD) return 0f
        val dead = if (tl < 0) -TILT_DEAD else TILT_DEAD
        return (tl - dead) * dpF(2200)
    }

    private fun stepSlide(dt: Double, t: Double, minX: Float, maxX: Float): Boolean {
        val d = dt.toFloat()
        if (!hopActive) slideV += tiltAccel() * d
        slideV *= exp(-2.5f * d)
        if (abs(slideV) < dpF(6)) {
            slideV = 0f
            return false
        }
        x += slideV * d
        if (x < minX || x > maxX) {
            x = x.coerceIn(minX, maxX)
            if (abs(slideV) > dpF(150)) {
                squashUntil = t + 0.12
                haptic(3)
            }
            slideV = 0f
            return false
        }
        if (abs(slideV) < dpF(60)) return false
        if (state == "sleep") setExpr("surprised", 0.8)
        state = "idle"
        peekPending = 0
        look = if (slideV > 0) 1 else -1
        if (t >= nextSlideSay) {
            nextSlideSay = t + 8.0
            if (rnd.nextDouble() < 0.5) say("slide")
        }
        return true
    }

    private fun stepFly(dt: Double, t: Double, gravity: Boolean, b: FloatArray) {
        val d = dt.toFloat()
        x += vx * d
        y += vy * d
        if (gravity) {
            vy += dpF(2600) * d
            vx *= exp(-0.35f * d)
            vx += tiltAccel() * d
        } else {
            val f = exp(-2f * d)
            vx *= f
            vy *= f
        }
        var impact = 0f
        if (x < b[0]) {
            x = b[0]
            impact = max(impact, abs(vx))
            vx = abs(vx) * 0.55f
        } else if (x > b[1]) {
            x = b[1]
            impact = max(impact, abs(vx))
            vx = -abs(vx) * 0.55f
        }
        if (y < b[2]) {
            if (vy < -dpF(250) && !shakeDizzy) {
                startHang(t)
                return
            }
            y = b[2]
            impact = max(impact, abs(vy))
            vy = abs(vy) * 0.55f
        } else if (y > b[3]) {
            y = b[3]
            impact = max(impact, abs(vy))
            if (gravity && vy < dpF(380)) {
                land(t)
            } else {
                vy = -abs(vy) * (if (gravity) 0.42f else 0.55f)
                vx *= if (gravity) 0.75f else 1f
                squashUntil = t + 0.1
            }
        }
        if (impact > dpF(2300)) {
            setExpr("dizzy", 2.6)
            say("dizzy")
            haptic(1)
        } else if (impact > dpF(900)) {
            haptic(3)
        }
        if (state == "fly" && !gravity && hypot(vx, vy) < dpF(45)) land(t)
    }

    private fun land(t: Double) {
        state = "idle"
        vx = 0f
        vy = 0f
        squashUntil = t + 0.14
        nextAction = t + rnd.nextDouble() * 3.0 + 2.0
        if (shakeDizzy) {
            shakeDizzy = false
            setExpr("dizzy", 3.0)
            say("dizzy")
            val bc = boundsCache
            if (bc != null) {
                val dist = (rnd.nextFloat() * dpF(40) + dpF(30)) * (if (rnd.nextBoolean()) 1 else -1)
                walkTarget = (x + dist).coerceIn(bc[0], bc[1])
                if (abs(walkTarget - x) > dpF(12)) state = "walk"
            }
        }
        savePosition()
    }

    fun onTelegramEvent(event: String, name: String?, length: Int) {
        val t = now()
        if (!running || !posReady) return
        if (state != "idle" && state != "walk" && state != "sleep" && state != "peek") return
        if (event == "sent" || event == "essay") {
            if (t < nextSentReact) return
            nextSentReact = t + 1.5
            wakeForTg(t)
            setExpr("happy", 1.2)
            hop(dpF(520))
            spawnParticle("spark")
            spawnParticle("spark")
            if (event == "essay" || length > 300) say("essay")
            else if (rnd.nextDouble() < 0.3) say("sent")
            nextAction = max(nextAction, t + 2.5)
            schedule(0)
            return
        }
        if (event != "mail" && event != "chat" && event != "love" && event != "laugh" && event != "hi") return
        if (t < nextMsgReact) return
        nextMsgReact = t + if (event == "love" || event == "laugh" || event == "hi") 3.0 else 6.0
        wakeForTg(t)
        when (event) {
            "love" -> {
                setExpr("happy", 2.2)
                for (i in 0 until 3) spawnParticle("heart")
                say("love")
            }
            "laugh" -> {
                setExpr("happy", 1.6)
                hop(dpF(420))
                spawnParticle("spark")
                say("laugh")
            }
            "hi" -> {
                waveUntil = t + 1.8
                say("hi")
            }
            "chat" -> say("chat")
            else -> {
                look = if (rnd.nextBoolean()) -1 else 1
                setExpr("surprised", 0.7)
                hop(dpF(300))
                say("mail")
            }
        }
        nextAction = max(nextAction, t + 2.5)
        schedule(0)
    }

    fun onFarmEvent(event: String) {
        val t = now()
        if (!running || !posReady) return
        if (state != "idle" && state != "walk" && state != "sleep" && state != "peek") return
        if (t < nextFarmReact) return
        nextFarmReact = t + 4.0
        wakeForTg(t)
        when (event) {
            "levelup" -> {
                setExpr("happy", 2.2)
                for (i in 0 until 3) spawnParticle("heart")
                hop(dpF(480))
                say("levelup")
            }
            "born" -> {
                setExpr("surprised", 1.2)
                hop(dpF(560))
                spawnParticle("heart")
                say("born")
            }
            else -> {
                setExpr("happy", 1.8)
                hop(dpF(420))
                spawnParticle("spark")
                spawnParticle("spark")
                say("harvest")
            }
        }
        nextAction = max(nextAction, t + 2.5)
        schedule(0)
    }

    private fun wakeForTg(t: Double) {
        lastInteraction = t
        if (state == "peek") endPeek(t)
        else if (state == "sleep") {
            state = "idle"
            setExpr("surprised", 0.9)
        }
    }

    private fun sendAppEvent(event: String) {
        try {
            TgBridge.sendAppEvent(service, event)
        } catch (e: Exception) {
            Log.e(TAG, "bridge send error", e)
        }
    }

    private fun applyShake(t: Double, gravity: Boolean) {
        val power = min(shakePending, 40f)
        shakePending = 0f
        val wasSleeping = state == "sleep"
        if (state == "peek") peekSide = 0
        peekPending = 0
        hopActive = false
        hopOff = 0f
        hopVy = 0f
        slideV = 0f
        state = "fly"
        val speed = dpF(900 + power * 55)
        val angle = rnd.nextDouble() * PI * 2
        vx = (cos(angle) * speed).toFloat()
        vy = (sin(angle) * speed).toFloat() - if (gravity) dpF(700) else 0f
        shakeDizzy = true
        lastInteraction = t
        setExpr("surprised", 1.0)
        haptic(1)
        if (wasSleeping) say("wake")
        else if (rnd.nextDouble() < 0.6) say("shake")
        sendAppEvent("shake")
    }

    private fun startHang(t: Double) {
        state = "hang"
        vx = 0f
        vy = 0f
        y = (boundsCache?.get(2) ?: y) - unit * 2f
        hangStart = t
        hangUntil = t + rnd.nextDouble() * 1.5 + 2.0
        haptic(3)
        if (rnd.nextDouble() < 0.7) say("hang")
        sendAppEvent("hang")
    }

    private fun stepHang(t: Double, b: FloatArray) {
        x = x.coerceIn(b[0], b[1])
        y = b[2] - unit * 2f
        if (t < hangUntil) return
        state = "fly"
        vx = 0f
        vy = if (cfgGravity) dpF(150) else dpF(700)
        setExpr("surprised", 0.8)
        haptic(3)
        if (rnd.nextDouble() < 0.6) say("hang_fall")
    }

    private fun peekX(width: Float, units: Int): Float =
        if (peekSide > 0) width - units * unit else (units * unit - petW).toFloat()

    private fun startPeek(t: Double, side: Int) {
        state = "peek"
        peekSide = side
        peekPhase = "hide"
        peekPhaseUntil = t + rnd.nextDouble() * 3.0 + 3.0
        peekEnd = t + rnd.nextDouble() * 30.0 + 30.0
        look = side
    }

    private fun stepPeek(dt: Double, t: Double, width: Float) {
        val phase = peekPhase
        val target = peekX(width, if (phase == "out") PEEK_OUT_UNITS else PEEK_HIDDEN_UNITS)
        val step = dpF(50) * dt.toFloat()
        peekMoving = abs(target - x) > 0.5f
        if (peekMoving) {
            x = if (target > x) min(target, x + step) else max(target, x - step)
        }
        look = if (phase == "hide" && peekMoving) peekSide else -peekSide
        if (t >= nextBlink) {
            blinkUntil = t + 0.13
            nextBlink = t + rnd.nextDouble() * 3.5 + 2.0
        }
        if (t < peekPhaseUntil || peekMoving) return
        if (t >= peekEnd) {
            endPeek(t)
            return
        }
        if (phase == "hide") {
            peekPhase = "out"
            peekPhaseUntil = t + rnd.nextDouble() * 1.3 + 1.5
            if (rnd.nextDouble() < 0.5) say("peek")
        } else {
            peekPhase = "hide"
            peekPhaseUntil = t + rnd.nextDouble() * 4.0 + 3.0
        }
    }

    private fun endPeek(t: Double) {
        val side = peekSide
        peekSide = 0
        peekMoving = false
        nextPeek = t + rnd.nextDouble() * 60.0 + 60.0
        state = "idle"
        val bc = boundsCache ?: return
        if (side == 0) return
        val inside = if (side < 0) bc[0] + dpF(30) else bc[1] - dpF(30)
        walkTarget = inside.coerceIn(bc[0], bc[1])
        state = "walk"
        nextAction = t + rnd.nextDouble() * 3.0 + 3.0
    }

    private fun onTouch(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val rx = event.rawX
        val ry = event.rawY
        val t = now()
        if (action == MotionEvent.ACTION_DOWN) {
            lastInteraction = t
            val tc = TouchState()
            tc.t0 = t
            tc.x0 = rx
            tc.y0 = ry
            tc.ox = rx - x
            tc.oy = ry - y
            tc.anchor = rx
            tc.hist.add(Sample(SystemClock.elapsedRealtime(), rx, ry))
            touch = tc
            hopActive = false
            hopOff = 0f
            hopVy = 0f
            vx = 0f
            vy = 0f
            slideV = 0f
            peekSide = 0
            peekPending = 0
            val wasSleeping = state == "sleep"
            val wasPeeking = state == "peek"
            state = "press"
            if (wasSleeping) {
                setExpr("surprised", 0.9)
                say("wake")
            } else if (wasPeeking) {
                nextPeek = t + rnd.nextInt(60) + 60.0
                setExpr("surprised", 0.7)
                say("found")
            }
            schedule(0)
            return true
        }
        val tc = touch ?: return false
        if (action == MotionEvent.ACTION_MOVE) {
            val elapsedMs = SystemClock.elapsedRealtime()
            tc.hist.add(Sample(elapsedMs, rx, ry))
            while (tc.hist.size > 2 && tc.hist[0].t < elapsedMs - 100) {
                tc.hist.removeAt(0)
            }
            if (state == "press") {
                if (hypot(rx - tc.x0, ry - tc.y0) > dpF(8)) {
                    state = "drag"
                    haptic(3)
                    if (rnd.nextDouble() < 0.25) say("drag")
                }
            }
            if (state == "drag") {
                val bc = boundsCache ?: bounds(now())
                x = (rx - tc.ox).coerceIn(-petW * 0.3f, bc[4] - petW * 0.7f)
                y = (ry - tc.oy).coerceIn(0f, bc[5] - petH * 0.5f)
                val first = tc.hist[0]
                val dtSec = (elapsedMs - first.t) / 1000.0
                if (dtSec > 0.005) tc.vx = ((rx - first.sx) / dtSec).toFloat()
            } else if (state == "pet") {
                val dx = rx - tc.anchor
                if (abs(dx) > dpF(10)) {
                    val dir = if (dx > 0) 1 else -1
                    if (tc.dir != 0 && dir != tc.dir) stroke()
                    tc.dir = dir
                    tc.anchor = rx
                }
            }
            return true
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            touch = null
            lastInteraction = t
            when (state) {
                "drag" -> releaseDrag(t, tc, action == MotionEvent.ACTION_CANCEL)
                "pet" -> endPet(t)
                "press" -> {
                    state = "idle"
                    if (action == MotionEvent.ACTION_UP) tap(t)
                }
            }
            schedule(0)
            return true
        }
        return true
    }

    private fun releaseDrag(t: Double, tc: TouchState, cancelled: Boolean) {
        var vx = 0f
        var vy = 0f
        if (!cancelled && tc.hist.size >= 2) {
            val a = tc.hist[0]
            val b = tc.hist[tc.hist.size - 1]
            val dtSec = (b.t - a.t) / 1000.0
            if (dtSec > 0.005 && now() - b.t / 1000.0 < 0.08) {
                vx = ((b.sx - a.sx) / dtSec).toFloat()
                vy = ((b.sy - a.sy) / dtSec).toFloat()
            }
        }
        val limit = dpF(6000)
        vx = vx.coerceIn(-limit, limit)
        vy = vy.coerceIn(-limit, limit)
        val speed = hypot(vx, vy)
        val minY = boundsCache?.get(2) ?: bounds(t)[2]
        if (speed <= dpF(700) && y <= minY + unit * 2) {
            startHang(t)
        } else if (speed > dpF(700) || cfgGravity) {
            state = "fly"
            this.vx = vx
            this.vy = vy
            if (speed > dpF(2600)) {
                say("throw")
                sendAppEvent("throw")
            }
        } else {
            state = "idle"
            squashUntil = t + 0.12
            nextAction = t + rnd.nextDouble() * 3.0 + 2.0
            savePosition()
        }
    }

    private fun tap(t: Double) {
        if (t - lastTap < 0.32) {
            lastTap = 0.0
            recentTaps.clear()
            hop(dpF(720))
            setExpr("happy", 1.3)
            for (i in 0 until 3) spawnParticle("spark")
            haptic(0)
            if (rnd.nextDouble() < 0.4) say("jump")
            sendAppEvent("jump")
            return
        }
        lastTap = t
        recentTaps.removeAll { it < t - 2.5 }
        recentTaps.add(t)
        if (recentTaps.size >= 6) {
            recentTaps.clear()
            setExpr("angry", 2.5)
            say("annoyed", force = true)
            haptic(1)
            return
        }
        squashUntil = t + 0.12
        setExpr("surprised", 0.45)
        hop(dpF(330))
        haptic(3)
        if (rnd.nextDouble() < 0.35) say("tap")
        sendAppEvent("tap")
    }

    private fun startPet(t: Double) {
        state = "pet"
        nextHeart = t + 0.1
        haptic(0)
    }

    private fun stroke() {
        spawnParticle("heart")
        haptic(4)
    }

    private fun endPet(t: Double) {
        state = "idle"
        setExpr("happy", 2.2)
        nextAction = t + rnd.nextDouble() * 3.0 + 3.0
        prefs.edit().putInt("pets_count", prefs.getInt("pets_count", 0) + 1).apply()
        if (rnd.nextDouble() < 0.6) say("pet")
        sendAppEvent("pet")
    }

    private fun setExpr(e: String, duration: Double) {
        expr = e
        exprUntil = now() + duration
    }

    private fun hop(strength: Float) {
        if (state != "idle" && state != "walk") return
        hopActive = true
        hopVy = -strength
        if (hopOff > 0) hopOff = 0f
    }

    private fun haptic(kind: Int) {
        if (!cfgHaptics) return
        val v = petView ?: return
        try {
            val c = when (kind) {
                0 -> HapticFeedbackConstants.LONG_PRESS
                1 -> HapticFeedbackConstants.VIRTUAL_KEY
                3 -> HapticFeedbackConstants.KEYBOARD_TAP
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
            v.performHapticFeedback(c)
        } catch (e: Exception) {
        }
    }

    private fun pollMedia(t: Double) {
        if (t < mediaCheck) return
        mediaCheck = t + 0.5
        var kind: String? = null
        if (cfgDance) {
            try {
                if (audio.isMusicActive) kind = "music"
            } catch (e: Exception) {
                kind = null
            }
        }
        if (kind == media) return
        val previous = media
        media = kind
        if (kind == null) {
            lastInteraction = t
            if (previous == "music" && state == "idle" && rnd.nextDouble() < 0.5) say("music_end")
            nextAction = t + rnd.nextDouble() * 2.0 + 2.0
            return
        }
        lastInteraction = t
        nextNote = t + 0.3
        if (state == "peek") endPeek(t)
        else if (state == "sleep") {
            state = "idle"
            setExpr("surprised", 0.8)
        }
        if (previous == null && (state == "idle" || state == "walk")) say("music")
        if (previous == null) sendAppEvent("dance")
    }

    private fun doPoop(t: Double, minX: Float, maxX: Float) {
        nextPoop = t + rnd.nextInt(181) + 180.0
        if (!cfgPoop || fxRoot == null || petView == null) return
        if (poops.size >= MAX_POOPS) return
        val side = if (look != 0) -look else if (rnd.nextBoolean()) -1 else 1
        try {
            val bmp = PetRenderer.particle("poop", unit)
            val bw = bmp.width
            val bh = bmp.height
            val pad = dpI(6)
            val view = ImageView(service)
            view.setImageBitmap(bmp)
            view.setPadding(pad, pad, pad, pad)
            val bc = boundsCache ?: bounds(t)
            val pp = WindowManager.LayoutParams(
                bw + pad * 2, bh + pad * 2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            )
            pp.gravity = Gravity.TOP or Gravity.START
            val raw = x + petW / 2f + side * petW * 0.42f - bw / 2f - pad
            pp.x = raw.coerceIn(0f, max(0f, bc[4] - bw - pad * 2)).toInt()
            pp.y = (y + unit * 12f - bh - pad).toInt()
            wm.addView(view, pp)
            view.setOnClickListener { cleanPoop(view) }
            poops.add(view)
            view.scaleX = 0.1f
            view.scaleY = 0.1f
            view.animate().scaleX(1f).scaleY(1f).setDuration(320).start()
        } catch (e: Exception) {
            Log.e(TAG, "poop error", e)
            return
        }
        squashUntil = t + 0.2
        setExpr("happy", 1.8)
        haptic(3)
        say("poop")
        sendAppEvent("poop")
        look = -side
        val target = (x - side * (rnd.nextFloat() * dpF(40) + dpF(40))).coerceIn(minX, maxX)
        if (abs(target - x) > dpF(12)) {
            walkTarget = target
            state = "walk"
        }
        nextAction = t + rnd.nextDouble() * 3.0 + 3.0
    }

    private fun cleanPoop(view: ImageView) {
        if (!poops.remove(view)) return
        view.isClickable = false
        var cx = view.width / 2f
        var cy = view.height / 2f
        val lp = view.layoutParams
        if (lp is WindowManager.LayoutParams) {
            cx += lp.x
            cy += lp.y
        }
        for (i in 0 until 3) spawnParticle("spark", cx, cy)
        view.animate()
            .scaleX(0f).scaleY(0f).alpha(0f).rotation(90f)
            .setDuration(260)
            .withEndAction {
                try {
                    wm.removeView(view)
                } catch (e: Exception) {
                }
            }
            .start()
        haptic(3)
        if (petView != null && (state == "idle" || state == "walk")) {
            setExpr("happy", 1.5)
            if (rnd.nextDouble() < 0.7) say("clean")
            schedule(0)
        }
    }

    private fun spawnParticle(kind: String, originX: Float = Float.NaN, originY: Float = Float.NaN) {
        val root = fxRoot ?: return
        if (petView == null || particles.size >= MAX_PARTICLES) return
        try {
            val bmp = PetRenderer.particle(kind, unit)
            val view = ImageView(service)
            view.setImageBitmap(bmp)
            root.addView(view, FrameLayout.LayoutParams(bmp.width, bmp.height))
            particles.add(view)
            val headY = y + hopOff + unit * 2f - bmp.height
            val sx: Float
            val sy: Float
            val drift: Float
            if (!originX.isNaN()) {
                sx = originX - bmp.width / 2f + rnd.nextInt(17) - 8f
                sy = originY - bmp.height
                drift = dpF(rnd.nextInt(33) - 16)
            } else if (kind == "zzz") {
                sx = x + petW * 0.72f
                sy = headY + unit * 2f
                drift = dpF(18)
            } else {
                sx = x + petW / 2f - bmp.width / 2f + rnd.nextInt((petW / 2).coerceAtLeast(2)) - petW * 0.25f
                sy = headY
                drift = dpF(rnd.nextInt(33) - 16)
            }
            view.translationX = sx
            view.translationY = sy
            view.scaleX = 0.5f
            view.scaleY = 0.5f
            view.rotation = (rnd.nextInt(31) - 15).toFloat()
            view.animate()
                .translationXBy(drift)
                .translationYBy(-dpF(rnd.nextInt(19) + 40))
                .scaleX(1f).scaleY(1f).alpha(0f)
                .setDuration(if (kind == "zzz") 1600 else 1100)
                .withEndAction { removeParticle(view) }
                .start()
        } catch (e: Exception) {
            Log.e(TAG, "particle error", e)
        }
    }

    private fun removeParticle(view: ImageView) {
        particles.remove(view)
        try {
            (view.parent as? ViewGroup)?.removeView(view)
        } catch (e: Exception) {
        }
    }

    private fun getFrame(key: FrameKey): Bitmap {
        frames[key]?.let { return it }
        if (frames.size >= MAX_FRAME_CACHE) {
            frames.remove(frames.keys.first())
        }
        val palette = PetRenderer.PALETTES[cfgColor.coerceIn(0, PetRenderer.PALETTES.size - 1)]
        val blushColor = PetRenderer.mixColor(palette.second, 0xFFFF4F79.toInt(), 0.5f)
        val bmp = PetRenderer.render(key, unit, palette.second, palette.third, blushColor)
        frames[key] = bmp
        return bmp
    }

    private fun compose(t: Double): FrameKey {
        var eyes = "open"
        var look = this.look
        var arms = "normal"
        var legs = "stand"
        var squash = 0
        var blush = false
        val st = state
        when (st) {
            "drag", "fly" -> {
                eyes = "surprised"; arms = "up"; legs = "dangle"
            }
            "pet" -> {
                eyes = "happy"; blush = true
                squash = if ((t * 3).toInt() % 2 == 0) 1 else 0
                look = 0
            }
            "sleep" -> {
                eyes = "sleep"; arms = "tuck"; legs = "tuck"; look = 0
            }
            "walk" -> legs = if ((t * 7).toInt() % 2 == 0) "walk1" else "walk2"
            "press" -> squash = 1
            "hang" -> {
                eyes = if (t - hangStart < 0.5) "surprised" else "open"
                arms = "up"; legs = "dangle"
                look = if ((t * 1.5).toInt() % 2 == 0) -1 else 1
            }
            "peek" -> {
                if (peekMoving) legs = if ((t * 7).toInt() % 2 == 0) "walk1" else "walk2"
                else if (peekPhase == "out" && (t * 3).toInt() % 2 == 0) {
                    arms = if (peekSide > 0) "wave1" else "wave2"
                }
            }
        }
        if (walkIn && st == "idle") legs = if ((t * 7).toInt() % 2 == 0) "walk1" else "walk2"
        if (st == "idle" && media != null && !hopActive) {
            val beat = (t * 4).toInt() % 2 == 0
            eyes = "happy"
            if (media == "music") {
                arms = if (beat) "wave1" else "wave2"
                legs = if (beat) "walk1" else "walk2"
                squash = if (beat) 1 else 0
                look = if ((t * 2).toInt() % 2 == 0) -1 else 1
            } else {
                look = 0
            }
        }
        if ((st == "idle" || st == "walk") && t < waveUntil) {
            arms = if ((t * 5).toInt() % 2 == 0) "wave1" else "wave2"
        }
        if ((st == "idle" || st == "walk") && abs(slideV) > dpF(60)) {
            eyes = "surprised"; arms = "up"; legs = "stand"
        }
        if (hopActive && (st == "idle" || st == "walk")) {
            legs = "dangle"
            if (hopVy < 0) {
                squash = -1
                arms = "up"
            }
        }
        val currentExpr = expr
        if (t < exprUntil && currentExpr != null && st != "sleep") {
            eyes = currentExpr
            if (currentExpr == "happy") blush = true
        }
        if (t < squashUntil && squash == 0) squash = 1
        if (eyes == "open" && (st == "idle" || st == "walk" || st == "peek" || st == "hang") && t < blinkUntil) {
            eyes = "blink"
        }
        if (legs == "tuck" && squash != 0) squash = 0
        return FrameKey(eyes, look, arms, legs, squash, blush, null)
    }

    private fun render(t: Double) {
        val view = petView ?: return
        val key = compose(t)
        if (key != frameKey) {
            frameKey = key
            view.setImageBitmap(getFrame(key))
        }
        placePet(x, y + hopOff, rotationFor(t))
    }

    private fun placePet(px: Float, py: Float, petRotation: Float) {
        val p = petParams ?: return
        val nx = px.toInt()
        val ny = py.toInt()
        if (p.x != nx || p.y != ny) {
            p.x = nx
            p.y = ny
            try {
                wm.updateViewLayout(petView, p)
            } catch (e: Exception) {
            }
        }
        petView?.rotation = petRotation
    }

    private fun rotationFor(t: Double): Float {
        if (state == "fly") return (vx / dpF(70)).coerceIn(-25f, 25f)
        if (state == "hang") return (sin((t - hangStart) * 3.0) * 6.0).toFloat()
        if (slideV != 0f) return (-slideV / dpF(30)).coerceIn(-12f, 12f)
        if (expr == "dizzy" && t < exprUntil) return (sin(t * 10.0) * 7.0).toFloat()
        if (media != null && state == "idle" && !hopActive) {
            return if (media == "music") (sin(t * PI * 2.0) * 6.0).toFloat() else (sin(t * 2.5) * 3.0).toFloat()
        }
        if (state == "drag") {
            val tc = touch
            if (tc != null) {
                val last = tc.hist.lastOrNull()
                if (last != null && now() - last.t / 1000.0 < 0.08) {
                    return (tc.vx / dpF(90)).coerceIn(-18f, 18f)
                }
            }
        }
        return 0f
    }

    private fun say(category: String, force: Boolean = false) {
        val b = bubble ?: return
        if (!force && !cfgPhrases) return
        val options = Phrases.ALL[category] ?: listOf(category)
        val filtered = options.filter { it != lastPhrase }
        val list = if (filtered.isEmpty()) options else filtered
        val text = list[rnd.nextInt(list.size)]
        lastPhrase = text
        try {
            val bg = GradientDrawable()
            bg.cornerRadius = dpF(12)
            bg.setColor(0xF7FFFFFF.toInt())
            bg.setStroke(max(1, dpI(1)), 0xFFDDDDDD.toInt())
            b.background = bg
            b.setTextColor(0xFF1A1A1A.toInt())
            b.elevation = dpF(2)
            b.animate().cancel()
            b.text = text
            b.alpha = 0f
            b.visibility = View.VISIBLE
            bubbleGen += 1
            bubbleVisible = true
            bubbleFadeIn = true
            bubbleUntil = now() + 2.0 + text.length * 0.05
        } catch (e: Exception) {
            Log.e(TAG, "bubble error", e)
        }
    }

    private fun hideBubble() {
        val b = bubble ?: return
        if (!bubbleVisible) return
        bubbleVisible = false
        bubbleFadeIn = false
        bubbleGen += 1
        val gen = bubbleGen
        b.animate()
            .alpha(0f)
            .setDuration(180)
            .withEndAction {
                if (gen == bubbleGen) b.visibility = View.GONE
            }
            .start()
    }

    private fun updateBubble(t: Double, width: Float, minY: Float) {
        val b = bubble ?: return
        if (!bubbleVisible) return
        if (t >= bubbleUntil) {
            hideBubble()
            return
        }
        val bw = b.width
        val bh = b.height
        if (bw <= 0) return
        val margin = dpF(4)
        val bx = (x + petW / 2f - bw / 2f).coerceIn(margin, max(margin, width - bw - margin))
        var by = y + hopOff + unit - bh - margin
        if (by < minY) by = y + hopOff + petH + margin
        b.translationX = bx
        b.translationY = by
        if (bubbleFadeIn) {
            bubbleFadeIn = false
            b.animate().alpha(1f).setDuration(150).start()
        }
    }

    private fun restorePosition(minX: Float, maxX: Float, minY: Float, maxY: Float) {
        val fx = prefs.getFloat("pos_x", 0.8f)
        val fy = prefs.getFloat("pos_y", 0.72f)
        x = minX + (maxX - minX) * fx.coerceIn(0f, 1f)
        y = minY + (maxY - minY) * fy.coerceIn(0f, 1f)
    }

    private fun savePosition() {
        val bc = boundsCache ?: return
        val fx = (x - bc[0]) / max(1f, bc[1] - bc[0])
        val fy = (y - bc[2]) / max(1f, bc[3] - bc[2])
        prefs.edit()
            .putFloat("pos_x", fx.coerceIn(0f, 1f))
            .putFloat("pos_y", fy.coerceIn(0f, 1f))
            .apply()
    }

    private fun startSensor() {
        if (sensorListener != null || !running || removed || !cfgShake) return
        try {
            val sm = service.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    try {
                        val v = event.values
                        onAccel(v[0], v[1], v[2])
                    } catch (e: Exception) {
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                }
            }
            if (sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)) {
                sensorManager = sm
                sensorListener = listener
                accelPrev = null
                shakeHits.clear()
            }
        } catch (e: Exception) {
            Log.e(TAG, "sensor start error", e)
        }
    }

    private fun stopSensor() {
        val sm = sensorManager
        val listener = sensorListener
        sensorManager = null
        sensorListener = null
        tilt = 0f
        if (sm == null || listener == null) return
        try {
            sm.unregisterListener(listener)
        } catch (e: Exception) {
        }
    }

    private fun onAccel(ax: Float, ay: Float, az: Float) {
        if (!running || petView == null) return
        val t = now()
        val prev = accelPrev
        accelPrev = floatArrayOf(ax, ay, az)
        if (prev != null && state != "press" && state != "drag" && state != "pet") {
            val jerk = sqrt(
                (ax - prev[0]) * (ax - prev[0]) +
                    (ay - prev[1]) * (ay - prev[1]) +
                    (az - prev[2]) * (az - prev[2])
            )
            if (jerk > SHAKE_JERK) {
                val hits = shakeHits.filter { t - it < SHAKE_WINDOW }.toMutableList()
                hits.add(t)
                if (hits.size >= SHAKE_HITS) {
                    hits.clear()
                    shakePending = max(shakePending, jerk)
                    schedule(0)
                }
                shakeHits.clear()
                shakeHits.addAll(hits)
            }
        }
        val sx: Float
        val sy: Float
        when (rotation) {
            1 -> {
                sx = ay; sy = ax
            }
            2 -> {
                sx = ax; sy = -ay
            }
            3 -> {
                sx = -ay; sy = -ax
            }
            else -> {
                sx = -ax; sy = ay
            }
        }
        val raw = if (sy > 2f) (sx / EARTH_G).coerceIn(-1f, 1f) else 0f
        tilt = tilt * 0.7f + raw * 0.3f
    }
}
