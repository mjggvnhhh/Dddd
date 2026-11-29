package com.clawd.pet

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var toggleButton: Button
    private lateinit var overlayButton: Button
    private lateinit var sizeButton: Button
    private lateinit var colorButton: Button
    private lateinit var gravityButton: Button
    private lateinit var wanderButton: Button
    private lateinit var phrasesButton: Button
    private lateinit var sleepButton: Button
    private lateinit var hapticsButton: Button
    private lateinit var danceButton: Button
    private lateinit var shakeButton: Button
    private lateinit var poopButton: Button

    private val sizeNames = arrayOf("Маленький", "Средний", "Большой")
    private val sleepNames = arrayOf("1 минута", "3 минуты", "10 минут", "Никогда")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("clawd_prefs", MODE_PRIVATE)
        val d = resources.displayMetrics.density
        val pad = (d * 16).toInt()

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (d * 24).toInt(), pad, pad)
        }

        fun header(text: String, size: Float): TextView = TextView(this).apply {
            this.text = text
            textSize = size
            setTypeface(typeface, Typeface.BOLD)
        }

        fun hint(text: String): TextView = TextView(this).apply {
            this.text = text
            textSize = 13f
            setPadding(0, pad / 2, 0, pad / 2)
        }

        fun button(block: () -> Unit): Button = Button(this).apply {
            setOnClickListener { block() }
        }

        layout.addView(header("🐾 Clawd", 26f))
        layout.addView(
            hint(
                "Пиксельный питомец, который живёт поверх всех приложений: гуляет по экрану, " +
                    "прыгает, машет, танцует, спит и болтает. Настройки применяются на лету."
            )
        )
        overlayButton = button { askOverlay() }
        layout.addView(overlayButton)
        toggleButton = button { togglePet() }
        layout.addView(toggleButton)

        layout.addView(header("Настройки", 18f))
        sizeButton = button { cycleInt("size", 3) }
        colorButton = button { cycleInt("color", PetRenderer.PALETTES.size) }
        gravityButton = button { cycleBool("gravity", false) }
        wanderButton = button { cycleBool("wander", true) }
        phrasesButton = button { cycleBool("phrases", true) }
        sleepButton = button { cycleInt("sleep", 4) }
        hapticsButton = button { cycleBool("haptics", true) }
        danceButton = button { cycleBool("dance", true) }
        shakeButton = button { cycleBool("shake", true) }
        poopButton = button { cycleBool("poop", true) }
        layout.addView(sizeButton)
        layout.addView(colorButton)
        layout.addView(gravityButton)
        layout.addView(wanderButton)
        layout.addView(phrasesButton)
        layout.addView(sleepButton)
        layout.addView(hapticsButton)
        layout.addView(danceButton)
        layout.addView(shakeButton)
        layout.addView(poopButton)

        layout.addView(
            hint(
                "Управление: тап — ткнуть, двойной тап — прыжок, удержание и покачивание — погладить, " +
                    "перетаскивание — перенести, резкий бросок — полёт. Потряси телефон — полетит кувырком, " +
                    "а если подкинуть к статус-бару — повиснет на руках. Иногда оставляет кучку — тапни, чтобы убрать."
            )
        )

        scroll.addView(layout)
        setContentView(scroll)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val overlayOk = Settings.canDrawOverlays(this)
        val running = PetService.isRunning && overlayOk
        toggleButton.text = if (running) "Остановить питомца" else "Запустить питомца"
        overlayButton.text = if (overlayOk) "✓ Разрешение «поверх окон» выдано" else "1. Разрешить поверх других окон"
        overlayButton.isEnabled = !overlayOk
        toggleButton.isEnabled = overlayOk
        sizeButton.text = "Размер: ${sizeNames[prefs.getInt("size", 1).coerceIn(0, 2)]}"
        colorButton.text = "Окрас: ${PetRenderer.PALETTES[prefs.getInt("color", 0).coerceIn(0, PetRenderer.PALETTES.size - 1)].first}"
        gravityButton.text = "Гравитация: ${onOff(prefs.getBoolean("gravity", false))}"
        wanderButton.text = "Гуляет сам: ${onOff(prefs.getBoolean("wander", true))}"
        phrasesButton.text = "Разговаривает: ${onOff(prefs.getBoolean("phrases", true))}"
        sleepButton.text = "Засыпает: ${sleepNames[prefs.getInt("sleep", 1).coerceIn(0, 3)]}"
        hapticsButton.text = "Вибрация: ${onOff(prefs.getBoolean("haptics", true))}"
        danceButton.text = "Танцует под музыку: ${onOff(prefs.getBoolean("dance", true))}"
        shakeButton.text = "Чувствует тряску: ${onOff(prefs.getBoolean("shake", true))}"
        poopButton.text = "Кучки: ${onOff(prefs.getBoolean("poop", true))}"
    }

    private fun onOff(v: Boolean): String = if (v) "вкл" else "выкл"

    private fun togglePet() {
        if (!Settings.canDrawOverlays(this)) {
            askOverlay()
            return
        }
        askNotifications()
        if (PetService.isRunning) {
            startService(Intent(this, PetService::class.java).setAction(PetService.ACTION_STOP))
        } else {
            startForegroundService(Intent(this, PetService::class.java))
            Toast.makeText(this, "Clawd вышел погулять!", Toast.LENGTH_SHORT).show()
        }
        refresh()
    }

    private fun cycleInt(key: String, max: Int) {
        prefs.edit().putInt(key, (prefs.getInt(key, 0) + 1) % max).apply()
        if (PetService.isRunning) {
            startService(Intent(this, PetService::class.java).setAction(PetService.ACTION_RELOAD))
        }
        refresh()
    }

    private fun cycleBool(key: String, def: Boolean) {
        prefs.edit().putBoolean(key, !prefs.getBoolean(key, def)).apply()
        if (PetService.isRunning) {
            startService(Intent(this, PetService::class.java).setAction(PetService.ACTION_RELOAD))
        }
        refresh()
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun askOverlay() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Открой настройки и выдай разрешение вручную", Toast.LENGTH_LONG).show()
        }
    }
}
