package com.phoenix.mocksyums.sim

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.FordF150Profile
import com.phoenix.fytipc.profile.Wk2ReferenceProfile
import com.phoenix.fytipc.radio.FordSyncButton
import com.phoenix.fytipc.radio.FordSyncButton.*
import com.phoenix.fytipc.radio.RadioIndicator
import com.phoenix.fytipc.radio.RadioReducer
import com.phoenix.fytipc.radio.RadioState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Test

class RadioSimulatorTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var now = 0L
    private var state = RadioState()
    private val radio = RadioSimulator(scope, FordF150Profile, { state = RadioReducer.reduce(state, it) }, { now })

    @After
    fun tearDown() = scope.cancel()

    private fun tap(key: FordSyncButton, ms: Long = 200) {
        radio.onCommand(key.command(true))
        now += ms
        radio.onCommand(key.command(false))
    }

    @Test
    fun `source changes publish all lines and reset stale text`() {
        radio.coldBoot()
        assertThat(state.source).isEqualTo("FM1")
        assertThat(state.display).isEqualTo("96.3")
        assertThat(state.indicators).contains(RadioIndicator.RDS)
        radio.updateRds("On air")
        assertThat(state.info).isEqualTo("On air")
        tap(AUX)
        assertThat(state.source).isEqualTo("SYNC")
        assertThat(state.display).isEqualTo("AUX")
        assertThat(state.info).isEmpty()
        assertThat(state.indicators).doesNotContain(RadioIndicator.RDS)
        tap(POWER)
        assertThat(state.source).isEqualTo("OFF")
        tap(POWER)
        assertThat(state.source).isEqualTo("SYNC")
        assertThat(List(4) { tap(AM_FM); state.source }).containsExactly("FM1", "FM2", "AM", "FM1").inOrder()
    }

    @Test
    fun `truck has no disc player or disc slots`() {
        radio.coldBoot()
        val initial = state
        assertThat(state.indicators).doesNotContain(RadioIndicator.CD1)
        listOf(CD, LOAD, EJECT).forEach { tap(it) }
        assertThat(state).isEqualTo(initial)
        tap(SIRIUS)
        radio.cycleSource()
        assertThat(state.source).isEqualTo("OFF")
    }

    @Test
    fun `preset recall and hold to store are per band`() {
        radio.coldBoot()
        tap(TUNE_UP)
        assertThat(state.display).isEqualTo("96.5")
        tap(DIGIT_1, 1_500)
        assertThat(state.info).contains("saved")
        tap(SEEK_DOWN)
        assertThat(state.display).isEqualTo("96.3")
        tap(DIGIT_1)
        assertThat(state.display).isEqualTo("96.5")
        tap(AM_FM)
        tap(DIGIT_1)
        assertThat(state.display).isEqualTo("88.3")
        tap(AM_FM)
        tap(TUNE_DOWN)
        assertThat(state.display).isEqualTo("840")
        tap(AM_FM)
        tap(DIGIT_1)
        assertThat(state.display).isEqualTo("96.5")
    }

    @Test
    fun `direct tune wraps at the band edge and scan toggles`() {
        radio.coldBoot()
        listOf(DIRECT, DIGIT_1, DIGIT_0, DIGIT_7, DIGIT_9, OK).forEach { tap(it) }
        assertThat(state.display).isEqualTo("107.9")
        tap(TUNE_UP)
        assertThat(state.display).isEqualTo("87.9")
        tap(SCAN)
        assertThat(state.info).contains("Scanning")
        tap(SCAN)
        assertThat(state.info).doesNotContain("Scanning")
        repeat(13) { tap(VOLUME_DOWN) }
        assertThat(state.muted).isTrue()
    }

    @Test
    fun `sleep malformed commands and other profiles cannot change the tuner`() {
        radio.coldBoot()
        val before = state
        assertThat(radio.onCommand(ModuleCommand(Modules.CANBUS, 2, intArrayOf(12)))).isFalse()
        assertThat(radio.onCommand(AM_FM.command(true).copy(module = Modules.RADIO))).isFalse()
        radio.sleep()
        tap(AM_FM)
        assertThat(state).isEqualTo(before)
        val other = RadioSimulator(scope, Wk2ReferenceProfile, { error("unexpected update") })
        other.coldBoot()
        assertThat(other.onCommand(AUX.command(true))).isFalse()
    }
}
