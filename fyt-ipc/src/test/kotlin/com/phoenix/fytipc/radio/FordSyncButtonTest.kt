package com.phoenix.fytipc.radio

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.profile.FordF150Profile
import com.phoenix.fytipc.radio.FordSyncButton.*
import org.junit.Test

class FordSyncButtonTest {
    @Test
    fun `sparse switch in layout order sends complete press and release pairs`() {
        val keys = listOf(AM_FM, SIRIUS, AUX, POWER, CD, LOAD, EJECT) +
            listOf(DIGIT_1, DIGIT_2, DIGIT_3, DIGIT_4, DIGIT_5, DIGIT_6, DIGIT_7, DIGIT_8, DIGIT_9, DIGIT_0) +
            listOf(DIRECT, TEXT, UP, DOWN, MENU, CLOCK, SCAN, FOLDER, SEEK_DOWN, SEEK_UP, SOUND, PHONE,
                VOLUME_DOWN, VOLUME_UP, OK, TUNE_DOWN, TUNE_UP)
        val codes = listOf(12, 10, 11, 3, 9, 13, 15, 49, 50, 51, 52, 53, 54, 55, 56, 57, 48,
            16, 17, 24, 25, 18, 19, 20, 21, 5, 6, 4, 22, 2, 1, 23, 7, 8)
        assertThat(keys).containsExactlyElementsIn(FordSyncButton.entries)
        keys.zip(codes).forEach { (button, code) ->
            assertThat(button.command(true)).isEqualTo(ModuleCommand(7, 2, intArrayOf(code, 1)))
            assertThat(button.command(false)).isEqualTo(ModuleCommand(7, 2, intArrayOf(code, 0)))
            assertThat(FordSyncButton.fromCode(code)).isEqualTo(button)
        }
        assertThat(FordSyncButton.fromCode(14)).isNull()
        assertThat(FordSyncButton.digits.map { it.digit }).containsExactlyElementsIn(0..9).inOrder()
    }

    @Test
    fun `existing profile and manual controls agree`() {
        fun pair(key: FordSyncButton) = listOf(key.command(true), key.command(false))
        assertThat(pair(AUX)).isEqualTo(FordF150Profile.audioSourceSelectCommands)
        assertThat(pair(AM_FM)).isEqualTo(FordF150Profile.audioSourceRadioCommands)
        assertThat(pair(POWER)).isEqualTo(FordF150Profile.audioSourcePowerCommands)
    }
}
