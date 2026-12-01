package com.clawd.farm

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var sim: FarmSim
    private lateinit var farmView: FarmView
    private lateinit var coinsText: TextView
    private lateinit var statusText: TextView
    private lateinit var foodButton: Button
    private lateinit var breedButton: Button
    private lateinit var farmButton: Button
    private lateinit var prefs: SharedPreferences
    private var petReceiver: BroadcastReceiver? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastSaved = 0L

    private val hudTick = object : Runnable {
        override fun run() {
            updateHud()
            handler.postDelayed(this, 500)
        }
    }

    private val petReceiverImpl = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_PET_EVENT) {
                runOnUiThread { sim.onPetEvent() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(FarmSim.PREFS, Context.MODE_PRIVATE)
        sim = FarmSim()
        loadState()

        val root = FrameLayout(this)
        farmView = FarmView(
            this, sim,
            onFarmEvent = { event ->
                try {
                    sendBroadcast(
                        Intent(ACTION_FARM_EVENT)
                            .setPackage("com.clawd.pet")
                            .putExtra("event", event)
                    )
                } catch (_: Exception) {
                }
            },
            onMessage = { message ->
                runOnUiThread {
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            }
        )
        root.addView(farmView, FrameLayout.LayoutParams(-1, -1))

        val topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.VERTICAL
        topBar.setPadding(dp(10), dp(8), dp(10), 0)
        coinsText = TextView(this).apply {
            text = ""
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFE082.toInt())
            setShadowLayer(dpf(2), dpf(1), dpf(1), 0xAA000000.toInt())
        }
        topBar.addView(coinsText)
        statusText = TextView(this).apply {
            text = ""
            textSize = 13f
            setTextColor(Color.WHITE)
            setShadowLayer(dpf(2), dpf(1), dpf(1), 0xAA000000.toInt())
        }
        topBar.addView(statusText)
        root.addView(
            topBar,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        )

        val bottomBar = LinearLayout(this)
        bottomBar.orientation = LinearLayout.HORIZONTAL
        bottomBar.setPadding(dp(8), dp(6), dp(8), dp(10))
        bottomBar.gravity = Gravity.CENTER
        bottomBar.setBackgroundColor(0xFF3B2A1C.toInt())

        foodButton = makeButton("Еда · 10", 0xFF5C6BC0.toInt()) { sim.buyFood()?.let { toast(it) } }
        breedButton = makeButton("Размножить", 0xFFFFA000.toInt()) { sim.breed()?.let { toast(it) } }
        farmButton = makeButton("Ферма", 0xFF00C853.toInt()) { sim.switchFarm()?.let { toast(it) } }
        bottomBar.addView(foodButton, rowParams(0f))
        bottomBar.addView(breedButton, rowParams(0f))
        bottomBar.addView(farmButton, rowParams(0f))
        root.addView(
            bottomBar,
            FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.START)
        )

        setContentView(root)
        updateHud()
    }

    private fun makeButton(label: String, color: Int, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.textSize = 13f
        b.setTextColor(Color.WHITE)
        val bg = GradientDrawable()
        bg.setCornerRadius(dp(10).toFloat())
        bg.setColor(color)
        bg.setStroke(dp(1), (0xFF000000).toInt())
        b.background = bg
        b.setPadding(dp(8), dp(6), dp(8), dp(6))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun rowParams(weight: Float): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, -2, weight)
        p.setMargins(dp(4), 0, dp(4), 0)
        return p
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun dpf(v: Int): Float = v * resources.displayMetrics.density

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onStart() {
        super.onStart()
        petReceiver = petReceiverImpl
        val filter = IntentFilter(ACTION_PET_EVENT)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(petReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(petReceiver, filter)
        }
        handler.removeCallbacks(hudTick)
        handler.post(hudTick)
    }

    override fun onStop() {
        super.onStop()
        petReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        petReceiver = null
        handler.removeCallbacks(hudTick)
        saveState()
    }

    override fun onPause() {
        super.onPause()
        saveState()
    }

    private fun updateHud() {
        coinsText.text = "Монеты: ${sim.coins}"
        val farm = sim.farm()
        val income = String.format("%.2f", sim.incomePerSec())
        statusText.text =
            "Ферма: ${farm.name} (x${farm.multiplier}) · Clawd'ов: ${sim.clawds.size}/${FarmSim.MAX_CLAWDS} · +$income/сек" +
                if (sim.rain) " · Дождь" else ""
        foodButton.text = "Еда · ${FarmSim.FOOD_COST}"
        breedButton.text = if (sim.breedUntil > System.currentTimeMillis()) "Растёт…" else "Размножить · ${sim.breedCost()}"
        farmButton.text = "Ферма: ${farm.name} →"
    }

    private fun loadState() {
        sim.coins = prefs.getLong("coins", 100L)
        sim.farmIdx = prefs.getInt("farmIdx", 0).coerceIn(0, sim.FARMS.size - 1)
        sim.unlocked = prefs.getInt("unlocked", 1).coerceIn(1, sim.FARMS.size)
        sim.breedUntil = prefs.getLong("breedUntil", 0L)
        sim.breedColor = prefs.getInt("breedColor", -1)
        sim.lastSeen = prefs.getLong("lastSeen", 0L)

        val clawdsRaw = prefs.getString("clawds", null)
        if (clawdsRaw != null) {
            for (part in clawdsRaw.split(";")) {
                if (part.isBlank()) continue
                val f = part.split(",")
                if (f.size < 3) continue
                try {
                    sim.spawnClawd(
                        f[0].toInt().coerceIn(1, 10),
                        f[2].toInt().coerceIn(0, sim.BODY_COLORS.size - 1)
                    )
                } catch (_: Exception) {
                }
            }
        }

        val plotsRaw = prefs.getString("plots", null)
        if (plotsRaw != null) {
            val parts = plotsRaw.split(";")
            for (i in sim.plots.indices) {
                if (i >= parts.size) break
                val f = parts[i].split(",")
                if (f.size < 2) continue
                try {
                    sim.plots[i][0] = f[0].toLong().coerceIn(0, 2)
                    sim.plots[i][1] = f[1].toLong()
                } catch (_: Exception) {
                }
            }
        }

        val gain = sim.applyOffline()
        if (gain > 0) {
            Toast.makeText(this, "Пока тебя не было: +$gain монет", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveState() {
        val now = System.currentTimeMillis()
        if (now - lastSaved < 2000) return
        lastSaved = now
        val ed = prefs.edit()
        ed.putLong("coins", sim.coins)
        ed.putInt("farmIdx", sim.farmIdx)
        ed.putInt("unlocked", sim.unlocked)
        ed.putLong("breedUntil", sim.breedUntil)
        ed.putInt("breedColor", sim.breedColor)
        ed.putLong("lastSeen", now)
        val sb = StringBuilder()
        for (c in sim.clawds) {
            if (sb.isNotEmpty()) sb.append(';')
            sb.append(c.level).append(',').append(c.xp).append(',').append(c.color)
        }
        ed.putString("clawds", sb.toString())
        val pb = StringBuilder()
        for (p in sim.plots) {
            if (pb.isNotEmpty()) pb.append(';')
            pb.append(p[0]).append(',').append(p[1])
        }
        ed.putString("plots", pb.toString())
        ed.apply()
    }

    companion object {
        const val ACTION_PET_EVENT = "com.clawd.pet.BRIDGE_APP_EVENT"
        const val ACTION_FARM_EVENT = "com.clawd.farm.FARM_EVENT"
    }
}
