package com.phoenix.launcher.vehicle

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.phoenix.launcher.launcherApp

/**
 * Starts or stops a vehicle capture from adb, so a truck session does not depend on the Settings pane
 * being reachable under the stock climate overlay.
 *
 * adb shell am broadcast -a com.phoenix.launcher.action.CAPTURE -p com.phoenix.launcher --ez start true
 */
class CaptureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val app = context.applicationContext as? com.phoenix.launcher.PhoenixLauncherApp ?: return
        val start = intent.getBooleanExtra(EXTRA_START, true)
        if (start) {
            val file = app.recorder.start()
            Log.i(TAG, "capture start -> ${file?.absolutePath}")
        } else {
            app.recorder.stop()
            Log.i(TAG, "capture stopped")
        }
    }

    companion object {
        const val ACTION = "com.phoenix.launcher.action.CAPTURE"
        const val EXTRA_START = "start"
        private const val TAG = "PhoenixLauncher"
    }
}
