package com.phoenix.fytipc.bt

import java.time.LocalDateTime

enum class BtCallState(val code: Int) {
    DISCONNECTED(0), LINK(1), CONNECTED(2), DIAL(3), RING(4), TALK(5), PAIR(6), CONSOLIDATED(7);

    val inCall: Boolean get() = this == DIAL || this == RING || this == TALK || this == CONSOLIDATED
    val connected: Boolean get() = this == CONNECTED || inCall
}

enum class BtPbapState(val code: Int) {
    DISCONNECTED(0), CONNECTED(1), LOAD(2), RECORD_CONNECTED(3), RECORD_LOAD(4)
}

/** U_RECORD wire types, not Android CallLog.Calls types. */
enum class BtCallType(val code: Int) { OUTGOING(4), INCOMING(5), MISSED(6) }

data class BtContact(val name: String, val number: String) {
    override fun toString() = "BtContact(redacted)"
}

data class BtCallRecord(val type: BtCallType, val number: String, val date: LocalDateTime) {
    override fun toString() = "BtCallRecord(type=$type)"
}

data class BtDevice(val address: String, val name: String, val index: Int) {
    override fun toString() = "BtDevice(index=$index)"
}

/** Process-local snapshot. The paired phone name is not the caller's name. */
data class BtState(
    val callState: BtCallState = BtCallState.DISCONNECTED,
    val phoneMac: String = "",
    val phoneName: String = "",
    val phoneNumber: String = "",
    val heldNumber: String = "",
    val ringTimeMs: Int = 0,
    val talkTimeMs: Int = 0,
    val localMac: String = "",
    val localName: String = "",
    val pin: String = "",
    val hfp: Boolean = false,
    val micMuted: Boolean = false,
    val autoAnswer: Boolean = false,
    val powered: Boolean? = null,
    val pairResult: Int? = null,
    val pbapState: BtPbapState = BtPbapState.DISCONNECTED,
    val contacts: List<BtContact> = emptyList(),
    val history: List<BtCallRecord> = emptyList(),
    val pairedDevices: List<BtDevice> = emptyList(),
    val discoveredDevices: List<BtDevice> = emptyList(),
) {
    val connected: Boolean get() = callState.connected
    val inCall: Boolean get() = callState.inCall
    val talkSeconds: Int get() = talkTimeMs / 1_000
    val syncingContacts: Boolean get() = pbapState == BtPbapState.LOAD
    val syncingHistory: Boolean get() = pbapState == BtPbapState.RECORD_LOAD

    /** Local only, like the vendor's Bt_Info database. A later PBAP download may restore rows. */
    fun deleteHistory(record: BtCallRecord? = null): BtState =
        copy(history = if (record == null) emptyList() else history - record)

    override fun toString() = "BtState(callState=$callState, pbapState=$pbapState, powered=$powered)"
}
