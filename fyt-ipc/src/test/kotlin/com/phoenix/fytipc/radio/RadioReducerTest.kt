package com.phoenix.fytipc.radio

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import org.junit.Test

class RadioReducerTest {
    private fun line(code: Int, value: String) = ModuleUpdate(Modules.CANBUS, code, strings = arrayOf(value))
    private fun value(code: Int, value: Int) = ModuleUpdate(Modules.CANBUS, code, intArrayOf(value))

    @Test
    fun `updates are independent and unknown volume is not muted`() {
        val state = listOf(line(143, " KEXP "), line(142, "90.3 "), line(129, "FM1"), value(127, 0))
            .fold(RadioState(), RadioReducer::reduce)
        assertThat(state).isEqualTo(RadioState("FM1", "90.3", 0, "KEXP"))
        assertThat(state.muted).isTrue()
        assertThat(RadioReducer.reduce(state, value(127, -1)).muted).isFalse()
        assertThat(RadioReducer.reduce(state, line(143, " "))).isEqualTo(state.copy(info = ""))
        assertThat(RadioReducer.reduce(state, line(129, "SYNC").copy(module = Modules.RADIO))).isSameInstanceAs(state)
        assertThat(RadioReducer.reduce(state, value(128, 1))).isSameInstanceAs(state)
    }

    @Test
    fun `packed switch assigns all twelve status lamps and ignores missing values`() {
        assertThat(RadioReducer.extraCodes).containsExactlyElementsIn((130..141).toList() + 143).inOrder()
        val state = (130..141).map { value(it, 2) }.fold(RadioState(), RadioReducer::reduce)
        assertThat(state.indicators.map { it.name }).containsExactly(
            "CD1", "CD2", "CD3", "CD4", "CD5", "CD6", "TEXT", "RDS", "STEREO", "CATEGORY", "FOLDER", "BT",
        ).inOrder()
        assertThat(RadioReducer.reduce(state, value(137, 0)).indicators).isEqualTo(state.indicators - RadioIndicator.RDS)
        assertThat(RadioReducer.reduce(state, line(137, ""))).isSameInstanceAs(state)
    }
}
