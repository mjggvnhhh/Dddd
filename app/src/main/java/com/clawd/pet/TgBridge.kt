package com.clawd.pet

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build

object TgBridge {
    const val ACTION_TG_EVENT = "com.clawd.pet.BRIDGE_TG_EVENT"
    const val ACTION_APP_EVENT = "com.clawd.pet.BRIDGE_APP_EVENT"
    const val ACTION_FARM_EVENT = "com.clawd.farm.FARM_EVENT"

    fun register(
        context: Context,
        onEvent: (event: String, name: String?, length: Int) -> Unit
    ): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != ACTION_TG_EVENT) return
                val event = intent.getStringExtra("event") ?: return
                val name = intent.getStringExtra("name")
                val length = intent.getIntExtra("length", 0)
                try {
                    onEvent(event, name, length)
                } catch (e: Exception) {
                    android.util.Log.e("Clawd", "bridge event error", e)
                }
            }
        }
        val filter = IntentFilter(ACTION_TG_EVENT)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        return receiver
    }

    fun registerFarm(
        context: Context,
        onEvent: (event: String) -> Unit
    ): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != ACTION_FARM_EVENT) return
                val event = intent.getStringExtra("event") ?: return
                try {
                    onEvent(event)
                } catch (e: Exception) {
                    android.util.Log.e("Clawd", "farm event error", e)
                }
            }
        }
        val filter = IntentFilter(ACTION_FARM_EVENT)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        return receiver
    }

    fun sendAppEvent(context: Context, event: String) {
        ClawdProvider.push(event)
        context.sendBroadcast(Intent(ACTION_APP_EVENT).putExtra("event", event))
    }
}
