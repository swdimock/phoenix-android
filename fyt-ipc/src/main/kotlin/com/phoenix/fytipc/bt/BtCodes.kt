package com.phoenix.fytipc.bt

/**
 * Module 2, new-service branch of com.syu.app.ipc.Bt_IpcObj (unit-20261212-145508).
 * Names from com.lsec.core.util.data.FinalBt. Command and update numbers are independent.
 */
object BtCodes {
    const val U_PAIR_LIST = 5
    const val U_PHONE_MAC_ADDR = 6
    const val U_PHONE_NAME = 7
    const val U_PHONE_NUMBER = 8
    const val U_PHONE_STATE = 9
    const val U_RING_TIME = 11
    const val U_TALK_TIME = 12
    const val U_LOCAL_MAC_ADDR = 14
    const val U_LOCAL_NAME = 15
    const val U_PIN_CODE = 16
    const val U_HFP = 18
    const val U_AUTOPICK = 20
    const val U_BOOK = 22
    const val U_SEARCH_LIST = 24
    const val U_PAIR_RESULT = 25
    const val U_PBAP_STATE = 29
    const val U_BT_POWER_ON = 31
    const val U_RECORD = 35
    const val U_MIC_SWITCH = 42 // Ipc_NewNotifyPage.onNotify(Page_Dial) -> updateMicSwitch
    // Stale FinalBt symbol. Not subscribed: the captured service emits mic state on 42.
    const val U_BT_MIC_MUTE = 49

    val subscriptions: IntArray
        get() = intArrayOf(
            U_PHONE_MAC_ADDR, U_PHONE_NAME, U_PHONE_NUMBER, U_PHONE_STATE, U_RING_TIME, U_TALK_TIME,
            U_LOCAL_MAC_ADDR, U_LOCAL_NAME, U_PIN_CODE, U_HFP, U_AUTOPICK, U_BT_POWER_ON, U_MIC_SWITCH,
            U_PBAP_STATE, U_BOOK, U_RECORD, U_PAIR_LIST, U_SEARCH_LIST, U_PAIR_RESULT,
        )

    const val C_QUERY_PAIR = 5
    const val C_KEY = 6
    const val C_DIAL = 7
    const val C_REDIAL = 8
    const val C_PICKUP = 9
    const val C_HANG = 10
    const val C_REJECT_RING = 11
    const val C_NUMBER = 12
    const val C_LINK_CUT = 13
    const val C_HFP = 14
    const val C_CLEAR = 15
    const val C_RESET = 17
    const val C_PIN_CODE = 18
    const val C_LOCAL_NAME = 19
    const val C_DISCOVER = 20
    const val C_CONNECT_DEVICE = 24
    const val C_DOWNLOAD_BOOK = 26
    const val C_AUTOPICK = 28
    const val C_BT_POWER_ON = 29
    const val C_BT_DIAL_RECORD = 35
    const val C_BT_RING_RECORD = 36
    const val C_BT_HANG_RECORD = 37

    // Despite the names, these target pairings, NOT call history (Ipc_New.deleteConnectedDevice).
    const val C_BT_DEL_RECORD_ONE = 40
    const val C_BT_DEL_RECORD_ALL = 41
    const val C_MIC_SWITCH = 42 // Ipc_New.micSwitch(), distinct from FinalBt.C_BT_MIC_MUTE
    const val C_BT_MIC_MUTE = 50 // Stale FinalBt symbol. Ipc_New uses 50 for connectSMS!
}
