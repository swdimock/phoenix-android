package com.phoenix.hvacbar.overlay

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.phoenix.hvacbar.barApp
import com.phoenix.uitheme.LauncherHomeBroadcast
import com.phoenix.uitheme.PanelLaunch

/** Launcher foreground presence. A showing bar lights its HOME key while the launcher is on screen. */
class HomeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == PanelLaunch.WATCH) {
            @Suppress("DEPRECATION")
            val token = intent.getParcelableExtra<PendingIntent>(PanelLaunch.RETURN) ?: return
            if (token.creatorPackage != PanelLaunch.LAUNCHER || !token.isActivity || !token.isImmutable) return
            pending = token
            phone = intent.getStringExtra(PanelLaunch.MODE) == PanelLaunch.PHONE
            deadline = SystemClock.elapsedRealtime() + 3_000
            return
        }
        val visible = LauncherHomeBroadcast.visibleFrom(intent) ?: return
        context.barApp.settings.setLauncherHome(visible)
    }

    companion object {
        // Main-thread only, like BarService.applyPlacement. Do not cover unrelated vendor
        // activities (particularly the backup camera), or keep fighting the user's navigation.
        private var pending: PendingIntent? = null
        private var phone = false
        private var deadline = 0L

        internal fun matchesVendor(phone: Boolean, pkg: String?, activity: String?): Boolean =
            if (phone) pkg == "com.syu.bt" && activity?.startsWith("com.syu.bt.act.ActBt") == true
            else pkg == "com.syu.canbus" && activity?.endsWith(".PAFordCarSyncActi") == true

        fun recoverPanel(pkg: String?, activity: String?) {
            val token = pending ?: return
            if (SystemClock.elapsedRealtime() >= deadline) {
                pending = null
            } else if (matchesVendor(phone, pkg, activity)) {
                pending = null
                try {
                    token.send()
                } catch (_: PendingIntent.CanceledException) {
                    // The user left this panel before the vendor screen appeared.
                }
            }
        }
    }
}
