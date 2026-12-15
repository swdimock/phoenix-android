package com.phoenix.launcher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.phoenix.fytipc.CanbusCodes
import com.phoenix.fytipc.ConnectionState
import com.phoenix.fytipc.FytToolkit
import com.phoenix.fytipc.MainCodes
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.bt.BtCallState
import com.phoenix.fytipc.profile.FordF150Profile
import com.phoenix.launcher.host.AaAutoLaunchGate
import com.phoenix.launcher.host.HvacBarEnsureGate
import com.phoenix.launcher.host.HvacBarStarter
import com.phoenix.launcher.host.PackageAaHost
import com.phoenix.launcher.audio.AudioPathBroadcasts
import com.phoenix.launcher.audio.AudioPathConfig
import com.phoenix.launcher.audio.AudioPathService
import com.phoenix.launcher.audio.AudioPathStateMachine
import com.phoenix.launcher.phone.PhoneRepository
import com.phoenix.launcher.radio.RadioRepository
import com.phoenix.launcher.settings.DataStoreSettingsRepository
import com.phoenix.launcher.settings.LauncherSettings
import com.phoenix.launcher.settings.SettingsRepository
import com.phoenix.launcher.ui.theme.ThemeRepository
import com.phoenix.launcher.update.GithubReleasesUpdater
import com.phoenix.launcher.update.SelfUpdater
import com.phoenix.launcher.update.UpdateAsset
import com.phoenix.launcher.update.receiverPhoenixVersion
import com.phoenix.launcher.vehicle.CaptureRecorder
import com.phoenix.launcher.vehicle.DashboardState
import com.phoenix.launcher.vehicle.UnavailableToolkit
import com.phoenix.launcher.vehicle.VehicleDiagnostics
import com.phoenix.launcher.vehicle.retryForever
import com.phoenix.launcher.vehicle.trySend
import com.phoenix.launcher.vehicle.updatesOf
import com.phoenix.uitheme.AccentPreset
import com.phoenix.uitheme.PanelLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Process-wide object graph. The toolkit connection, settings and the audio-path state machine are created
 * once here and shared by the activity, the foreground service and the system-event receiver, so they are
 * rebuilt correctly after the vendor service force-stops us.
 */
class PhoenixLauncherApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** One automatic AA receiver launch per process; see [AaAutoLaunchGate]. */
    val aaAutoLaunch = AaAutoLaunchGate()

    // Wake launches can happen without a dashboard activity.
    val themeRepository by lazy { ThemeRepository(this) }
    lateinit var accentPreset: StateFlow<AccentPreset>
        private set

    /** Ensures `com.phoenix.hvacbar` is revived on boot and after every sleep/wake without looping. */
    val hvacBarEnsure = HvacBarEnsureGate()

    lateinit var toolkit: FytToolkit
        private set
    val radio by lazy { RadioRepository(appScope, toolkit, settings, dashboard, ::send) }
    lateinit var phone: PhoneRepository
        private set
    private var tunerRequested = false
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var settings: StateFlow<LauncherSettings>
        private set
    lateinit var audioPath: AudioPathStateMachine
        private set
    val diagnostics by lazy { VehicleDiagnostics(appScope, toolkit, ::logW) }
    val recorder by lazy {
        CaptureRecorder(appScope, toolkit, { getExternalFilesDir("captures") }, { settings.value.vehicleProfile }, ::logW)
    }
    val updater: SelfUpdater by lazy {
        GithubReleasesUpdater(this, BuildConfig.UPDATE_OWNER, BuildConfig.UPDATE_REPO, BuildConfig.VERSION_NAME, UpdateAsset.LAUNCHER)
    }
    val hvacBarUpdater: SelfUpdater by lazy {
        GithubReleasesUpdater(
            this,
            BuildConfig.UPDATE_OWNER,
            BuildConfig.UPDATE_REPO,
            currentVersionProvider = { installedHvacBarVersion() ?: "0.0.0" },
            target = UpdateAsset.HVAC_BAR,
        )
    }

    val receiverUpdater: SelfUpdater by lazy {
        GithubReleasesUpdater(
            this,
            BuildConfig.UPDATE_OWNER,
            BuildConfig.UPDATE_REPO,
            currentVersionProvider = { receiverPhoenixVersion(installedReceiverVersion()) },
            target = UpdateAsset.RECEIVER,
        )
    }

    fun installedHvacBarVersion(): String? = installedVersion(HvacBarStarter.PACKAGE)

    // The distributed APK is always Open Headunit, even if AUTO opens a custom package.
    fun installedReceiverVersion(): String? = installedVersion(LauncherSettings.DEFAULT_AA_RECEIVER_PACKAGE)

    private fun installedVersion(packageName: String): String? = runCatching {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull()

    override fun onCreate() {
        super.onCreate()
        // The native game service must not start a second vehicle client or boot audio job.
        if (Application.getProcessName() == "$packageName:doom") return
        toolkit = try {
            FytToolkit.connect(this)
        } catch (t: Throwable) {
            Log.e(TAG, "FytToolkit.connect failed; running without vehicle IPC", t)
            UnavailableToolkit
        }
        settingsRepository = DataStoreSettingsRepository.create(this)
        accentPreset = themeRepository.preset.stateIn(appScope, SharingStarted.Eagerly, AccentPreset.DEFAULT)
        settings = settingsRepository.settings.stateIn(appScope, SharingStarted.Eagerly, LauncherSettings.platformDefaults())
        phone = PhoneRepository(appScope, toolkit)
        audioPath = AudioPathStateMachine(
            scope = appScope,
            config = {
                val s = settingsRepository.settings.first()
                AudioPathConfig(s.vehicleProfile, s.audioReadyTimeoutMs)
            },
            readinessUpdates = { toolkit.updatesOf(Modules.CANBUS, *it.audioReadinessCodes.toIntArray()) },
            sendCommand = { send(it, "audio source select") },
            onTransition = { AudioPathBroadcasts.send(this, it.audioReady, settings.value.aaReceiverPackage) },
            log = ::logTiming,
            shouldSelectSource = { !tunerRequested && !phone.state.value.inCall && needsAuxPress(sourceName, displayText) },
        )
        registerSystemEvents()
        restartAudioPathOnRebind()
        observeDashboard()
        observeCalls()
        HvacBarStarter.requestShow(this, "app start")
        logTiming("application ready")
    }

    internal fun logTiming(message: String) {
        Log.i(TAG, "$message (process +${SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()} ms)")
    }

    private fun observeCalls() {
        appScope.launch {
            // Number, timer and contact updates must never reopen a dismissed panel.
            phone.state.map { it.callState }.distinctUntilChanged().collect { call ->
                if (shouldOpenPhone(call, projecting.value)) {
                    cancelAutomaticLaunch()
                    PanelLaunch.watch(this@PhoenixLauncherApp, PanelLaunch.PHONE)
                    runCatching { startActivity(PanelLaunch.intent(PanelLaunch.PHONE)) }
                        .onFailure { logW("Could not open incoming call panel") }
                }
            }
        }
    }

    fun cancelAutomaticLaunch() {
        aaAutoLaunch.cancel()
        wakeLaunchJob?.cancel()
    }

    fun keepTuner() { tunerRequested = true }
    fun allowAux() { tunerRequested = false }

    private val _dashboard = MutableStateFlow(DashboardState())
    val dashboard = _dashboard.asStateFlow()
    private val sourceName get() = dashboard.value.source
    private val displayText get() = dashboard.value.display

    // Cold start may happen after the ignition broadcast. Use launcher startup until the next ACC cycle.
    private val _tripStart = MutableStateFlow<Long?>(SystemClock.elapsedRealtime())
    val tripStart = _tripStart.asStateFlow()
    private val _projecting = MutableStateFlow(false)
    val projecting = _projecting.asStateFlow()

    private fun observeDashboard() {
        appScope.launch {
            merge(
                toolkit.updatesOf(
                    Modules.CANBUS, FordF150Profile.SOURCE_NAME, FordF150Profile.DISPLAY_TEXT,
                    FordF150Profile.VOLUME, CanbusCodes.U_GPS_ANGLE,
                ).retryForever(2_000),
                toolkit.updatesOf(Modules.MAIN, MainCodes.U_TEMP_OUT).retryForever(2_000),
            ).collect { event ->
                _dashboard.update { it.receive(event, settings.value.vehicleProfile) }
            }
        }
    }

    /**
     * Selects AUX only when the factory ACM is not already on SYNC / AUX (or OFF).
     * Pressing AUX while already on SYNC moves the truck to jukebox.
     */
    suspend fun selectAuxIfNeeded(commands: List<ModuleCommand>, note: String): Boolean {
        if (commands.isEmpty()) return false
        if (!needsAuxPress(sourceName, displayText)) {
            Log.i(TAG, "$note: already on source=$sourceName display=$displayText; skipping AUX press")
            return false
        }
        Log.i(TAG, "$note: source=$sourceName display=$displayText; selecting AUX")
        sendSource(commands, note)
        return true
    }

    /**
     * Steps the factory AM/FM button until an FM band is active. `com.syu.ms` opens the factory
     * source screen automatically on the source change, without needing the disabled `com.syu.radio` app.
     */
    suspend fun selectFmRadio(commands: List<ModuleCommand>, note: String, watch: () -> Unit) {
        if (commands.isEmpty()) return
        // The first cached CAN frame can arrive before the control connection is ready.
        // Wait for both, then check the live band so opening the controls never cycles it.
        withTimeoutOrNull(4_000) {
            radio.enabled.first { it }
            dashboard.first { it.source.isNotBlank() }
        } ?: return
        if (dashboard.value.band != null) return
        var presses = 0
        while (presses < MAX_FM_PRESSES && !isFmSource(sourceName) && radio.enabled.value && !phone.state.value.inCall) {
            val beforeSource = sourceName
            val beforeDisplay = displayText
            Log.i(TAG, "$note: source=$beforeSource display=$beforeDisplay; sending AM/FM")
            watch()
            if (!sendSource(commands, note)) return
            presses++
            val deadline = SystemClock.uptimeMillis() + SOURCE_CHANGE_TIMEOUT_MS
            while (SystemClock.uptimeMillis() < deadline && sourceName == beforeSource && displayText == beforeDisplay) {
                delay(100)
            }
            delay(AFTER_CHANGE_SETTLE_MS)
        }
    }

    /** Sends a vendor command, records it if a capture is running, and never throws. */
    suspend fun send(command: ModuleCommand, note: String? = null): Boolean {
        recorder.recordCommand(command, note)
        return toolkit.trySend(command) { logW("command $command failed: $it") }
    }

    /**
     * Sends a SYNC button sequence. A press is followed by its release after
     * [AudioPathStateMachine.SOURCE_BUTTON_HOLD_MS].
     */
    suspend fun sendSource(commands: List<ModuleCommand>, note: String): Boolean = withContext(NonCancellable) {
        var ok = true
        commands.forEachIndexed { index, command ->
            if (index > 0) delay(AudioPathStateMachine.SOURCE_BUTTON_HOLD_MS)
            ok = send(command, note) && ok
        }
        ok
    }

    private var wakeJob: Job? = null
    private var wakeLaunchJob: Job? = null

    /** Applies screen and ignition events. ACC on selects AUX again after the amp has had time to wake. */
    fun onSystemEvent(action: String?) {
        Log.i(TAG, "system event $action")
        when {
            action == Intent.ACTION_SCREEN_ON -> {
                hvacBarEnsure.arm()
                HvacBarStarter.requestShow(this, "screen on")
                audioPath.start()
                AudioPathService.ensureRunning(this)
            }
            AudioPathBroadcasts.isAccOn(action) -> {
                allowAux()
                _tripStart.value = SystemClock.elapsedRealtime()
                hvacBarEnsure.arm()
                HvacBarStarter.requestShow(this, "acc on")
                scheduleWakeSelect()
            }
            action == Intent.ACTION_SCREEN_OFF || AudioPathBroadcasts.isAccOff(action) -> {
                if (AudioPathBroadcasts.isAccOff(action)) {
                    _tripStart.value = null
                    _projecting.value = false
                }
                hvacBarEnsure.arm()
                wakeJob?.cancel()
                wakeLaunchJob?.cancel()
                audioPath.reset()
            }
        }
    }

    private fun scheduleWakeSelect() {
        wakeJob?.cancel()
        wakeLaunchJob?.cancel()
        audioPath.reset()
        wakeJob = appScope.launch {
            delay(WAKE_SELECT_DELAY_MS)
            HvacBarStarter.requestShow(this@PhoenixLauncherApp, "acc wake")
            audioPath.restart()
            AudioPathService.ensureRunning(this@PhoenixLauncherApp)
        }
        wakeLaunchJob = appScope.launch {
            delay(WAKE_AA_LAUNCH_DELAY_MS)
            launchReceiverAfterWake()
        }
    }

    /** Opens Android Auto after the phone has had time to return to the USB bus. */
    private fun launchReceiverAfterWake() {
        val host = PackageAaHost(this, { settings.value }, { audioPath.state.value.audioReady }, { accentPreset.value })
        if (!host.isInstalled() || tunerRequested || phone.state.value.inCall) return
        val started = host.launch()
        Log.i(TAG, "wake Android Auto launch started=$started")
    }

    private fun registerSystemEvents() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(AudioPathBroadcasts.ACTION_ACC_ON)
            addAction(AudioPathBroadcasts.ACTION_ACC_OFF)
            addAction(AudioPathBroadcasts.ACTION_GLSX_ACC_ON)
            addAction(AudioPathBroadcasts.ACTION_FYT_ACC_ON)
            addAction(AudioPathBroadcasts.ACTION_GLSX_ACC_OFF)
            addAction(AudioPathBroadcasts.ACTION_FYT_ACC_OFF)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                onSystemEvent(intent.action)
            }
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        // Open Headunit's session-state broadcast is advisory. Only a user tap issues a media command.
        val projection = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                _projecting.value = intent.getStringExtra("state") == "projecting"
            }
        }
        ContextCompat.registerReceiver(
            this, projection, IntentFilter("${LauncherSettings.DEFAULT_AA_RECEIVER_PACKAGE}.SESSION_STATE"),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    /** ARCHITECTURE.md: Ready -> Waiting when com.syu.ms rebinds. */
    private fun restartAudioPathOnRebind() {
        appScope.launch {
            var everConnected = false
            var lost = false
            toolkit.connectionState.collect { state ->
                if (state == ConnectionState.CONNECTED) {
                    if (lost) {
                        Log.i(TAG, "vehicle service rebound; restarting audio path")
                        audioPath.restart()
                    }
                    everConnected = true
                    lost = false
                } else if (everConnected) {
                    lost = true
                    _dashboard.value = DashboardState()
                }
            }
        }
    }

    private fun logW(message: String) {
        Log.w(TAG, message)
    }

    companion object {
        private const val TAG = "PhoenixLauncher"

        /**
         * Delay after ignition on before selecting AUX. On this truck the amp mute was released about
         * 5 seconds after ACC on.
         */
        const val WAKE_SELECT_DELAY_MS = 6_000L

        /**
         * The phone reappears on USB about 12 seconds after ACC on. Launching then lets the
         * receiver open the accessory that is already attached.
         */
        const val WAKE_AA_LAUNCH_DELAY_MS = 16_000L

        private const val MAX_FM_PRESSES = 3
        private const val SOURCE_CHANGE_TIMEOUT_MS = 1_500L
        private const val AFTER_CHANGE_SETTLE_MS = 250L

        internal fun shouldOpenPhone(call: BtCallState, projecting: Boolean): Boolean =
            call == BtCallState.RING && !projecting

        internal fun isFmSource(sourceName: String): Boolean =
            sourceName.trim().startsWith("FM", ignoreCase = true)

        internal fun needsAuxPress(sourceName: String, displayText: String): Boolean {
            if (displayText.trim().contains("AUX", ignoreCase = true)) return false
            val source = sourceName.trim()
            if (source.equals("OFF", ignoreCase = true)) return false
            if (source.equals("SYNC", ignoreCase = true)) return false
            return true
        }
    }
}

/** The process-wide [PhoenixLauncherApp]. */
val Context.launcherApp: PhoenixLauncherApp get() = applicationContext as PhoenixLauncherApp
