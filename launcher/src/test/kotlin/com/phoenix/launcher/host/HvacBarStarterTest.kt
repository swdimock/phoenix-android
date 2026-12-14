package com.phoenix.launcher.host

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HvacBarStarterTest {

    @Test
    fun gateTriggersOnceOnBootEvenAtLowUptimeAndDoesNotLoop() {
        val gate = HvacBarEnsureGate(cooldownMs = 5_000L)
        assertThat(gate.consume(100L)).isTrue()
        assertThat(gate.consume(150L)).isFalse()
        assertThat(gate.consume(10_000L)).isFalse()
    }

    @Test
    fun gateRearmsAfterSleepOrWakeAndRespectsCooldown() {
        val gate = HvacBarEnsureGate(cooldownMs = 5_000L)
        assertThat(gate.consume(1_000L)).isTrue()

        // Re-arming immediately during a resume bounce is blocked by cooldown.
        gate.arm()
        assertThat(gate.consume(2_000L)).isFalse()

        // Once cooldown elapses, the armed trigger fires once.
        assertThat(gate.consume(6_000L)).isTrue()
        assertThat(gate.consume(20_000L)).isFalse()
    }
}
