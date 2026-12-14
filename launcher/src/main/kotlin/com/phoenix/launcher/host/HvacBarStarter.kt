package com.phoenix.launcher.host

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Keeps `com.phoenix.hvacbar` running after cold boot and overnight sleep.
 *
 * `com.syu.ms` force-stops third-party packages on ACC off. Once stopped, Android drops implicit
 * `BOOT_COMPLETED` / `ACCON` broadcasts for `com.phoenix.hvacbar`. Because Phoenix Launcher is the
 * system HOME app, it is always relaunched on wake/boot and can pull `com.phoenix.hvacbar` back out
 * of the stopped state via:
 * 1. An explicit `SHOW` broadcast with [Intent.FLAG_INCLUDE_STOPPED_PACKAGES] (works even while
 *    another app is in front, since `hvac-bar` holds `SYSTEM_ALERT_WINDOW`).
 * 2. A gated foreground launch of `com.phoenix.hvacbar/.MainActivity` (translucent, finishes
 *    immediately after calling `BarService.start`) on `MainActivity.onResume`.
 */
object HvacBarStarter {
    private const val TAG = "HvacBarStarter"
    const val PACKAGE = "com.phoenix.hvacbar"
    const val MAIN_ACTIVITY = "com.phoenix.hvacbar.MainActivity"
    const val ACTION_SHOW = "com.phoenix.hvacbar.action.SHOW"

    fun showBroadcastIntent(): Intent = Intent(ACTION_SHOW)
        .setPackage(PACKAGE)
        .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)

    fun activityIntent(): Intent = Intent()
        .setComponent(ComponentName(PACKAGE, MAIN_ACTIVITY))
        .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)

    /** Wakes `com.phoenix.hvacbar` via explicit broadcast. Safe to call from any context. */
    fun requestShow(context: Context, reason: String) {
        try {
            context.sendBroadcast(showBroadcastIntent())
            Log.i(TAG, "sent HVAC bar SHOW broadcast ($reason)")
        } catch (t: Throwable) {
            Log.w(TAG, "failed to send HVAC bar SHOW broadcast ($reason)", t)
        }
    }

    /** Launches `com.phoenix.hvacbar/.MainActivity` from a foreground Activity to guarantee FGS start. */
    fun ensureFromActivity(context: Context, reason: String): Boolean {
        return try {
            context.startActivity(activityIntent())
            Log.i(TAG, "launched HVAC bar MainActivity ($reason)")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "could not launch HVAC bar MainActivity ($reason)", t)
            false
        }
    }
}

/**
 * Pure-Kotlin gate preventing `MainActivity.onResume` from launching `hvac-bar` in a loop.
 * Armed on process start and re-armed on sleep/wake; cooldown guarantees a rapid pause/resume
 * from launching the translucent `hvac-bar` activity can never re-trigger immediately.
 */
class HvacBarEnsureGate(private val cooldownMs: Long = DEFAULT_COOLDOWN_MS) {
    private var armed = true
    private var lastTriggeredAtMs: Long? = null

    @Synchronized
    fun arm() {
        armed = true
    }

    @Synchronized
    fun consume(nowMs: Long): Boolean {
        if (!armed) return false
        val previous = lastTriggeredAtMs
        if (previous != null && nowMs - previous < cooldownMs) return false
        armed = false
        lastTriggeredAtMs = nowMs
        return true
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 5_000L
    }
}
