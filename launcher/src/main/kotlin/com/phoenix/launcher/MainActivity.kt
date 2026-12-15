package com.phoenix.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.phoenix.launcher.audio.AudioPathService
import com.phoenix.launcher.host.AaLaunchExtras
import com.phoenix.launcher.host.AaHost
import com.phoenix.launcher.doom.DoomPane
import com.phoenix.launcher.host.HvacBarStarter
import com.phoenix.launcher.host.PackageAaHost
import com.phoenix.launcher.mode.LauncherMode
import com.phoenix.launcher.mode.LauncherViewModel
import com.phoenix.launcher.phone.PhonePane
import com.phoenix.launcher.radio.RadioPane
import com.phoenix.launcher.settings.AaTransport
import com.phoenix.launcher.settings.LauncherSettings
import com.phoenix.launcher.ui.Dashboard
import com.phoenix.launcher.ui.DiagnosticsSection
import com.phoenix.launcher.ui.DiagnosticsUi
import com.phoenix.launcher.ui.LauncherScreen
import com.phoenix.launcher.ui.SettingsActions
import com.phoenix.launcher.ui.SettingsScreen
import com.phoenix.launcher.ui.SplashOverlay
import com.phoenix.launcher.ui.theme.LauncherTheme
import com.phoenix.uitheme.LauncherHomeBroadcast
import com.phoenix.uitheme.PanelLaunch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** HOME dashboard and in-process panels. Only Android Auto launches an external app. */
class MainActivity : ComponentActivity() {

    private val app get() = launcherApp
    private val viewModel: LauncherViewModel by viewModels { LauncherViewModel.factory(launcherApp.settingsRepository) }

    private val aaHost: AaHost by lazy {
        PackageAaHost(this, { app.settings.value }, { app.audioPath.state.value.audioReady }, { app.accentPreset.value })
    }

    /** Recheck companion app versions after returning from the installer. */
    private val resumeTick = mutableIntStateOf(0)
    private var sourceJob: Job? = null
    private var bootJob: Job? = null
    private var restoreProjection = false
    private var firstFrameDrawn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // The header is always graphite, even when Android is using its light theme.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideStockClimateStrip()
        app.logTiming("launcher created")

        val shortcut = requestedPanel(intent)
        if (savedInstanceState == null && shortcut != null) {
            openShortcut(shortcut)
        } else if (savedInstanceState == null) {
            bootJob = lifecycleScope.launch {
                val bootMode = viewModel.mode.filterNotNull().first()
                // AA waits for the audio path (ready or timed out) below; other modes open right away.
                if (bootMode == LauncherMode.AA) {
                    app.aaAutoLaunch.arm()
                } else {
                    enter(bootMode)
                }
            }
        }
        // Set up the requested mode first so a radio shortcut can suppress AUX selection.
        app.audioPath.start()
        lifecycleScope.launch {
            combine(viewModel.mode.filterNotNull(), app.audioPath.state) { mode, audio -> mode to audio }
                .collect { (mode, audio) ->
                    if (app.aaAutoLaunch.shouldLaunch(mode == LauncherMode.AA, audio.audioReady, aaHost.isInstalled())) {
                        enter(LauncherMode.AA)
                    }
                }
        }

        lifecycleScope.launch { app.themeRepository.preset.collect(app.themeRepository::broadcast) }

