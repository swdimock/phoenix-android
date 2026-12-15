package com.phoenix.launcher

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.bt.BtCallState
import org.junit.Test

class FactorySourcePolicyTest {

    @Test
    fun onlyRingingOutsideProjectionRequestsThePhonePanel() {
        for (call in BtCallState.entries) {
            assertThat(PhoenixLauncherApp.shouldOpenPhone(call, projecting = true)).isFalse()
            assertThat(PhoenixLauncherApp.shouldOpenPhone(call, projecting = false))
                .isEqualTo(call == BtCallState.RING)
        }
    }

    @Test
    fun fmSourceDetection() {
        assertThat(PhoenixLauncherApp.isFmSource("FM1")).isTrue()
        assertThat(PhoenixLauncherApp.isFmSource("FM2")).isTrue()
        assertThat(PhoenixLauncherApp.isFmSource("AM")).isFalse()
        assertThat(PhoenixLauncherApp.isFmSource("SYNC")).isFalse()
        assertThat(PhoenixLauncherApp.isFmSource("")).isFalse()
    }

    @Test
    fun auxNeededOnlyWhenNotOnSyncAuxOrOff() {
        assertThat(PhoenixLauncherApp.needsAuxPress("FM1", "96.3")).isTrue()
        assertThat(PhoenixLauncherApp.needsAuxPress("AM", "920")).isTrue()
        assertThat(PhoenixLauncherApp.needsAuxPress("jukebox", "")).isTrue()
        assertThat(PhoenixLauncherApp.needsAuxPress("SYNC", "AUX")).isFalse()
        assertThat(PhoenixLauncherApp.needsAuxPress("SYNC", "BT")).isFalse()
        assertThat(PhoenixLauncherApp.needsAuxPress("", "AUX")).isFalse()
        assertThat(PhoenixLauncherApp.needsAuxPress("OFF", "")).isFalse()
    }
}
