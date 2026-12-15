package com.phoenix.uitheme

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** Shared by the HOME activity and the HVAC overlay. No vehicle commands in navigation intents. */
object PanelLaunch {
    const val LAUNCHER = "com.phoenix.launcher"
    const val MODE = "phoenix.mode"
    const val RADIO = "RADIO"
    const val PHONE = "PHONE"
    const val WATCH = "com.phoenix.launcher.action.WATCH_PANEL"
    const val RETURN = "return"
    private const val BAR = "com.phoenix.hvacbar"

    fun intent(mode: String?) = Intent()
        .setClassName(LAUNCHER, "$LAUNCHER.MainActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(MODE, mode)

    // The overlay already tracks the foreground app. Give it a short-lived, single-use
    // return path in case the source change brings the factory controls over our panel.
    fun watch(context: Context, mode: String?) {
        val token = PendingIntent.getActivity(
            context, 0, intent(mode),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_CANCEL_CURRENT,
        )
        context.sendBroadcast(
            Intent(WATCH).setClassName(BAR, "$BAR.overlay.HomeReceiver")
                .putExtra(RETURN, token).putExtra(MODE, mode),
        )
    }

    fun cancel(context: Context) {
        PendingIntent.getActivity(
            context, 0, intent(null),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_NO_CREATE,
        )?.cancel()
    }
}
