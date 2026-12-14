package com.phoenix.hvacbar.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.phoenix.hvacbar.R
import com.phoenix.hvacbar.barApp
import com.phoenix.hvacbar.steer.SteeringMediaRouter
import com.phoenix.hvacbar.ui.HvacBarRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Foreground service that keeps the climate bar drawn over everything at the bottom of the screen.
 * Sticky, so the system recreates it after `com.syu.ms` force-stops us on sleep.
 */
class BarService : Service() {

    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private var overlay: ComposeView? = null
    private var owner: OverlayLifecycleOwner? = null
    private val main = Handler(Looper.getMainLooper())
    private var lastPlacement = ""
    private var lastForeground: String? = null
    private val steerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val steering = SteeringMediaRouter(this, steerScope)
    private val pollPlacement = object : Runnable {
        override fun run() {
            applyPlacement()
            main.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "overlay permission missing; stopping")
            stopSelf()
            return START_NOT_STICKY
        }
        showOverlay()
        steering.start()
        return START_STICKY
    }

    override fun onDestroy() {
        steering.stop()
        steerScope.cancel()
        hideOverlay()
        super.onDestroy()
    }

    private fun showOverlay() {
        if (overlay != null) return
        val app = barApp
        val lifecycleOwner = OverlayLifecycleOwner().apply { onCreate() }
        val view = ComposeView(this).apply {
            lifecycleOwner.attachTo(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { HvacBarRoute(app.repository, app.settings) }
        }
        try {
            windowManager.addView(view, BarGeometry.overlayLayoutParams())
        } catch (e: RuntimeException) {
            Log.e(TAG, "could not add overlay window", e)
            lifecycleOwner.onDestroy()
            stopSelf()
            return
        }
        lifecycleOwner.onResume()
        overlay = view
        owner = lifecycleOwner
        main.removeCallbacks(pollPlacement)
        main.post(pollPlacement)
    }

    private fun hideOverlay() {
        main.removeCallbacks(pollPlacement)
        overlay?.let { view ->
            runCatching { windowManager.removeView(view) }
                .onFailure { Log.w(TAG, "removeView failed", it) }
        }
        owner?.onDestroy()
        overlay = null
        owner = null
    }

    private fun applyPlacement() {
        val view = overlay ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val foreground = foregroundPackage()
        steering.onForeground(foreground)
        val stockVisible = foreground != null &&
            foreground != packageName &&
            foreground != LAUNCHER_PACKAGE &&
            foreground != AA_PACKAGE
        if (!stockVisible && barApp.settings.collapsed.value) barApp.settings.setCollapsed(false)
        val collapsed = barApp.settings.collapsed.value
        val key = "$collapsed:$stockVisible:$foreground"
        if (key == lastPlacement) return
        // Hide the Phoenix bar while stock/vendor apps show the system HVAC NavigationBar, so
        // the two bars never stack or jump. Keep it pinned at the bottom for Phoenix & AA.
        view.visibility = if (stockVisible) View.GONE else View.VISIBLE
        if (!stockVisible) {
            BarGeometry.applyPlacement(params, collapsed, stockBarVisible = false)
            runCatching { windowManager.updateViewLayout(view, params) }
                .onSuccess { lastPlacement = key }
                .onFailure { Log.w(TAG, "could not move overlay", it) }
        } else {
            lastPlacement = key
        }
    }

    private fun foregroundPackage(): String? {
        val usage = getSystemService(UsageStatsManager::class.java) ?: return null
        val end = System.currentTimeMillis()
        val events = usage.queryEvents(end - 30 * 60_000L, end)
        val event = UsageEvents.Event()
        var last: String? = null
        var lastTime = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp >= lastTime) {
                last = event.packageName
                lastTime = event.timeStamp
            }
        }
        if (last != null) lastForeground = last
        return lastForeground
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_MIN,
            ),
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bar_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_text))
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "HvacBarService"
        private const val CHANNEL_ID = "bar"
        private const val NOTIFICATION_ID = 1
        private const val LAUNCHER_PACKAGE = "com.phoenix.launcher"
        private const val AA_PACKAGE = "com.andrerinas.headunitrevived"

        /** Starts (or re-shows) the bar. Safe to call repeatedly and from receivers. */
        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, BarService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "foreground start not allowed right now", e)
            }
        }
    }
}
