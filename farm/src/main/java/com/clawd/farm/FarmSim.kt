package com.clawd.farm

import java.util.Calendar
import kotlin.math.abs
import kotlin.random.Random

class Clawd(var x: Float, var y: Float, var level: Int, var xp: Int, var color: Int) {
    var vx = 0f
    var vy = 0f
    var face = 1
    var onGround = true
    var state = "idle"
    var stateUntil = 0L
    var targetX = 0f
    var nextThink = 0L
    var badgeUntil = 0L
}

class Food(var x: Float, var y: Float, var vy: Float, var bonus: Boolean, var bornAt: Long)

class FloatText(val text: String, var x: Float, var y: Float, val born: Long)

class FarmDef(
    val name: String,
    val multiplier: Float,
    val unlockCost: Long,
    val skyTop: Int,
    val skyBot: Int,
    val hillA: Int,
    val hillB: Int,
    val ground: Int,
    val fence: Int,
    val fenceDark: Int,
    val sun: Int,
    val props: String,
    val decor: List<String>,
    val snow: Boolean = false,
    val stars: Boolean = false
)

class FarmSim {
    val FARMS = listOf(
        FarmDef("Луг", 1.0f, 0L,
            0xFF4FB3F6.toInt(), 0xFFD9F3FF.toInt(), 0xFF8BD17F.toInt(), 0xFF6CC067.toInt(),
            0xFF5DBB57.toInt(), 0xFFD9A760.toInt(), 0xFFB98544.toInt(), 0,
            "🌳", listOf("🌼", "🌷", "🍄", "🌱", "🌸")),
        FarmDef("Дюны", 1.6f, 8000L,
            0xFFF4A259.toInt(), 0xFFFFE9C7.toInt(), 0xFFE8C07A.toInt(), 0xFFD9A860.toInt(),
            0xFFEACB87.toInt(), 0xFFC98B4A.toInt(), 0xFF9C6431.toInt(), 1,
            "🌵", listOf("🌵", "🌾", "🐛", "🦎", "🌻")),
        FarmDef("Снега", 2.4f, 40000L,
            0xFF8FB8E8.toInt(), 0xFFEAF4FF.toInt(), 0xFFF2F8FF.toInt(), 0xFFDCEBFA.toInt(),
            0xFFE6F0F8.toInt(), 0xFFE8EEF6.toInt(), 0xFF9FB6CC.toInt(), 2,
            "🌲", listOf("❄️", "⛄", "🌲", "🌨️", "⭐"), snow = true),
        FarmDef("Луна", 4.0f, 160000L,
            0xFF0B0B2A.toInt(), 0xFF2A1B5A.toInt(), 0xFF6B6B8F.toInt(), 0xFF55557A.toInt(),
            0xFF8A8AA8.toInt(), 0xFFB0B8C8.toInt(), 0xFF6E7890.toInt(), 3,
            "🛸", listOf("⭐", "🌑", "✨", "🔭", "🚀"), stars = true)
    )
    val BODY_COLORS = intArrayOf(
        0xFFD97757.toInt(), 0xFF4FBF98.toInt(), 0xFF9B8AEE.toInt(),
        0xFF4FA8E8.toInt(), 0xFFEE85AE.toInt(), 0xFF5E6670.toInt()
    )

    var coins = 100L
    var farmIdx = 0
    var unlocked = 1
    val clawds = mutableListOf<Clawd>()
    val foods = mutableListOf<Food>()
    val texts = mutableListOf<FloatText>()
    val events = mutableListOf<String>()

    var worldW = 1080f
    var worldH = 1920f
    var density = 3f
    var unit = 9f
    var groundTop = 1800f

    val plots = Array(6) { longArrayOf(0, 0L) }
    var breedUntil = 0L
    var breedColor = -1
    var lastSeen = 0L

    var rain = false
    var weatherUntil = 0L
    var moleActive = false
    var moleX = 0f
    var moleUntil = 0L
    var nextMoleAt = 0L

    var dragIdx = -1
    var dragX = 0f
    var dragY = 0f

