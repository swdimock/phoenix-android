package com.phoenix.fytipc.bt

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import org.junit.Test

class BtReducerTest {
    private var state = BtState()
    private fun update(code: Int, value: Int? = null, vararg strings: String) {
        state = BtReducer.reduce(
            state,
            ModuleUpdate(Modules.BT, code, value?.let { intArrayOf(it) }, strings = arrayOf(*strings)),
        )
    }

    @Test fun callerArrivingBeforeStateAndTwoLineCallsUseActiveNumber() {
        update(9, 2)
        update(7, null, "Demo Phone")
        update(8, null, "101")
        update(9, 4)
        assertThat(state.callState).isEqualTo(BtCallState.RING)
        assertThat(state.phoneNumber).isEqualTo("101")
        assertThat(state.phoneName).isEqualTo("Demo Phone")
        update(11, 3000)
        assertThat(state.ringTimeMs).isEqualTo(3000)
        update(9, 5)
        update(12, 61999)
        update(18, 1)
        update(42, 1)
        update(8, null, "101", "102")
        update(9, 7)
        assertThat(state.inCall).isTrue()
        assertThat(state.heldNumber).isEqualTo("101")
        assertThat(state.phoneNumber).isEqualTo("102")
        assertThat(state.talkSeconds).isEqualTo(61)
        assertThat(state.micMuted).isTrue()
        assertThat(state.hfp).isTrue()
        update(9, 2)
        assertThat(state.inCall).isFalse()
        assertThat(state.phoneNumber).isEmpty()
        assertThat(state.heldNumber).isEmpty()
        assertThat(state.talkSeconds).isEqualTo(0)
        assertThat(state.micMuted).isFalse()
    }

    @Test fun bookRowsOnlyDuringLoadRefreshAndNeverCrossPhones() {
        update(6, null, "020000000001")
        update(9, 2)
        update(22, null, "Stale", "103")
        assertThat(state.contacts).isEmpty()
        update(29, 2)
        update(22, null, "Alex", "101")
        update(29, 2)
        update(22, null, "Alex", "101")
        update(22, null, "Alex", "102")
        update(29, 1)
        assertThat(state.syncingContacts).isFalse()
        assertThat(state.contacts.map { it.number }).containsExactly("101", "102")
        update(29, 2)
        assertThat(state.contacts).isEmpty()
        update(22, null, "Sam", "104")
        update(29, 1)
        update(35, 4, "", "101", "20261214132455")
        update(6, null, "020000000002")
        assertThat(state.contacts).isEmpty()
        assertThat(state.history).isEmpty()
        update(9, 0)
        update(35, 4, "", "101", "20261214132455")
        assertThat(state.phoneMac).isEmpty()
        assertThat(state.history).isEmpty()
    }

    @Test fun historyIsNewestFirstAndDedupePreservesSeparateCalls() {
        update(9, 2)
        update(35, 4, "", "101", "20261214130000")
        update(35, 5, "", "102", "20261214150000")
        update(35, 4, "", "101", "20261214140000")
        update(35, 4, "", "101", "20261214140000")
        assertThat(state.history.map { it.date.hour }).containsExactly(15, 14, 13).inOrder()
        state = state.deleteHistory(state.history[1])
        assertThat(state.history.map { it.date.hour }).containsExactly(15, 13).inOrder()
        assertThat(state.deleteHistory().history).isEmpty()
    }

    @Test fun devicesMoveFromScanToPairAndNewScanRemovesOldResults() {
        update(24, 1, "02000000000a", "Demo")
        update(24, 2, "02000000000A", "Updated")
        assertThat(state.discoveredDevices.single().name).isEqualTo("Updated")
        update(5, 2, "02000000000A", "Updated")
        update(24, 2, "02000000000A", "Updated")
        assertThat(state.discoveredDevices).isEmpty()
        update(24, 3, "02000000000B", "Other")
        state = BtReducer.beforeCommand(state, BtCommands.startDiscovery())
        assertThat(state.discoveredDevices).isEmpty()
        assertThat(state.pairedDevices.single().name).isEqualTo("Updated")
    }

    @Test fun invalidFramesAndOtherModulesDoNotClobberState() {
        update(9, 3)
        update(8, null, "101")
        val original = state
        update(8)
        update(9, 99)
        update(29, -2)
        update(12, -1)
        update(25)
        update(42, 2)
        update(49, 1) // stale FinalBt mic symbol
        update(777, 0)
        assertThat(BtReducer.reduce(state, ModuleUpdate(Modules.MAIN, 9, intArrayOf(0)))).isEqualTo(original)
    }

    @Test fun historySyncWaitsForEachLoadToFinishAndAbortsOnDisconnect() {
        val sync = BtHistorySync()
        fun pbap(value: Int) = sync.onUpdate(ModuleUpdate(Modules.BT, 29, intArrayOf(value)))
        assertThat(sync.start().code).isEqualTo(35)
        assertThat(pbap(3)).isNull()
        assertThat(pbap(4)).isNull()
        assertThat(pbap(3)?.code).isEqualTo(36)
        assertThat(pbap(3)).isNull()
        assertThat(pbap(4)).isNull()
        assertThat(pbap(0)?.code).isEqualTo(37)
        assertThat(pbap(4)).isNull()
        assertThat(pbap(3)).isNull()
        sync.start()
        pbap(4)
        sync.onUpdate(ModuleUpdate(Modules.BT, 9, intArrayOf(0)))
        assertThat(pbap(3)).isNull()
    }
}
