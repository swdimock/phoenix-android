package com.phoenix.hvacbar.steer

import com.google.common.truth.Truth.assertThat
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.AA_PACKAGE
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.RADIO_PACKAGE
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.SOURCE_PACKAGE
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.decideMediaTarget
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.isFmSource
import com.phoenix.hvacbar.steer.SteeringMediaRouter.Companion.needsAuxPress
import com.phoenix.hvacbar.steer.SteeringMediaRouter.MediaTarget
import org.junit.Test

class SteeringMediaToggleTest {

    @Test
    fun `MEDIA on Android Auto toggles to FM`() {
        val target = decideMediaTarget(
            foreground = AA_PACKAGE,
            lastObservedForeground = AA_PACKAGE,
            aaSessionActive = true,
            toggleInFlight = false,
            currentTarget = null,
            sourceName = "SYNC",
            displayText = "AUX",
        )
        assertThat(target).isEqualTo(MediaTarget.FM)
    }

    @Test
    fun `MEDIA with ActRadio racing ahead of AA still toggles to FM`() {
        val target = decideMediaTarget(
            foreground = RADIO_PACKAGE,
            lastObservedForeground = AA_PACKAGE,
            aaSessionActive = true,
            toggleInFlight = false,
            currentTarget = MediaTarget.AA,
            sourceName = "SYNC",
            displayText = "AUX",
        )
        assertThat(target).isEqualTo(MediaTarget.FM)
    }

    @Test
    fun `MEDIA on source screen toggles back to AA when session active`() {
        val target = decideMediaTarget(
            foreground = SOURCE_PACKAGE,
            lastObservedForeground = SOURCE_PACKAGE,
            aaSessionActive = true,
            toggleInFlight = false,
            currentTarget = MediaTarget.FM,
            sourceName = "FM1",
            displayText = "96.3",
        )
        assertThat(target).isEqualTo(MediaTarget.AA)
    }

    @Test
    fun `MEDIA during in-flight toggle reverses target`() {
        assertThat(
            decideMediaTarget(
                foreground = SOURCE_PACKAGE,
                lastObservedForeground = AA_PACKAGE,
                aaSessionActive = true,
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
                aaSessionActive = true,
                toggleInFlight = true,
                currentTarget = MediaTarget.AA,
                sourceName = "SYNC",
                displayText = "AUX",
            ),
        ).isEqualTo(MediaTarget.FM)
    }

    @Test
    fun `MEDIA on source screen does nothing when no AA session is active`() {
        val target = decideMediaTarget(
            foreground = SOURCE_PACKAGE,
            lastObservedForeground = SOURCE_PACKAGE,
            aaSessionActive = false,
            toggleInFlight = false,
            currentTarget = null,
            sourceName = "FM1",
            displayText = "96.3",
        )
        assertThat(target).isNull()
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
