package com.phoenix.launcher.radio

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ConnectionState
import com.phoenix.fytipc.FytModule
import com.phoenix.fytipc.FytToolkit
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.Wk2ReferenceProfile
import com.phoenix.fytipc.radio.FordSyncButton
import com.phoenix.fytipc.radio.RadioIndicator
import com.phoenix.fytipc.radio.RadioState
import com.phoenix.launcher.settings.LauncherSettings
import com.phoenix.launcher.vehicle.DashboardState
import com.phoenix.launcher.vehicle.UnavailableToolkit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RadioRepositoryTest {
    private val events = MutableSharedFlow<ModuleUpdate>()
    private val registrations = mutableListOf<List<Int>>()
    private val connection = MutableStateFlow(ConnectionState.CONNECTED)
    private val toolkit = object : FytToolkit by UnavailableToolkit {
        override val connectionState = connection
        override fun module(id: Int): FytModule = object : FytModule by UnavailableToolkit.module(id) {
            override fun updates(vararg codes: Int) = events.filter { it.module == id && it.code in codes }
                .also { registrations.add(codes.toList()) }
        }
    }
    private val settings = MutableStateFlow(LauncherSettings())
    private val dash = MutableStateFlow(DashboardState(source = "FM1", display = "96.3", volume = 12))
    private val sent = mutableListOf<ModuleCommand>()
    private val key = FordSyncButton.SEEK_UP

    @Test
    fun `subscribes only for additional codes and clears stale metadata across disconnect`() = runTest {
        val repo = RadioRepository(backgroundScope, toolkit, settings, dash) { _, _ -> true }
        runCurrent()
        events.emit(ModuleUpdate(Modules.CANBUS, 143, strings = arrayOf("KEXP")))
        events.emit(ModuleUpdate(Modules.CANBUS, 137, intArrayOf(1)))
        dash.value = dash.value.copy(display = "90.3", volume = 0)
        settings.value = settings.value.copy(aaTcpPort = 8000)
        runCurrent()
        assertThat(registrations).containsExactly((130..141).toList() + 143)
        assertThat(repo.state.value).isEqualTo(RadioState("FM1", "90.3", 0, "KEXP", setOf(RadioIndicator.RDS)))
        connection.value = ConnectionState.DISCONNECTED
        runCurrent()
        assertThat(events.subscriptionCount.value).isEqualTo(0)
        assertThat(repo.state.value).isEqualTo(RadioState())
        connection.value = ConnectionState.CONNECTED
        runCurrent()
        assertThat(repo.state.value).isEqualTo(RadioState("FM1", "90.3", 0))
    }

    @Test
    fun `programmatic tap lasts 200 ms while touch remains held until release`() = runTest {
        val repo = RadioRepository(backgroundScope, toolkit, settings, dash) { cmd, _ -> sent.add(cmd) }
        repo.tap(key)
        advanceTimeBy(199)
        assertThat(sent).containsExactly(key.command(true))
        advanceTimeBy(1)
        runCurrent()
        assertThat(sent).containsExactly(key.command(true), key.command(false)).inOrder()
        sent.clear()
        val release = repo.press(key)
        advanceTimeBy(2_000)
        assertThat(sent).containsExactly(key.command(true))
        release()
        release()
        runCurrent()
        assertThat(sent).containsExactly(key.command(true), key.command(false)).inOrder()
    }

    @Test
    fun `quick pointer up and repress cannot race an in-flight write`() = runTest {
        val repo = RadioRepository(backgroundScope, toolkit, settings, dash) { cmd, _ ->
            delay(50)
            sent.add(cmd)
        }
        repeat(2) { repo.press(key).invoke() }
        advanceTimeBy(201)
        assertThat(sent).containsExactly(key.command(true), key.command(false), key.command(true), key.command(false)).inOrder()
    }

    @Test
    fun `switching profile releases an active key and prevents further reads and writes`() = runTest {
        val repo = RadioRepository(backgroundScope, toolkit, settings, dash) { cmd, _ -> sent.add(cmd) }
        val release = repo.press(key)
        runCurrent()
        settings.value = settings.value.copy(vehicleProfileId = Wk2ReferenceProfile.id)
        repo.tap(FordSyncButton.AUX)
        runCurrent()
        release()
        runCurrent()
        assertThat(repo.enabled.value).isFalse()
        assertThat(events.subscriptionCount.value).isEqualTo(0)
        assertThat(sent).containsExactly(key.command(true), key.command(false)).inOrder()
    }
}
