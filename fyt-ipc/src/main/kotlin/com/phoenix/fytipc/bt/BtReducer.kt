package com.phoenix.fytipc.bt

import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules

object BtReducer {
    /** Pair/discovery streams have no verified "clear" frame. Reset them when requesting a new list. */
    fun beforeCommand(state: BtState, command: ModuleCommand): BtState {
        if (command.module != Modules.BT) return state
        return when (command.code) {
            BtCodes.C_QUERY_PAIR -> state.copy(pairedDevices = emptyList())
            BtCodes.C_DISCOVER -> if (command.ints?.firstOrNull() == 1) {
                state.copy(discoveredDevices = emptyList(), pairResult = null)
            } else state
            BtCodes.C_CONNECT_DEVICE -> state.copy(pairResult = null)
            else -> state
        }
    }

    fun reduce(state: BtState, update: ModuleUpdate): BtState {
        if (update.module != Modules.BT) return state
        val text = update.strings?.firstOrNull()
        val value = update.int0
        return when (update.code) {
            BtCodes.U_PHONE_STATE -> {
                val next = BtCallState.entries.firstOrNull { it.code == value } ?: return state
                when {
                    !next.connected -> state.withoutPhone().copy(callState = next)
                    state.inCall && !next.inCall -> state.withoutCall().copy(callState = next)
                    else -> state.copy(callState = next)
                }
            }
            BtCodes.U_PHONE_MAC_ADDR -> {
                val mac = if (text == "") "" else BtPayloadParser.compactAddress(text ?: return state) ?: return state
                // Device callbacks may arrive before or after U_PHONE_STATE. Never mix two books.
                val base = if (state.phoneMac.isNotEmpty() && mac != state.phoneMac) {
                    state.withoutPhone()
                } else state
                base.copy(phoneMac = mac)
            }
            BtCodes.U_PHONE_NAME -> state.copy(phoneName = text ?: return state)
            BtCodes.U_PHONE_NUMBER -> {
                val row = update.strings?.takeIf { it.isNotEmpty() } ?: return state
                // Bt.phoneNumber: one string = current; two strings = held, current.
                if (row.size == 1) state.copy(phoneNumber = text.orEmpty(), heldNumber = "")
                else state.copy(phoneNumber = row.getOrNull(1).orEmpty(), heldNumber = text.orEmpty())
            }
            BtCodes.U_RING_TIME -> state.copy(ringTimeMs = value?.takeIf { it >= 0 } ?: return state)
            BtCodes.U_TALK_TIME -> state.copy(talkTimeMs = value?.takeIf { it >= 0 } ?: return state)
            BtCodes.U_LOCAL_MAC_ADDR -> state.copy(localMac = text ?: return state)
            BtCodes.U_LOCAL_NAME -> state.copy(localName = text ?: return state)
            BtCodes.U_PIN_CODE -> state.copy(pin = text ?: return state)
            BtCodes.U_HFP -> state.copy(hfp = value.asFlag() ?: return state)
            BtCodes.U_MIC_SWITCH -> state.copy(micMuted = value.asFlag() ?: return state)
            BtCodes.U_AUTOPICK -> state.copy(autoAnswer = (value ?: return state) > 0)
            BtCodes.U_BT_POWER_ON -> when (value.asFlag()) {
                true -> state.copy(powered = true)
                false -> state.withoutPhone().copy(
                    powered = false, callState = BtCallState.DISCONNECTED, discoveredDevices = emptyList(),
                )
                null -> state
            }
            BtCodes.U_PAIR_RESULT -> state.copy(pairResult = value ?: return state)
            BtCodes.U_PBAP_STATE -> {
                val next = BtPbapState.entries.firstOrNull { it.code == value } ?: return state
                if (next == BtPbapState.LOAD && !state.syncingContacts) {
                    state.copy(pbapState = next, contacts = emptyList())
                } else state.copy(pbapState = next)
            }
            BtCodes.U_BOOK -> {
                if (!state.connected || !state.syncingContacts) return state
                val contact = BtPayloadParser.contact(update) ?: return state
                if (contact in state.contacts) return state
                state.copy(contacts = state.contacts + contact)
            }
            BtCodes.U_RECORD -> {
                if (!state.connected) return state
                val record = BtPayloadParser.record(update) ?: return state
                if (record in state.history) return state
                val history = state.history.toMutableList()
                val index = history.indexOfFirst { it.date < record.date }
                history.add(if (index < 0) history.size else index, record)
                state.copy(history = history)
            }
            BtCodes.U_PAIR_LIST, BtCodes.U_SEARCH_LIST -> {
                val device = BtPayloadParser.device(update) ?: return state
                val discovered = state.discoveredDevices.filterNot { it.address == device.address }
                if (update.code == BtCodes.U_PAIR_LIST) {
                    state.copy(
                        pairedDevices = state.pairedDevices.filterNot { it.address == device.address } + device,
                        discoveredDevices = discovered,
                    )
                } else if (state.pairedDevices.none { it.address == device.address }) {
                    state.copy(discoveredDevices = discovered + device)
                } else state
            }
            else -> state
        }
    }

    private fun Int?.asFlag(): Boolean? = when (this) {
        0 -> false
        1 -> true
        else -> null
    }

    private fun BtState.withoutCall() = copy(
        phoneNumber = "", heldNumber = "", ringTimeMs = 0, talkTimeMs = 0, micMuted = false,
    )

    private fun BtState.withoutPhone() = withoutCall().copy(
        phoneName = "", phoneMac = "", hfp = false, pbapState = BtPbapState.DISCONNECTED,
        contacts = emptyList(), history = emptyList(),
    )
}
