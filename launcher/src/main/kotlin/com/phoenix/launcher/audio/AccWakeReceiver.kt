package com.phoenix.launcher.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.phoenix.launcher.PhoenixLauncherApp

/** Starts the launcher process on the truck's ignition broadcasts and applies the wake or sleep action. */
class AccWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? PhoenixLauncherApp ?: return
        app.onSystemEvent(intent.action)
    }
}