        val coldStart = savedInstanceState == null && shortcut == null
        setContent {
            val preset by app.accentPreset.collectAsState()
            LauncherTheme(preset) {
                val mode by viewModel.mode.collectAsState()
                val panel by viewModel.panel.collectAsState()
                val audio by app.audioPath.state.collectAsState()
                val connection by app.toolkit.connectionState.collectAsState()
                Box(Modifier.fillMaxSize()) {
                    LauncherScreen(
                        panel, audio, connection, onSelectMode = ::select, onHome = ::showHome,
                        home = { Home(mode, it) }, settings = { SettingsPane() },
                        radio = { RadioPane(app.radio, onSourceChange = ::watchRadio) },
                        phone = { PhonePane(app.phone) },
                        doom = { DoomPane() },
                    )
                    SplashOverlay(show = coldStart)
                }
            }
        }
        window.decorView.doOnPreDraw { view ->
            view.post {
                if (isDestroyed || isFinishing) return@post
                firstFrameDrawn = true
                app.logTiming("launcher first frame")
                // Begin collecting recent updates before the user opens Settings.
                app.diagnostics
                if (lifecycle.currentState == Lifecycle.State.RESUMED) ensureHvacBar()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) showHome()
        else requestedPanel(intent)?.let(::openShortcut)
    }

    private fun requestedPanel(intent: Intent) = LauncherMode.requestedPanel(
        intent.getStringExtra(PanelLaunch.MODE), intent.hasCategory(Intent.CATEGORY_HOME),
    )

    private fun cancelPendingLaunches() {
        bootJob?.cancel()
        sourceJob?.cancel()
        app.cancelAutomaticLaunch()
        restoreProjection = false
    }

    private fun openShortcut(panel: LauncherMode) {
        // A one-shot factory-screen recovery must not cancel an in-flight band selection.
        if (panel == LauncherMode.RADIO && viewModel.panel.value == panel) return
        cancelPendingLaunches()
        // The steering router already selected FM. Replaying AM/FM here would cycle bands.
        if (panel == LauncherMode.RADIO) app.keepTuner()
        viewModel.showPanel(panel)
    }

    private fun watchRadio() = PanelLaunch.watch(this, PanelLaunch.RADIO)

    private fun showHome() {
        cancelPendingLaunches()
        PanelLaunch.cancel(this)
        viewModel.showPanel(null)
    }

    override fun onStart() {
        super.onStart()
        AudioPathService.ensureRunning(this)
    }

    override fun onResume() {
        super.onResume()
        hideStockClimateStrip()
        resumeTick.intValue++
        publishLauncherHome(true)
        if (firstFrameDrawn) ensureHvacBar()
    }

