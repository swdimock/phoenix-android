package com.phoenix.launcher.radio

import com.phoenix.fytipc.ConnectionState
import com.phoenix.fytipc.FytToolkit
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.FordF150Profile
import com.phoenix.fytipc.radio.FordSyncButton
import com.phoenix.fytipc.radio.RadioReducer
import com.phoenix.fytipc.radio.RadioState
import com.phoenix.launcher.audio.AudioPathStateMachine
import com.phoenix.launcher.settings.LauncherSettings
import com.phoenix.launcher.vehicle.DashboardState
import com.phoenix.launcher.vehicle.retryForever
import com.phoenix.launcher.vehicle.updatesOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One instance in the launcher application. [send] is the app's capture-aware, nonthrowing sender. */
class RadioRepository(
    private val scope: CoroutineScope,
    private val toolkit: FytToolkit,
    private val settings: StateFlow<LauncherSettings>,
    dashboard: StateFlow<DashboardState>,
    private val send: suspend (ModuleCommand, String) -> Boolean,
) {
    private fun canControl(s: LauncherSettings, connection: ConnectionState) =
        s.vehicleProfileId == FordF150Profile.id && connection == ConnectionState.CONNECTED

    private fun ready() = canControl(settings.value, toolkit.connectionState.value)

    val enabled = combine(settings, toolkit.connectionState, ::canControl)
        .stateIn(scope, SharingStarted.Eagerly, ready())

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<RadioState> = enabled.flatMapLatest { active ->
        if (!active) return@flatMapLatest flowOf(RadioState())
        val extra = toolkit.updatesOf(Modules.CANBUS, *RadioReducer.extraCodes.toIntArray())
            .retryForever(2_000)
            .runningFold(RadioState(), RadioReducer::reduce)
        combine(dashboard, extra) { dash, radio ->
            radio.copy(source = dash.source, display = dash.display, volume = dash.volume)
        }
    }.stateIn(scope, SharingStarted.Eagerly, RadioState())

    // A quick second press cannot overtake the preceding release, even if Binder suspends.
    private val keys = FordSyncButton.entries.associateWith { Mutex() }

    /** Keyboard, accessibility and programmatic activation. */
    fun tap(button: FordSyncButton) {
        actuate(button) { delay(AudioPathStateMachine.SOURCE_BUTTON_HOLD_MS) }
    }

    /** Return an idempotent release handle for this particular pointer gesture. */
    fun press(button: FordSyncButton): () -> Unit {
        val released = CompletableDeferred<Unit>()
        actuate(button) { released.await() }
        return { released.complete(Unit) }
    }

    private fun actuate(button: FordSyncButton, hold: suspend () -> Unit) {
        if (!ready()) return
        scope.launch {
            keys.getValue(button).withLock {
                if (!ready()) return@withLock
                try {
                    if (send(button.command(true), "SYNC $button down")) {
                        val held = launch { hold() }
                        val disabled = launch {
                            enabled.first { !it }
                            held.cancel()
                        }
                        held.join()
                        disabled.cancel()
                    }
                } finally {
                    // A failed transaction may still have reached the ACM. Always pair it.
                    withContext(NonCancellable) { send(button.command(false), "SYNC $button up") }
                }
            }
        }
    }
}
