package com.phoenix.fytipc.radio

import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.FordF150Profile

/**
 * PAFordCarSyncActi.onTouch sparse-switch matched to the drawables and VOL / TUNE
 * labels in layout_0452_pa_ford_car_sync (unit-20261212-145508). PREV/NEXT are
 * the seek keys; UP/DOWN are separate buttons, not the tuning rocker.
 */
enum class FordSyncButton(val code: Int, val changesSource: Boolean = false) {
    VOLUME_UP(1),
    VOLUME_DOWN(2),
    POWER(FordF150Profile.SYNC_POWER, true),
    SOUND(4),
    SEEK_DOWN(5),
    SEEK_UP(6),
    TUNE_DOWN(7),
    TUNE_UP(8),
    CD(9, true),
    SIRIUS(10, true),
    AUX(FordF150Profile.SYNC_AUX, true),
    AM_FM(FordF150Profile.SYNC_AMFM, true),
    LOAD(13),
    EJECT(15),
    DIRECT(16),
    TEXT(17),
    MENU(18),
    CLOCK(19),
    SCAN(20),
    FOLDER(21),
    PHONE(22),
    OK(23),
    UP(24),
    DOWN(25),
    DIGIT_0(48), DIGIT_1(49), DIGIT_2(50), DIGIT_3(51), DIGIT_4(52),
    DIGIT_5(53), DIGIT_6(54), DIGIT_7(55), DIGIT_8(56), DIGIT_9(57);

    val digit: Int? get() = (code - DIGIT_0.code).takeIf { it in 0..9 }

    fun command(pressed: Boolean) = ModuleCommand(
        Modules.CANBUS, FordF150Profile.SYNC_BUTTON_CMD, intArrayOf(code, if (pressed) 1 else 0),
    )

    companion object {
        val digits = entries.filter { it.digit != null }

        fun fromCode(code: Int): FordSyncButton? = entries.firstOrNull { it.code == code }
    }
}