    private fun ensureHvacBar() {
        if (app.hvacBarEnsure.consume(SystemClock.uptimeMillis())) {
            HvacBarStarter.ensureFromActivity(this, "launcher resume")
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideStockClimateStrip()
    }

    /** The stock climate strip is the navigation bar and covers the lower Phoenix HVAC rows. */
    private fun hideStockClimateStrip() {
        window.insetsController?.let { controller ->
            controller.hide(WindowInsets.Type.navigationBars())
            controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onPause() {
        publishLauncherHome(false)
        super.onPause()
    }

    /** Tells the HVAC bar whether we are the foreground activity so it can light its HOME key. */
    private fun publishLauncherHome(visible: Boolean) {
        sendBroadcast(LauncherHomeBroadcast.intent(visible, HVAC_BAR_PACKAGE))
    }

    private fun select(mode: LauncherMode) {
        cancelPendingLaunches()
        PanelLaunch.cancel(this)
        enter(mode)
    }

    /** Side effects of entering [mode]: audio source commands and launching the external app. */
    private fun enter(mode: LauncherMode) {
        val profile = app.settings.value.vehicleProfile
        restoreProjection = false
        when (mode) {
            LauncherMode.AA -> {
                if (!aaHost.launch()) return viewModel.showPanel(mode)
                app.allowAux()
                restoreProjection = true
                sourceJob?.cancel()
                sourceJob = lifecycleScope.launch {
                    val switched = if (app.audioPath.state.value.audioReady) {
                        app.selectAuxIfNeeded(profile.audioSourceSelectCommands, "enter AA")
                    } else {
                        false
                    }
                    // Selecting AUX can briefly bring the factory source screen forward; return to AA once settled.
                    if (switched) {
                        repeat(2) {
                            delay(1_200)
                            if (!restoreProjection) return@launch
                            aaHost.launch()
                        }
                    }
                }
            }
            LauncherMode.RADIO -> {
                viewModel.showPanel(mode)
                if (profile.audioSourceRadioCommands.isEmpty()) return
                app.keepTuner()
                sourceJob = lifecycleScope.launch {
                    app.selectFmRadio(profile.audioSourceRadioCommands, "enter Radio", ::watchRadio)
                }
                return
            }
            LauncherMode.PHONE, LauncherMode.SETTINGS -> return viewModel.showPanel(mode)
            LauncherMode.DOOM -> {
                viewModel.showPanel(mode)
                app.allowAux()
                sourceJob = lifecycleScope.launch {
                    app.audioPath.state.first { it.audioReady }
                    if (!app.phone.state.value.inCall && PhoenixLauncherApp.needsAuxPress(
                            app.dashboard.value.source, app.dashboard.value.display,
                        )
                    ) {
                        PanelLaunch.watch(this@MainActivity, null)
                        app.selectAuxIfNeeded(profile.audioSourceSelectCommands, "enter DOOM")
                    }
                }
                return
            }
        }
        viewModel.selectMode(mode)
    }

    @Composable
    private fun Home(mode: LauncherMode?, modifier: Modifier) {
        val dashboard by app.dashboard.collectAsStateWithLifecycle()
        val tripStart by app.tripStart.collectAsStateWithLifecycle()
        val projecting by app.projecting.collectAsStateWithLifecycle()
        val settings by app.settings.collectAsStateWithLifecycle()
        val receiverActive = projecting && settings.aaReceiverPackage == LauncherSettings.DEFAULT_AA_RECEIVER_PACKAGE
        Dashboard(
            dashboard, tripStart, receiverActive, mode, onSelect = ::select,
            onMedia = { if (app.projecting.value) it.send(this) },
            modifier = modifier,
        )
    }

    @Composable
    private fun SettingsPane() {
        val settings by app.settings.collectAsState()
        val tick = resumeTick.intValue
        val hvacBarVersion = remember(tick) { app.installedHvacBarVersion() }
        val receiverVersion = remember(tick) { app.installedReceiverVersion() }
        SettingsScreen(
            settings, settingsActions, app.updater,
            hvacBarUpdater = app.hvacBarUpdater, hvacBarVersion = hvacBarVersion,
            receiverUpdater = app.receiverUpdater, receiverVersion = receiverVersion,
        ) {
            val ui = DiagnosticsUi(
                connection = app.toolkit.connectionState.collectAsState().value,
                audioPath = app.audioPath.state.collectAsState().value,
                receiver = settings.aaReceiverPackage,
                transport = AaLaunchExtras.describe(settings),
                mockAudioPathReady = app.diagnostics.mockAudioPathReady.collectAsState().value,
                mockAudible = app.diagnostics.mockAudible.collectAsState().value,
                recentUpdates = app.diagnostics.recentUpdates.collectAsState().value,
                recordingFile = app.recorder.recording.collectAsState().value,
            )
            DiagnosticsSection(ui) {
                if (app.recorder.recording.value == null) app.recorder.start() else app.recorder.stop()
            }
        }
    }

    private val settingsActions = object : SettingsActions {
        override fun setDefaultMode(mode: LauncherMode) = viewModel.setDefaultMode(mode)
        override fun setVehicleProfile(id: String) = viewModel.setVehicleProfile(id)
        override fun setAudioReadyTimeout(ms: Long) = viewModel.setAudioReadyTimeout(ms)
        override fun setAaReceiverPackage(pkg: String) = viewModel.setAaReceiverPackage(pkg)
        override fun setAaTransport(transport: AaTransport) = viewModel.setAaTransport(transport)
        override fun setAaTcpEndpoint(host: String, port: Int) = viewModel.setAaTcpEndpoint(host, port)
        override fun openAndroidSettings() {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private companion object {
        const val HVAC_BAR_PACKAGE = "com.phoenix.hvacbar"
    }
}
