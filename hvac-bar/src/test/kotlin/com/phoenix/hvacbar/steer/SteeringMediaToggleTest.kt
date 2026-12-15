package com.phoenix.hvacbar.steer

import com.google.common.truth.Truth.assertThat
import com.phoenix.hvacbar.overlay.HomeReceiver
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.AA_PACKAGE
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.LAUNCHER_PACKAGE
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.RADIO_PACKAGE
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.SOURCE_PACKAGE
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.decideMediaTarget
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.isFmSource
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.needsAuxPress
import com.phoenix.hvacbar.steer.SteeringMediaRouter.MediaTarget
import org.junit.Test

class SteeringMediaToggleTest {

    @Test
    fun `FM opens Phoenix from media screens but does not steal focus from a call`() {
        for (pkg in listOf(AA_PACKAGE, LAUNCHER_PACKAGE, RADIO_PACKAGE, SOURCE_PACKAGE)) {
            assertThat(SteeringMediaRouter.canShowRadio(pkg)).isTrue()
        }
        assertThat(SteeringMediaRouter.canShowRadio("com.syu.bt")).isFalse()
        assertThat(SteeringMediaRouter.canShowRadio(null)).isFalse()
    }

    @Test
    fun `panel recovery only targets the expected vendor screen`() {
        val sync = "com.syu.carinfo.xp.ziyouguang.PAFordCarSyncActi"
        assertThat(HomeReceiver.matchesVendor(false, SOURCE_PACKAGE, sync)).isTrue()
        assertThat(HomeReceiver.matchesVendor(false, SOURCE_PACKAGE, "com.syu.Camera")).isFalse()
        assertThat(HomeReceiver.matchesVendor(true, SOURCE_PACKAGE, sync)).isFalse()
        assertThat(HomeReceiver.matchesVendor(true, "com.syu.bt", "com.syu.bt.act.ActBt")).isTrue()
        assertThat(HomeReceiver.matchesVendor(false, "com.syu.bt", "com.syu.bt.act.ActBt")).isFalse()
    }

    @Test
    fun `MEDIA on Android Auto toggles to FM`() {
        val target = decideMediaTarget(
            foreground = AA_PACKAGE,
            lastObservedForeground = AA_PACKAGE,
            toggleInFlight = false,
            currentTarget = null,
            sourceName = "SYNC",
            displayText = "AUX",
        )
        assertThat(target).isEqualTo(MediaTarget.FM)
    }

    @Test
    fun `MEDIA with ActRadio or PAFordCarSyncActi racing ahead of AA still toggles to FM`() {
        assertThat(
            decideMediaTarget(
                foreground = RADIO_PACKAGE,
                lastObservedForeground = AA_PACKAGE,
                toggleInFlight = false,
                currentTarget = MediaTarget.AA,
                sourceName = "SYNC",
                displayText = "AUX",
            ),
        ).isEqualTo(MediaTarget.FM)

        assertThat(
            decideMediaTarget(
                foreground = SOURCE_PACKAGE,
                lastObservedForeground = AA_PACKAGE,
                toggleInFlight = false,
                currentTarget = null,
                sourceName = "AM",
                displayText = "920",
            ),
        ).isEqualTo(MediaTarget.FM)
    }

    @Test
    fun `MEDIA on source screen always toggles to AA even if opened from launcher`() {
        val target = decideMediaTarget(
            foreground = SOURCE_PACKAGE,
            lastObservedForeground = SOURCE_PACKAGE,
            toggleInFlight = false,
            currentTarget = null,
            sourceName = "FM1",
            displayText = "96.3",
        )
        assertThat(target).isEqualTo(MediaTarget.AA)
    }

    @Test
    fun `MEDIA on Phoenix Launcher toggles between AA and FM based on current source`() {
        assertThat(
            decideMediaTarget(
                foreground = LAUNCHER_PACKAGE,
                lastObservedForeground = LAUNCHER_PACKAGE,
                toggleInFlight = false,
                currentTarget = null,
                sourceName = "SYNC",
                displayText = "AUX",
            ),
        ).isEqualTo(MediaTarget.FM)

        assertThat(
            decideMediaTarget(
                foreground = LAUNCHER_PACKAGE,
                lastObservedForeground = LAUNCHER_PACKAGE,
                toggleInFlight = false,
                currentTarget = null,
                sourceName = "FM1",
                displayText = "96.3",
            ),
        ).isEqualTo(MediaTarget.AA)
    }

    @Test
    fun `MEDIA during in-flight toggle reverses target`() {
        assertThat(
            decideMediaTarget(
                foreground = SOURCE_PACKAGE,
                lastObservedForeground = AA_PACKAGE,
                toggleInFlight = true,
                currentTarget = MediaTarget.FM,
                sourceName = "AM",
                displayText = "920",
            ),
        ).isEqualTo(MediaTarget.AA)

        assertThat(
            decideMediaTarget(
                foreground = AA_PACKAGE,
                lastObservedForeground = SOURCE_PACKAGE,
                toggleInFlight = true,
                currentTarget = MediaTarget.AA,
                sourceName = "SYNC",
                displayText = "AUX",
            ),
        ).isEqualTo(MediaTarget.FM)
    }

    @Test
    fun `MEDIA in Phone or Settings does not hijack foreground app`() {
        assertThat(
            decideMediaTarget(
                foreground = "com.syu.bt",
                lastObservedForeground = "com.syu.bt",
                toggleInFlight = false,
                currentTarget = null,
                sourceName = "FM1",
                displayText = "96.3",
            ),
        ).isNull()
    }

    @Test
    fun `FM and AUX helper checks`() {
        assertThat(isFmSource("FM1")).isTrue()
        assertThat(isFmSource("FM2")).isTrue()
        assertThat(isFmSource("AM")).isFalse()

        assertThat(needsAuxPress("FM1", "96.3")).isTrue()
        assertThat(needsAuxPress("AM", "920")).isTrue()
        assertThat(needsAuxPress("jukebox", "")).isTrue()
        assertThat(needsAuxPress("SYNC", "AUX")).isFalse()
        assertThat(needsAuxPress("SYNC", "BT")).isFalse()
        assertThat(needsAuxPress("OFF", "")).isFalse()
    }
}
