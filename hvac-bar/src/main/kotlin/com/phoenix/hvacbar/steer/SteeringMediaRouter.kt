package com.phoenix.hvacbar.steer

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.phoenix.fytipc.CanbusCodes
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.FordF150Profile
import com.phoenix.fytipc.steer.SteeringWheelKey
import com.phoenix.hvacbar.barApp
import com.phoenix.uitheme.HVAC_BAR_HEIGHT_PX
import com.phoenix.uitheme.PanelLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Routes steering-wheel media keys:
 * - Next / previous go to Android Auto while projection is in front; otherwise the factory tuner keeps them.
 * - MEDIA toggles between Android Auto (SYNC / AUX) and the Phoenix radio panel.
 */
class SteeringMediaRouter(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    enum class MediaTarget { AA, FM }

    private var job: Job? = null
    private var displayJob: Job? = null
    private var sourceJob: Job? = null
    private var toggleJob: Job? = null
    private var lastForeground: String? = null
    private var lastObservedForeground: String? = null
    private var displayText: String = ""
    private var sourceName: String = ""
    private var currentTarget: MediaTarget? = null

    fun start() {
        if (job?.isActive == true) return
        onForeground(foregroundPackage())
        displayJob = scope.launch {
            context.barApp.toolkit.module(Modules.CANBUS)
                .updates(DISPLAY_TEXT)
                .retryWhen { cause, _ ->
                    Log.w(TAG, "source display subscription failed; retrying", cause)
                    delay(2_000)
                    true
                }
                .collect { update ->
                    val next = update.strings?.firstOrNull()?.trim().orEmpty()
                    if (next != displayText) Log.i(TAG, "display $displayText -> $next source=$sourceName")
                    displayText = next
                }
        }
        sourceJob = scope.launch {
            context.barApp.toolkit.module(Modules.CANBUS)
                .updates(SOURCE_NAME)
                .retryWhen { cause, _ ->
                    Log.w(TAG, "source name subscription failed; retrying", cause)
                    delay(2_000)
                    true
                }
                .collect { update ->
                    val next = update.strings?.firstOrNull()?.trim().orEmpty()
                    if (next != sourceName) Log.i(TAG, "source $sourceName -> $next display=$displayText")
                    sourceName = next
                }
        }
        job = scope.launch {
            context.barApp.toolkit.module(Modules.CANBUS)
                .updates(CanbusCodes.U_CANBUS_FRAME_TO_UI)
                .retryWhen { cause, _ ->
                    Log.w(TAG, "steering frame subscription failed; retrying", cause)
                    delay(2_000)
                    true
                }
                .collect { update ->
                    val key = SteeringWheelKey.pressedKey(update.ints) ?: return@collect
                    val command = SteeringWheelKey.mediaCommand(key) ?: return@collect
                    val foreground = foregroundPackage()
                    if (key == SteeringWheelKey.MEDIA) {
                        val target = decideMediaTarget(
                            foreground = foreground,
                            lastObservedForeground = lastObservedForeground,
                            toggleInFlight = toggleJob?.isActive == true,
                            currentTarget = currentTarget,
                            sourceName = sourceName,
                            displayText = displayText,
                        )
                        Log.i(
                            TAG,
                            "MEDIA press -> $target; source=$sourceName display=$displayText " +
                                "foreground=$foreground prev=$lastObservedForeground",
                        )
                        onForeground(foreground)
                        when (target) {
                            MediaTarget.FM -> switchToFmRadio()
                            MediaTarget.AA -> switchToAndroidAuto()
                            null -> Unit
                        }
                        return@collect
                    }
                    onForeground(foreground)
                    if (foreground != AA_PACKAGE) return@collect
                    send(command)
                }
        }
    }

    fun stop() {
        toggleJob?.cancel()
        toggleJob = null
        displayJob?.cancel()
        displayJob = null
        sourceJob?.cancel()
        sourceJob = null
        job?.cancel()
        job = null
    }

    fun onForeground(foreground: String?) {
        if (foreground != null && foreground != context.packageName) {
            lastObservedForeground = foreground
        }
    }

    /** Let the factory source activity settle before opening Phoenix. Only the router tunes here. */
    private fun switchToFmRadio() {
        toggleJob?.cancel()
        currentTarget = MediaTarget.FM
        toggleJob = scope.launch {
            delay(FM_SETTLE_MS)
            var presses = 0
            while (presses < MAX_FM_PRESSES && !isFmSource(sourceName)) {
                val beforeSource = sourceName
                val beforeDisplay = displayText
                Log.i(TAG, "MEDIA->FM source is $beforeSource display=$beforeDisplay; sending AM/FM")
                sendCommands(FordF150Profile.audioSourceRadioCommands, "AM/FM")
                presses++
                waitForSourceChange(beforeSource, beforeDisplay, SOURCE_CHANGE_TIMEOUT_MS)
                delay(AFTER_CHANGE_SETTLE_MS)
            }
            Log.i(
                TAG,
                "MEDIA switched to FM; source=$sourceName display=$displayText presses=$presses foreground=${foregroundPackage()}",
            )
            val foreground = foregroundPackage()
            if (canShowRadio(foreground)) {
                runCatching { context.startActivity(PanelLaunch.intent(PanelLaunch.RADIO)) }
                    .onFailure { Log.w(TAG, "Phoenix Radio unavailable", it) }
            }
        }
    }

    /**
     * Returns to Android Auto and puts the factory ACM back on SYNC / AUX.
     * Pressing AUX once from a non-SYNC source enters SYNC; pressing AUX while already on SYNC
     * cycles into jukebox, so SYNC (even while briefly displaying BT) is left alone to settle.
     */
    private fun switchToAndroidAuto() {
        toggleJob?.cancel()
        currentTarget = MediaTarget.AA
        launchAndroidAuto()
        toggleJob = scope.launch {
            val settleUntil = SystemClock.uptimeMillis() + AA_SETTLE_MS
            while (SystemClock.uptimeMillis() < settleUntil) {
                if (foregroundPackage() != AA_PACKAGE) launchAndroidAuto()
                delay(150)
            }
            var auxPresses = 0
            if (needsAuxPress(sourceName, displayText)) {
                auxPresses += pressAuxOnce()
                launchAndroidAuto()
            }
            val watchUntil = SystemClock.uptimeMillis() + AA_WATCH_MS
            val retryAt = SystemClock.uptimeMillis() + AUX_RETRY_AFTER_MS
            while (SystemClock.uptimeMillis() < watchUntil) {
                delay(WATCH_CHECK_MS)
                if (foregroundPackage() != AA_PACKAGE) launchAndroidAuto()
                if (
                    auxPresses < MAX_AUX_PRESSES &&
                    SystemClock.uptimeMillis() >= retryAt &&
                    needsAuxPress(sourceName, displayText)
                ) {
                    auxPresses += pressAuxOnce()
                    launchAndroidAuto()
                }
            }
            if (foregroundPackage() != AA_PACKAGE) launchAndroidAuto()
            Log.i(
                TAG,
                "MEDIA switched to Android Auto; source=$sourceName display=$displayText presses=$auxPresses foreground=${foregroundPackage()}",
            )
        }
    }

    private suspend fun pressAuxOnce(): Int {
        val beforeSource = sourceName
        val beforeDisplay = displayText
        Log.i(TAG, "MEDIA->AA source is $beforeSource display=$beforeDisplay; selecting AUX")
        sendCommands(FordF150Profile.audioSourceSelectCommands, "AUX")
        waitForSourceChange(beforeSource, beforeDisplay, SOURCE_CHANGE_TIMEOUT_MS)
        delay(AFTER_CHANGE_SETTLE_MS)
        return 1
    }

    private suspend fun waitForSourceChange(beforeSource: String, beforeDisplay: String, timeoutMs: Long) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (sourceName != beforeSource || displayText != beforeDisplay) return
            delay(100)
        }
    }

    // A rapid second MEDIA key may cancel the toggle, but never strand a SYNC key down.
    private suspend fun sendCommands(commands: List<ModuleCommand>, label: String) = withContext(NonCancellable) {
        val toolkit = context.barApp.toolkit
        commands.forEachIndexed { index, command ->
            if (index > 0) delay(SOURCE_HOLD_MS)
            try {
                toolkit.module(command.module).cmd(command)
            } catch (t: Throwable) {
                Log.w(TAG, "$label select failed: $command", t)
            }
        }
    }

    private fun launchAndroidAuto() {
        val projection = Intent().setClassName(AA_PACKAGE, PROJECTION_ACTIVITY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        try {
            context.startActivity(projection)
            return
        } catch (t: Throwable) {
            Log.w(TAG, "could not bring Android Auto projection forward", t)
        }
        val intent = context.packageManager.getLaunchIntentForPackage(AA_PACKAGE) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.putExtra("phoenix.inset_bottom", HVAC_BAR_HEIGHT_PX)
        intent.putExtra("phoenix.dpi", 320)
        intent.putExtra("phoenix.home_button", false)
        try {
            context.startActivity(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "could not return to Android Auto", t)
        }
    }

    private fun send(command: String) {
        val intent = Intent(EXTERNAL_COMMAND).apply {
            setPackage(AA_PACKAGE)
            putExtra("command", command)
        }
        context.sendBroadcast(intent)
        Log.i(TAG, "steering $command sent to Android Auto")
    }

    private fun foregroundPackage(): String? {
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return lastForeground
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

    companion object {
        private const val TAG = "HvacBarSteer"
        internal const val AA_PACKAGE = "com.andrerinas.headunitrevived"
        internal const val LAUNCHER_PACKAGE = PanelLaunch.LAUNCHER
        internal const val RADIO_PACKAGE = "com.syu.radio"
        internal const val SOURCE_PACKAGE = "com.syu.canbus"
        private const val PROJECTION_ACTIVITY = "com.andrerinas.openheadunit.aap.AapProjectionActivity"
        private const val EXTERNAL_COMMAND = "com.syu.ms.action.external_command"
        private const val DISPLAY_TEXT = 142
        private const val SOURCE_NAME = 129
        private const val FM_SETTLE_MS = 900L
        private const val AA_SETTLE_MS = 900L
        private const val AA_WATCH_MS = 5_000L
        private const val WATCH_CHECK_MS = 350L
        private const val AUX_RETRY_AFTER_MS = 2_000L
        private const val SOURCE_CHANGE_TIMEOUT_MS = 1_500L
        private const val AFTER_CHANGE_SETTLE_MS = 250L
        private const val MAX_FM_PRESSES = 3
        private const val MAX_AUX_PRESSES = 2
        private const val SOURCE_HOLD_MS = 200L
        private val MEDIA_SCREENS = setOf(RADIO_PACKAGE, SOURCE_PACKAGE)

        internal fun canShowRadio(foreground: String?): Boolean =
            foreground == AA_PACKAGE || foreground == LAUNCHER_PACKAGE || foreground in MEDIA_SCREENS

        internal fun isFmSource(sourceName: String): Boolean =
            sourceName.trim().startsWith("FM", ignoreCase = true)

        internal fun isSyncSource(sourceName: String): Boolean =
            sourceName.trim().equals("SYNC", ignoreCase = true)

        internal fun isAuxDisplay(displayText: String): Boolean =
            displayText.trim().contains("AUX", ignoreCase = true)

        /**
         * AUX is needed only when the ACM is not already on SYNC / AUX (and not OFF).
         * Pressing AUX while already on SYNC moves the truck to jukebox; SYNC/BT settles to AUX on its own.
         */
        internal fun needsAuxPress(sourceName: String, displayText: String): Boolean {
            if (isAuxDisplay(displayText)) return false
            val source = sourceName.trim()
            if (source.equals("OFF", ignoreCase = true)) return false
            if (isSyncSource(source)) return false
            return true
        }

        internal fun decideMediaTarget(
            foreground: String?,
            lastObservedForeground: String?,
            toggleInFlight: Boolean,
            currentTarget: MediaTarget?,
            sourceName: String,
            displayText: String,
        ): MediaTarget? {
            if (toggleInFlight && currentTarget != null) {
                return if (currentTarget == MediaTarget.FM) MediaTarget.AA else MediaTarget.FM
            }
            if (foreground == AA_PACKAGE) return MediaTarget.FM
            if (foreground in MEDIA_SCREENS) {
                // `com.syu.ms` can start `ActRadio` or `PAFordCarSyncActi` milliseconds ahead of
                // the CANBUS key frame. If the user was just on AA, treat this press as AA -> FM.
                if (lastObservedForeground == AA_PACKAGE) return MediaTarget.FM
                return MediaTarget.AA
            }
            if (foreground == LAUNCHER_PACKAGE) {
                return if (isSyncSource(sourceName) || isAuxDisplay(displayText)) {
                    MediaTarget.FM
                } else {
                    MediaTarget.AA
                }
            }
            return null
        }
    }
}
