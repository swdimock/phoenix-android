package com.phoenix.fytipc.radio

import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.FordF150Profile

/** The twelve nonzero = lit images in PAFordCarSyncActi$1.onNotify, in wire order. */
enum class RadioIndicator(val code: Int) {
    CD1(130), CD2(131), CD3(132), CD4(133), CD5(134), CD6(135),
    TEXT(136), RDS(137), STEREO(138), CATEGORY(139), FOLDER(140), BT(141),
}

/** Observed factory display only; button commands do not predict changes to the readout. */
data class RadioState(
    val source: String = "",
    val display: String = "",
    val volume: Int? = null,
    val info: String = "",
    val indicators: Set<RadioIndicator> = emptySet(),
) {
    val muted: Boolean get() = volume == 0
}

object RadioReducer {
    const val INFO = 143

    /** Dashboard already collects 127, 129 and 142. Register only these extra codes alongside it. */
    val extraCodes = RadioIndicator.entries.map { it.code } + INFO

    fun reduce(state: RadioState, update: ModuleUpdate): RadioState {
        if (update.module != Modules.CANBUS) return state
        fun line() = update.strings?.firstOrNull()?.trim().orEmpty()
        return when (update.code) {
            FordF150Profile.VOLUME -> state.copy(volume = update.int0?.takeIf { it >= 0 })
            FordF150Profile.SOURCE_NAME -> state.copy(source = line())
            FordF150Profile.DISPLAY_TEXT -> state.copy(display = line())
            INFO -> state.copy(info = line())
            else -> {
                val flag = RadioIndicator.entries.firstOrNull { it.code == update.code } ?: return state
                val value = update.int0 ?: return state
                state.copy(indicators = if (value == 0) state.indicators - flag else state.indicators + flag)
            }
        }
    }
}
