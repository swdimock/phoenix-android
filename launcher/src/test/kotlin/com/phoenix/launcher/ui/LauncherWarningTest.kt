package com.phoenix.launcher.ui

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ConnectionState
import com.phoenix.launcher.audio.AudioPathState
import org.junit.Test

class LauncherWarningTest {
    @Test
    fun startupAndHealthyStatesDoNotShowChips() {
        assertThat(launcherWarning(ConnectionState.CONNECTING, AudioPathState.WAITING)).isNull()
        assertThat(launcherWarning(ConnectionState.CONNECTED, AudioPathState.SELECTING)).isNull()
        assertThat(launcherWarning(ConnectionState.CONNECTED, AudioPathState.READY)).isNull()
    }

    @Test
    fun vehicleFaultTakesPrecedenceOverAudioTimeout() {
        assertThat(launcherWarning(ConnectionState.UNAVAILABLE, AudioPathState.FAILED)).contains("Vehicle")
        assertThat(launcherWarning(ConnectionState.DISCONNECTED, AudioPathState.READY)).contains("disconnected")
        assertThat(launcherWarning(ConnectionState.CONNECTED, AudioPathState.FAILED)).contains("Audio")
    }
}