    fun dp(v: Float): Float = v * density

    fun setSize(w: Int, h: Int, d: Float) {
        worldW = w.toFloat()
        worldH = h.toFloat()
        density = d
        unit = dp(3f)
        groundTop = worldH - dp(56f)
        val now = System.currentTimeMillis()
        if (nextMoleAt == 0L) nextMoleAt = now + Random.nextLong(90_000, 240_000)
        if (weatherUntil == 0L) weatherUntil = now + Random.nextLong(60_000, 150_000)
    }

    fun farm(): FarmDef = FARMS[farmIdx.coerceIn(0, FARMS.size - 1)]

    fun xpNeed(level: Int): Int = 3 + level * 3

    fun incomePerSec(): Double {
        var sum = 0.0
        for (c in clawds) sum += 0.4 + 0.35 * c.level
        return sum / 60.0 * farm().multiplier
    }

    fun spawnClawd(level: Int, color: Int, x: Float? = null) {
        val px = x ?: Random.nextFloat() * (worldW - 6 * unit) + 3 * unit
        clawds.add(Clawd(px, groundTop, level, 0, color))
    }

    fun tick(dt: Double, now: Long) {
        if (clawds.isEmpty()) spawnClawd(1, Random.nextInt(BODY_COLORS.size))

        coins += (incomePerSec() * dt).toLong()

        if (now > weatherUntil) {
            rain = Random.nextDouble() < 0.3
            weatherUntil = now + Random.nextLong(60_000, 150_000)
        }

        if (!moleActive && now >= nextMoleAt) {
            moleActive = true
            moleX = dp(40f) + Random.nextFloat() * (worldW - dp(80f))
            moleUntil = now + 8_000
        }
        if (moleActive && now >= moleUntil) {
            moleActive = false
            val steal = minOf(100L, coins * 5 / 100)
            if (steal > 0) {
                coins -= steal
                addText("-$steal", moleX, groundTop - dp(20f))
            }
            nextMoleAt = now + Random.nextLong(90_000, 240_000)
        }

        for (p in plots) {
            if (p[0] == 1L) {
                val grow = if (rain) GROW_MS / 2 else GROW_MS
                if (now - p[1] >= grow) p[0] = 2L
            }
        }

        if (breedUntil in 1 until now) {
            breedUntil = 0
            spawnClawd(1, if (breedColor >= 0) breedColor else Random.nextInt(BODY_COLORS.size))
            events.add("born")
            addText("Малыш!", worldW / 2, groundTop - dp(60f))
        }

        updateFoods(dt, now)
        updateClawds(dt, now)

        texts.removeAll { now - it.born > 1200 }
    }

    private fun updateFoods(dt: Double, now: Long) {
        val g = dp(2200f)
        val it = foods.iterator()
        while (it.hasNext()) {
            val f = it.next()
            if (f.y < groundTop - unit) {
                f.vy += g * dt.toFloat()
                f.y = minOf(groundTop - unit, f.y + f.vy * dt.toFloat())
            } else if (now - f.bornAt > 45_000) {
                it.remove()
            }
        }
    }

