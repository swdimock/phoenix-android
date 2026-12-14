package com.phoenix.fytipc.steer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SteeringWheelKeyTest {

    @Test
    fun `next press maps to the Android Auto next command`() {
        val key = SteeringWheelKey.pressedKey(intArrayOf(46, 32, 2, 3, 1, 217))
        assertThat(key).isEqualTo(SteeringWheelKey.NEXT)
        assertThat(SteeringWheelKey.mediaCommand(key!!)).isEqualTo("next")
    }

    @Test
    fun `previous press maps to the Android Auto previous command`() {
        val key = SteeringWheelKey.pressedKey(intArrayOf(46, 32, 2, 4, 1, 216))
        assertThat(key).isEqualTo(SteeringWheelKey.PREVIOUS)
        assertThat(SteeringWheelKey.mediaCommand(key!!)).isEqualTo("previous")
    }

    @Test
    fun `media press maps to play pause`() {
        val key = SteeringWheelKey.pressedKey(intArrayOf(46, 32, 2, 7, 1, 213))
        assertThat(key).isEqualTo(SteeringWheelKey.MEDIA)
        assertThat(SteeringWheelKey.mediaCommand(key!!)).isEqualTo("playpause")
    }

    @Test
    fun `release is ignored`() {
        assertThat(SteeringWheelKey.pressedKey(intArrayOf(46, 32, 2, 3, 0, 218))).isNull()
    }

    @Test
    fun `phone and voice keys are not media commands`() {
        assertThat(SteeringWheelKey.mediaCommand(8)).isNull()
        assertThat(SteeringWheelKey.mediaCommand(9)).isNull()
    }

    @Test
    fun `a different frame is ignored`() {
        assertThat(SteeringWheelKey.pressedKey(intArrayOf(46, 33, 8, 0, 0, 1, 1, 1, 0, 0, 0, 211))).isNull()
    }
}
