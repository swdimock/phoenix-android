package com.phoenix.fytipc.bt

import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules

/**
 * Page_History downloads each direction separately. Send [start]'s command once, then send each
 * non-null result of [onUpdate] on the same serial BT stream as BtReducer. A cached idle state
 * isn't completion: we must see RECORD_LOAD first. A new start can retry a silent module.
 */
class BtHistorySync {
    private var pending: BtCallType? = null
    private var loading = false

    @Synchronized
    fun start(): ModuleCommand {
        pending = BtCallType.OUTGOING
        loading = false
        return BtCommands.syncHistory(BtCallType.OUTGOING)
    }

    @Synchronized
    fun onUpdate(update: ModuleUpdate): ModuleCommand? {
        if (update.module != Modules.BT || pending == null) return null
        when (update.code) {
            BtCodes.U_PHONE_STATE -> if (BtCallState.entries.any { it.code == update.int0 && !it.connected }) {
                pending = null
            }
            BtCodes.U_BT_POWER_ON -> if (update.int0 == 0) pending = null
            BtCodes.U_PBAP_STATE -> when (update.int0) {
                BtPbapState.RECORD_LOAD.code -> loading = true
                BtPbapState.RECORD_CONNECTED.code, BtPbapState.CONNECTED.code,
                BtPbapState.DISCONNECTED.code -> if (loading) {
                    loading = false
                    pending = when (pending) {
                        BtCallType.OUTGOING -> BtCallType.INCOMING
                        BtCallType.INCOMING -> BtCallType.MISSED
                        else -> null
                    }
                    return pending?.let(BtCommands::syncHistory)
                }
                BtPbapState.LOAD.code -> pending = null
            }
        }
        return null
    }
}