    private fun updateClawds(dt: Double, now: Long) {
        val g = dp(2400f)
        val walkSpeed = dp(90f)
        for ((idx, c) in clawds.withIndex()) {
            if (dragIdx == idx) {
                c.x = dragX
                c.y = dragY
                c.vx = 0f
                c.vy = 0f
                c.onGround = false
                continue
            }
            if (c.state == "tumble" || c.state == "dizzy") {
                if (!c.onGround) {
                    c.vy += g * dt.toFloat()
                    c.x += c.vx * dt.toFloat()
                    c.y += c.vy * dt.toFloat()
                }
                if (c.y >= groundTop) {
                    c.y = groundTop
                    c.onGround = true
                    c.vy = 0f
                    if (c.state == "tumble" && now >= c.stateUntil) {
                        c.state = "dizzy"
                        c.stateUntil = now + 1_500
                    } else if (c.state == "dizzy" && now >= c.stateUntil) {
                        c.state = "idle"
                    }
                }
                continue
            }
            if (c.state == "eat" || c.state == "cheer") {
                if (now >= c.stateUntil) c.state = "idle"
                continue
            }

            if (!c.onGround) {
                c.vy += g * dt.toFloat()
                c.x += c.vx * dt.toFloat()
                c.y += c.vy * dt.toFloat()
                if (c.x < 2 * unit) { c.x = 2 * unit; c.vx = abs(c.vx) }
                if (c.x > worldW - 2 * unit) { c.x = worldW - 2 * unit; c.vx = -abs(c.vx) }
                if (c.y >= groundTop) {
                    c.y = groundTop
                    c.onGround = true
                    if (abs(c.vy) > dp(1400f)) {
                        c.state = "tumble"
                        c.stateUntil = now + 900
                    }
                    c.vy = 0f
                }
                continue
            }

            val food = nearestFood(c)
            if (food != null && abs(food.x - c.x) < dp(7f)) {
                c.state = "eat"
                c.stateUntil = now + 800
                consume(c, food)
                continue
            }
            if (food != null) {
                c.state = "walk"
                c.face = if (food.x > c.x) 1 else -1
                c.x += c.face * walkSpeed * dt.toFloat()
            } else {
                if (now >= c.nextThink) {
                    c.nextThink = now + Random.nextLong(1200, 3500)
                    when (Random.nextInt(4)) {
                        0 -> {
                            c.state = "walk"
                            c.targetX = Random.nextFloat() * (worldW - 6 * unit) + 3 * unit
                        }
                        1 -> {
                            c.vy = -dp(650f)
                            c.onGround = false
                            c.state = "idle"
                        }
                        2 -> {
                            c.state = "cheer"
                            c.stateUntil = now + 900
                            c.vy = -dp(420f)
                            c.onGround = false
                        }
                        else -> c.state = "idle"
                    }
                }
                if (c.state == "walk") {
                    val d = c.targetX - c.x
                    if (abs(d) < dp(4f)) c.state = "idle"
                    else {
                        c.face = if (d > 0) 1 else -1
                        c.x += c.face * walkSpeed * dt.toFloat()
                    }
                }
            }
            c.x = c.x.coerceIn(2 * unit, worldW - 2 * unit)
        }
    }

    private fun nearestFood(c: Clawd): Food? {
        var best: Food? = null
        var bestD = Float.MAX_VALUE
        for (f in foods) {
            if (f.y < groundTop - unit * 2) continue
            val d = abs(f.x - c.x)
            if (d < bestD) { bestD = d; best = f }
        }
        return best
    }

    private fun consume(c: Clawd, food: Food) {
        foods.remove(food)
        val now = System.currentTimeMillis()
        val xp = if (food.bonus) 2 else 1
        val gain = if (food.bonus) 5L else 2L
        coins += gain
        addText("+$gain", c.x, c.y - unit * 16)
        if (c.level < 10) {
            c.xp += xp
            if (c.xp >= xpNeed(c.level)) {
                c.xp = 0
                c.level += 1
                c.badgeUntil = now + 2_000
                events.add("levelup")
                addText("Ур. ${c.level}!", c.x, c.y - unit * 24)
            }
        }
    }

    fun buyFood(): String? {
        if (foods.size > 20) return "На ферме и так много еды"
        if (coins < FOOD_COST) return "Нужно $FOOD_COST монет"
        coins -= FOOD_COST
        val now = System.currentTimeMillis()
        repeat(3) {
            val x = Random.nextFloat() * (worldW - 8 * unit) + 4 * unit
            foods.add(Food(x, -unit * 4f, dp(120f), false, now))
        }
        return null
    }

    fun breed(): String? {
        val now = System.currentTimeMillis()
        if (breedUntil > 0) return "Малыш уже растёт"
        if (clawds.size >= MAX_CLAWDS) return "Ферма переполнена (макс. $MAX_CLAWDS)"
        val parent = clawds.maxByOrNull { it.level } ?: return "На ферме никого нет"
        if (parent.level < 5) return "Нужен Clawd 5+ уровня"
        val cost = breedCost()
        if (coins < cost) return "Нужно $cost монет"
        coins -= cost
        breedUntil = now + BREED_MS
        breedColor = Random.nextInt(BODY_COLORS.size)
        return null
    }

