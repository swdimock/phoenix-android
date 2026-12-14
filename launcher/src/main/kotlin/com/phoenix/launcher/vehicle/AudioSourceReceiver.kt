package com.phoenix.launcher.vehicle

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.phoenix.fytipc.ConnectionState
import com.phoenix.launcher.PhoenixLauncherApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sends the profile's AUX or radio source sequence from adb, without opening the launcher.
 *
 * adb shell am broadcast -a com.phoenix.launcher.action.AUDIO_SOURCE -p com.phoenix.launcher --es source aux
 * adb shell am broadcast -a com.phoenix.launcher.action.AUDIO_SOURCE -p com.phoenix.launcher --es source radio
 * adb shell am broadcast -a com.phoenix.launcher.action.AUDIO_SOURCE -p com.phoenix.launcher --es source power
 */
class AudioSourceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val app = context.applicationContext as? PhoenixLauncherApp ?: return
        val source = intent.getStringExtra(EXTRA_SOURCE)?.lowercase()
        val profile = app.settings.value.vehicleProfile
        val commands = when (source) {
            SOURCE_AUX -> profile.audioSourceSelectCommands
            SOURCE_RADIO -> profile.audioSourceRadioCommands
            SOURCE_POWER -> profile.audioSourcePowerCommands
            else -> {
                Log.w(TAG, "audio source ignored: $source")
                return
            }
        }
        if (commands.isEmpty()) {
            Log.w(TAG, "audio source $source has no command on ${profile.id}")
            return
        }
        val pending = goAsync()
        app.appScope.launch {
            try {
                val connected = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                    app.toolkit.connectionState.first { it == ConnectionState.CONNECTED }
                }
                if (connected == null) {
                    Log.w(TAG, "audio source $source not sent; vehicle service not connected")
                    return@launch
                }
                val ok = app.sendSource(commands, "audio source $source")
                Log.i(TAG, "audio source $source sent=$ok")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "com.phoenix.launcher.action.AUDIO_SOURCE"
        const val EXTRA_SOURCE = "source"
        const val SOURCE_AUX = "aux"
        const val SOURCE_RADIO = "radio"
        const val SOURCE_POWER = "power"
        private const val CONNECT_TIMEOUT_MS = 8_000L
        private const val TAG = "PhoenixLauncher"
    }
}
