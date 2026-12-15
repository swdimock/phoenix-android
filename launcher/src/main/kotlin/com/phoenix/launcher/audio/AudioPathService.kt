package com.phoenix.launcher.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.phoenix.launcher.R
import com.phoenix.launcher.launcherApp
import kotlinx.coroutines.launch

/**
 * Keeps the launcher alive and mirrors the application-owned audio path. Only a system-initiated sticky
 * restart needs to start audio here. An ordinary request may arrive after ignition off and must not
 * undo the reset or bypass the next wake delay.
 */
class AudioPathService : LifecycleService() {

    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var promoted = false

    override fun onCreate() {
        super.onCreate()
        val createdAt = SystemClock.elapsedRealtime()
        val machine = launcherApp.audioPath
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.audio_channel_name), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.audio_channel_description) },
        )
        try {
            startForeground(NOTIFICATION_ID, notification(machine.state.value))
        } catch (e: IllegalStateException) {
            // The activity can lose foreground eligibility between the request and this callback.
            Log.w(TAG, "Audio service promotion denied; audio continues in the app", e)
            stopSelf()
            return
        } catch (e: SecurityException) {
            Log.w(TAG, "Audio service promotion not permitted; audio continues in the app", e)
            stopSelf()
            return
        }
        promoted = true
        Log.i(TAG, "Foreground in ${SystemClock.elapsedRealtime() - createdAt} ms; audio=${machine.state.value}")
        lifecycleScope.launch {
            machine.state.collect { notifications.notify(NOTIFICATION_ID, notification(it)) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!promoted) return START_NOT_STICKY
        if (intent == null) {
            launcherApp.audioPath.start()
        } else {
            val now = SystemClock.elapsedRealtime()
            Log.i(TAG, "Service request handled in ${now - intent.getLongExtra(EXTRA_REQUEST_TIME, now)} ms")
        }
        return START_STICKY
    }

    private fun notification(state: AudioPathState): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_audio)
            .setContentTitle("Phoenix audio path")
            .setContentText(state.label)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .build()

    companion object {
        private const val TAG = "AudioPathService"
        private const val CHANNEL_ID = "audio_path"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_REQUEST_TIME = "requested_at"

        /**
         * The launcher and service share a main thread. A regular start avoids arming the foreground
         * promotion deadline while Compose is still drawing. A background wake may be refused; the
         * activity retries when visible. Never fall back to startForegroundService here.
         */
        fun ensureRunning(context: Context) {
            val intent = Intent(context, AudioPathService::class.java)
                .putExtra(EXTRA_REQUEST_TIME, SystemClock.elapsedRealtime())
            try {
                context.startService(intent)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Audio service deferred until launcher is visible", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Audio service start not permitted", e)
            }
        }
    }
}

/** Human-readable status, shown in the status chip and notification. */
val AudioPathState.label: String
    get() = when (this) {
        AudioPathState.WAITING -> "Audio: waiting for vehicle\u2026"
        AudioPathState.SELECTING -> "Audio: selecting source\u2026"
        AudioPathState.READY -> "Audio: ready"
        AudioPathState.FAILED -> "Audio: no vehicle signal, proceeding"
    }