    fun breedCost(): Long = 150L + 100L * clawds.size

    fun plotRect(i: Int, pad: Float, size: Float): FloatArray {
        val x = worldW - pad - size * (plots.size - i)
        return floatArrayOf(x, groundTop - size, x + size, groundTop)
    }

    fun tapPlot(i: Int, pad: Float, size: Float): String? {
        val now = System.currentTimeMillis()
        val p = plots[i]
        when (p[0].toInt()) {
            0 -> {
                if (coins < PLOT_COST) return "Нужно $PLOT_COST монет"
                coins -= PLOT_COST
                p[0] = 1L
                p[1] = now
            }
            1 -> {
                val grow = if (rain) GROW_MS / 2 else GROW_MS
                val left = (grow - (now - p[1])) / 1000
                return "Растёт: ещё ${left.coerceAtLeast(0)} с${if (rain) " (дождь помогает)" else ""}"
            }
            else -> {
                val gain = (45 * farm().multiplier).toLong()
                coins += gain
                p[0] = 0L
                p[1] = 0L
                events.add("harvest")
                val r = plotRect(i, pad, size)
                addText("+$gain", (r[0] + r[2]) / 2f, r[1])
            }
        }
        return null
    }

    fun tapMole(): Boolean {
        if (!moleActive) return false
        moleActive = false
        coins += 20
        addText("+20", moleX, groundTop - dp(24f))
        nextMoleAt = System.currentTimeMillis() + Random.nextLong(90_000, 240_000)
        return true
    }

    fun switchFarm(): String? {
        val next = (farmIdx + 1) % FARMS.size
        if (next >= unlocked) {
            val def = FARMS[next]
            if (coins < def.unlockCost) return "${def.name}: нужно ${def.unlockCost} монет"
            coins -= def.unlockCost
            unlocked = next + 1
            events.add("harvest")
            addText("${def.name} открыта!", worldW / 2, groundTop - dp(80f))
        }
        farmIdx = next
        return null
    }

    fun onPetEvent() {
        val now = System.currentTimeMillis()
        repeat(2) {
            val x = Random.nextFloat() * (worldW - 8 * unit) + 4 * unit
            foods.add(Food(x, -unit * 4f, dp(120f), true, now))
        }
        for (c in clawds) {
            if (c.onGround && c.state != "tumble" && c.state != "dizzy") {
                c.state = "cheer"
                c.stateUntil = now + 1_200
                c.vy = -dp(560f)
                c.onGround = false
            }
        }
        addText("Питомец снаружи прыгнул!", worldW / 2, dp(120f))
    }

    fun applyOffline(): Long {
        val now = System.currentTimeMillis()
        if (lastSeen <= 0L) {
            lastSeen = now
            return 0L
        }
        val elapsed = (now - lastSeen).coerceIn(0L, 3 * 60 * 60 * 1000L)
        val gain = (incomePerSec() * elapsed / 1000.0).toLong()
        coins += gain
        lastSeen = now
        return gain
    }

    fun addText(text: String, x: Float, y: Float) {
        if (texts.size > 12) texts.removeAt(0)
        texts.add(FloatText(text, x.coerceIn(dp(8f), worldW - dp(8f)), y, System.currentTimeMillis()))
    }

    fun dayness(): Float {
        val cal = Calendar.getInstance()
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60.0 + cal.get(Calendar.MINUTE)
        val t = minutes / 1440.0
        return (0.5 - 0.5 * Math.cos(2 * Math.PI * t)).toFloat()
    }

    companion object {
        const val FOOD_COST = 10L
        const val PLOT_COST = 15L
        const val MAX_CLAWDS = 12
        const val GROW_MS = 4 * 60 * 1000L
        const val BREED_MS = 30 * 60 * 1000L
        const val PREFS = "farm_prefs"
    }
}
