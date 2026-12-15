package com.phoenix.fytipc.bt

import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules

/**
 * Ipc_New / ModuleProxy command shapes, checked against com.syu.ms f0.g.G2 and f0.b.
 * Do not log commands: numbers, device addresses, names and pairing PINs travel as strings.
 */
object BtCommands {
    private fun command(code: Int) = ModuleCommand(Modules.BT, code)
    private fun command(code: Int, value: Int) = ModuleCommand(Modules.BT, code, ints = intArrayOf(value))
    private fun command(code: Int, value: String): ModuleCommand {
        require(value.none(Char::isISOControl)) { "Invalid Bluetooth text" }
        return ModuleCommand(Modules.BT, code, strings = arrayOf(value))
    }

    fun dial(number: String) = command(BtCodes.C_DIAL, dialString(number))
    fun redial() = command(BtCodes.C_REDIAL)
    fun answer() = command(BtCodes.C_PICKUP)
    fun hangup() = command(BtCodes.C_HANG)
    fun reject() = command(BtCodes.C_REJECT_RING)
    fun setNumber(number: String) = command(BtCodes.C_NUMBER, dialString(number))
    fun clearNumber(all: Boolean) = command(BtCodes.C_CLEAR, if (all) 1 else 0)

    fun sendDtmf(key: Char): ModuleCommand {
        // FinalBt.KEY_N0..KEY_N9, KEY_NX, KEY_NJ. 0/1 are dial/hang, 12 is '+'.
        val code = when (key) {
            in '0'..'9' -> key.digitToInt() + 2
            '*' -> 13
            '#' -> 14
            else -> throw IllegalArgumentException("Invalid DTMF key")
        }
        return command(BtCodes.C_KEY, code)
    }

    fun toggleAudioRoute() = command(BtCodes.C_HFP, 2)
    // Page_Dial -> Bt_IpcObj.MicSwitch -> Ipc_New.micSwitch; 50 is connectSMS on this APK!
    fun toggleMicMute() = command(BtCodes.C_MIC_SWITCH)
    fun syncContacts() = command(BtCodes.C_DOWNLOAD_BOOK)

    /** Downloads are sequential: see [BtHistorySync]. Commands 40/41 are NOT call log deletion. */
    fun syncHistory(type: BtCallType) = command(
        when (type) {
            BtCallType.OUTGOING -> BtCodes.C_BT_DIAL_RECORD
            BtCallType.INCOMING -> BtCodes.C_BT_RING_RECORD
            BtCallType.MISSED -> BtCodes.C_BT_HANG_RECORD
        },
    )

    fun queryPairList() = command(BtCodes.C_QUERY_PAIR, 0)
    fun startDiscovery() = command(BtCodes.C_DISCOVER, 1)
    fun stopDiscovery() = command(BtCodes.C_DISCOVER, 0)
    fun connectDevice(address: String) = command(
        BtCodes.C_CONNECT_DEVICE,
        requireNotNull(BtPayloadParser.compactAddress(address)) { "Invalid Bluetooth address" },
    )

    // f0.b.M: 1 = CD (disconnect), 0 = CC (connect). Other FYT platforms may invert this.
    fun disconnectDevice() = command(BtCodes.C_LINK_CUT, 1)
    fun setLocalName(name: String): ModuleCommand {
        require(name.isNotBlank()) { "Empty Bluetooth name" }
        return command(BtCodes.C_LOCAL_NAME, name)
    }

    fun setPin(pin: String): ModuleCommand {
        require(pin.isNotEmpty() && pin.all { it in '0'..'9' }) { "Invalid Bluetooth PIN" }
        return command(BtCodes.C_PIN_CODE, pin)
    }

    fun setAutoAnswer(enabled: Boolean) = command(BtCodes.C_AUTOPICK, if (enabled) 5 else -1)
    fun setPower(enabled: Boolean) = command(BtCodes.C_BT_POWER_ON, if (enabled) 1 else 0)
    fun reset() = command(BtCodes.C_RESET)

    private fun dialString(number: String): String {
        val value = number.filterNot { it in " ()-." }
        val body = value.removePrefix("+")
        require(body.isNotEmpty() && body.all { it in '0'..'9' || it == '*' || it == '#' }) {
            "Invalid Bluetooth number"
        }
        return value
    }
}
