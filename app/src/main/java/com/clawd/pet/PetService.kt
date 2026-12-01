package com.clawd.pet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.IBinder
import android.provider.Settings
import android.widget.Toast

class PetService : Service() {

    companion object {
        const val ACTION_STOP = "com.clawd.pet.action.STOP"
        const val ACTION_CENTER = "com.clawd.pet.action.CENTER"
        const val ACTION_RELOAD = "com.clawd.pet.action.RELOAD"
        const val CHANNEL_ID = "clawd_pet"
        const val NOTIFICATION_ID = 1
        var isRunning = false
    }

    private var controller: PetController? = null
    private var bridgeReceiver: BroadcastReceiver? = null
    private var farmReceiver: BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Clawd", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopController()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Дай разрешение «Поверх других окон»", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (controller == null) {
            controller = PetController(this, prefs())
            controller?.start()
            bridgeReceiver = TgBridge.register(this) { event, name, length ->
                controller?.onTelegramEvent(event, name, length)
            }
            farmReceiver = TgBridge.registerFarm(this) { event ->
                controller?.onFarmEvent(event)
            }
        }
        isRunning = true
        if (action == ACTION_CENTER) controller?.recenter()
        if (action == ACTION_RELOAD) controller?.reload()
        startForeground(NOTIFICATION_ID, buildNotification())
        return START_STICKY
    }

    private fun prefs(): SharedPreferences =
        getSharedPreferences("clawd_prefs", Context.MODE_PRIVATE)

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PetService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val center = PendingIntent.getService(
            this, 2, Intent(this, PetService::class.java).setAction(ACTION_CENTER),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_myplaces)
            .setContentTitle("Clawd на экране")
            .setContentText("Питомец гуляет. «В центр» — позвать, «Убрать» — спрятать.")
            .setContentIntent(open)
            .addAction(0, "В центр", center)
            .addAction(0, "Убрать", stop)
            .setOngoing(true)
            .build()
    }

    private fun stopController() {
        controller?.stop()
        controller = null
        bridgeReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: Exception) {
            }
        }
        bridgeReceiver = null
        farmReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: Exception) {
            }
        }
        farmReceiver = null
        isRunning = false
    }

    override fun onDestroy() {
        stopController()
        super.onDestroy()
    }
}
