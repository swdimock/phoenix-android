package com.phoenix.launcher.vehicle

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.CanbusCodes
import com.phoenix.fytipc.MainCodes
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.FordF150Profile
import org.junit.Test

class DashboardStateTest {
    private fun DashboardState.withValue(code: Int, value: Int, module: Int = Modules.CANBUS) =
        receive(ModuleUpdate(module, code, intArrayOf(value)), FordF150Profile)

    @Test
    fun capturedFmPairAndVolumeAreIndependentOfArrivalOrder() {
        val state = DashboardState()
            .receive(ModuleUpdate(Modules.CANBUS, 142, strings = arrayOf(" 96.3 ")), FordF150Profile)
            .withValue(127, 12)
            .receive(ModuleUpdate(Modules.CANBUS, 129, strings = arrayOf("FM1")), FordF150Profile)
        assertThat(state.frequency).isEqualTo(96.3)
        assertThat(state.band).isEqualTo("FM")
        assertThat(state.volume).isEqualTo(12)
        assertThat(state.showProjection(true)).isFalse()
        assertThat(state.withValue(127, 0).volume).isEqualTo(0)
        assertThat(state.withValue(127, -1).volume).isNull()
    }

    @Test
    fun dialRequiresValidFrequencyForTheCurrentBand() {
        assertThat(DashboardState("AM", "1010").frequency).isEqualTo(1010.0)
        assertThat(DashboardState("FM2", "102,1").frequency).isEqualTo(102.1)
        assertThat(DashboardState("FM1", "Station ID").frequency).isNull()
        assertThat(DashboardState("FM1", "1010").frequency).isNull()
        assertThat(DashboardState("SYNC", "96.3").frequency).isNull()
        assertThat(DashboardState().frequency).isNull()
    }

    @Test
    fun auxByItselfDoesNotProveAndroidAutoIsConnected() {
        val state = DashboardState("SYNC", "AUX")
        assertThat(state.showProjection(false)).isFalse()
        assertThat(state.showProjection(true)).isTrue()
        assertThat(DashboardState().showProjection(true)).isTrue()
        assertThat(DashboardState("SYNC", "Bluetooth").showProjection(true)).isFalse()
        assertThat(DashboardState("OFF", "AUX").showProjection(true)).isFalse()
    }

    @Test
    fun truckAmbientUsesProfilePackingAndClearsInvalidReadings() {
        val state = DashboardState().withValue(MainCodes.U_TEMP_OUT, 0x10000532, Modules.MAIN)
        assertThat(state.outsideF).isEqualTo("33")
        assertThat(state.withValue(MainCodes.U_TEMP_OUT, 0, Modules.MAIN).outsideF).isNull()
    }

    @Test
    fun compassWrapsAndHidesInvalidAngles() {
        fun direction(angle: Int) = DashboardState().withValue(CanbusCodes.U_GPS_ANGLE, angle).heading
        assertThat(direction(315)).isEqualTo("NW")
        assertThat(direction(359)).isEqualTo("N")
        assertThat(direction(23)).isEqualTo("NE")
        assertThat(direction(-1)).isNull()
        assertThat(direction(360)).isNull()
    }

    @Test
    fun elapsedTimeDoesNotWrapAtMidnight() {
        assertThat(elapsedLabel(5_000, 5_000)).isEqualTo("0:00:00")
        assertThat(elapsedLabel(5_000, 3_728_000)).isEqualTo("1:02:03")
        assertThat(elapsedLabel(0, 90_000_000)).isEqualTo("25:00:00")
    }
}
