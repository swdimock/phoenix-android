package com.phoenix.mocksyums.sim

import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.bt.BtCallRecord
import com.phoenix.fytipc.bt.BtCallState
import com.phoenix.fytipc.bt.BtCallType
import com.phoenix.fytipc.bt.BtCodes
import com.phoenix.fytipc.bt.BtDevice
import com.phoenix.fytipc.bt.BtPbapState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** In-memory HFP/PBAP stand-in. No Android Bluetooth, telephony, contacts or real device data. */
class BtSimulator(
    private val scope: CoroutineScope,
    private val publish: (ModuleUpdate) -> Unit,
) {
    private val devices = listOf(
        BtDevice("020000000001", "Demo Phone", 1),
        BtDevice("020000000002", "Road Trip", 2),
        BtDevice("020000000003", "Nearby Phone", 3),
    )
    private val paired = devices.take(2).toMutableList()
    private var phone = devices.first()
    private val records = mutableMapOf(
        phone.address to mutableListOf(
            BtCallRecord(BtCallType.OUTGOING, "2025550102", LocalDateTime.now().minusHours(1)),
            BtCallRecord(BtCallType.INCOMING, "2025550101", LocalDateTime.now().minusHours(2)),
            BtCallRecord(BtCallType.MISSED, "2025550103", LocalDateTime.now().minusDays(1)),
        ),
    )

    private var awake = false
    private var power = true
    private var name = "Phoenix"
    private var pin = "0000"
    private var autoPick = -1
    private var call = BtCallState.DISCONNECTED
    private var number = ""
    private var outgoing = false
    private var muted = false
    private var hfp = true
    private var elapsed = 0
    private var timer: Job? = null

    @Synchronized
    fun coldBoot() {
        awake = true
        scalar(BtCodes.U_BT_POWER_ON, if (power) 1 else 0)
        text(BtCodes.U_LOCAL_MAC_ADDR, "020000000000")
        text(BtCodes.U_LOCAL_NAME, name)
        text(BtCodes.U_PIN_CODE, pin)
        scalar(BtCodes.U_AUTOPICK, autoPick)
        if (power) connect(phone) else disconnect()
        publishPaired()
    }

    @Synchronized
    fun sleep() {
        awake = false
        disconnect()
    }

    /** Debug trigger. An unanswered call becomes missed after 30 simulated seconds. */
    @Synchronized
    fun incomingCall(number: String = "2025550101") {
        if (call == BtCallState.CONNECTED) startCall(number, false)
    }

    @Synchronized
    fun onCommand(cmd: ModuleCommand) {
        if (!awake || cmd.module != Modules.BT || (!power && cmd.code != BtCodes.C_BT_POWER_ON)) return
        val arg = cmd.ints?.firstOrNull()
        val value = cmd.strings?.firstOrNull()
        when (cmd.code) {
            BtCodes.C_DIAL -> if (call == BtCallState.CONNECTED && !value.isNullOrBlank()) startCall(value, true)
            BtCodes.C_REDIAL -> if (call == BtCallState.CONNECTED) {
                records[phone.address]?.firstOrNull { it.type == BtCallType.OUTGOING }?.let { startCall(it.number, true) }
            }
            BtCodes.C_PICKUP -> if (call == BtCallState.RING) talk()
            BtCodes.C_REJECT_RING -> if (call == BtCallState.RING) endCall()
            BtCodes.C_HANG -> if (call.inCall) endCall()
            BtCodes.C_KEY -> when (val key = arg ?: return) {
                0 -> if (call == BtCallState.RING) talk() else if (call == BtCallState.CONNECTED && number.isNotEmpty()) {
                    startCall(number, true)
                }
                1 -> if (call.inCall) endCall()
                // In-call tones must not overwrite the other party's number.
                in 2..14 -> if (call == BtCallState.CONNECTED) setNumber(number + "0123456789+*#"[key - 2])
            }
            BtCodes.C_NUMBER -> if (call == BtCallState.CONNECTED && value != null) setNumber(value)
            BtCodes.C_CLEAR -> if (call == BtCallState.CONNECTED) {
                when (arg) {
                    0 -> setNumber(number.dropLast(1))
                    1 -> setNumber("")
                }
            }
            BtCodes.C_MIC_SWITCH -> if (call == BtCallState.TALK) {
                muted = !muted
                scalar(BtCodes.U_MIC_SWITCH, if (muted) 1 else 0)
            }
            BtCodes.C_HFP -> if (call.inCall && arg == 2) {
                hfp = !hfp
                scalar(BtCodes.U_HFP, if (hfp) 1 else 0)
            }
            BtCodes.C_DOWNLOAD_BOOK -> if (call.connected) downloadBook()
            BtCodes.C_BT_DIAL_RECORD -> downloadHistory(BtCallType.OUTGOING)
            BtCodes.C_BT_RING_RECORD -> downloadHistory(BtCallType.INCOMING)
            BtCodes.C_BT_HANG_RECORD -> downloadHistory(BtCallType.MISSED)
            BtCodes.C_QUERY_PAIR -> publishPaired()
            BtCodes.C_DISCOVER -> {
                if (arg == 1) devices.filterNot { it in paired }.forEach { device(BtCodes.U_SEARCH_LIST, it) }
                publish(ModuleUpdate(Modules.BT, BtCodes.U_SEARCH_LIST)) // end of discovery
            }
            BtCodes.C_CONNECT_DEVICE -> if (!call.inCall) {
                val target = devices.firstOrNull { it.address == value }
                if (target != null) {
                    disconnect()
                    if (target !in paired) paired.add(target)
                    scalar(BtCodes.U_PHONE_STATE, BtCallState.LINK.code)
                    connect(target)
                    publishPaired()
                }
                scalar(BtCodes.U_PAIR_RESULT, if (target != null) 1 else 0)
            }
            BtCodes.C_LINK_CUT -> if (arg == 1) disconnect()
            BtCodes.C_LOCAL_NAME -> if (!value.isNullOrBlank()) {
                name = value
                text(BtCodes.U_LOCAL_NAME, name)
            }
            BtCodes.C_PIN_CODE -> if (!value.isNullOrBlank()) {
                pin = value
                text(BtCodes.U_PIN_CODE, pin)
            }
            BtCodes.C_AUTOPICK -> if (arg != null) {
                autoPick = arg
                scalar(BtCodes.U_AUTOPICK, autoPick)
            }
            BtCodes.C_BT_POWER_ON -> if (arg == 0 || arg == 1) {
                power = arg == 1
                if (power) coldBoot() else {
                    disconnect()
                    scalar(BtCodes.U_BT_POWER_ON, 0)
                }
            }
            BtCodes.C_RESET -> {
                name = "Phoenix"
                pin = "0000"
                autoPick = -1
                coldBoot()
            }
        }
    }

    private fun connect(target: BtDevice) {
        phone = target
        text(BtCodes.U_PHONE_MAC_ADDR, phone.address)
        text(BtCodes.U_PHONE_NAME, phone.name)
        idle(BtCallState.CONNECTED)
        scalar(BtCodes.U_PBAP_STATE, BtPbapState.CONNECTED.code)
    }

    private fun disconnect() {
        idle(BtCallState.DISCONNECTED)
        text(BtCodes.U_PHONE_MAC_ADDR, "")
        text(BtCodes.U_PHONE_NAME, "")
        scalar(BtCodes.U_PBAP_STATE, BtPbapState.DISCONNECTED.code)
    }

    private fun idle(state: BtCallState) {
        timer?.cancel()
        timer = null
        call = state
        muted = false
        hfp = state.connected
        scalar(BtCodes.U_PHONE_STATE, call.code)
        setNumber("")
        scalar(BtCodes.U_RING_TIME, 0)
        scalar(BtCodes.U_TALK_TIME, 0)
        scalar(BtCodes.U_MIC_SWITCH, 0)
        scalar(BtCodes.U_HFP, if (hfp) 1 else 0)
    }

    private fun startCall(number: String, outgoing: Boolean) {
        this.outgoing = outgoing
        elapsed = 0
        setNumber(number)
        call = if (outgoing) BtCallState.DIAL else BtCallState.RING
        scalar(BtCodes.U_PHONE_STATE, call.code)
        timer = scope.launch {
            while (isActive) {
                delay(1_000)
                synchronized(this@BtSimulator) { if (isActive) tick() }
            }
        }
    }

    @Synchronized
    internal fun tick() {
        elapsed++
        when (call) {
            BtCallState.DIAL -> if (elapsed >= 2) talk()
            BtCallState.RING -> {
                scalar(BtCodes.U_RING_TIME, elapsed * 1_000)
                if (autoPick > 0 && elapsed >= autoPick) talk() else if (elapsed >= 30) endCall()
            }
            BtCallState.TALK -> scalar(BtCodes.U_TALK_TIME, elapsed * 1_000)
            else -> Unit
        }
    }

    private fun talk() {
        elapsed = 0
        call = BtCallState.TALK
        scalar(BtCodes.U_PHONE_STATE, call.code)
        scalar(BtCodes.U_TALK_TIME, 0)
    }

    private fun endCall() {
        val type = when {
            outgoing -> BtCallType.OUTGOING
            call == BtCallState.RING -> BtCallType.MISSED
            else -> BtCallType.INCOMING
        }
        val row = BtCallRecord(type, number, LocalDateTime.now())
        records.getOrPut(phone.address) { mutableListOf() }.add(0, row)
        idle(BtCallState.CONNECTED)
        record(row)
    }

    private fun downloadBook() {
        scalar(BtCodes.U_PBAP_STATE, BtPbapState.LOAD.code)
        if (phone == devices.first()) {
            text(BtCodes.U_BOOK, "Alex Morgan/M", "2025550101")
            text(BtCodes.U_BOOK, "Casey Lane/H", "2025550102")
            text(BtCodes.U_BOOK, "Sam Rivera", "2025550103")
        } else {
            text(BtCodes.U_BOOK, "Roadside", "2025550110")
        }
        scalar(BtCodes.U_PBAP_STATE, BtPbapState.CONNECTED.code)
    }

    private fun downloadHistory(type: BtCallType) {
        if (!call.connected) return
        scalar(BtCodes.U_PBAP_STATE, BtPbapState.RECORD_LOAD.code)
        records[phone.address]?.filter { it.type == type }?.forEach(::record)
        scalar(BtCodes.U_PBAP_STATE, BtPbapState.RECORD_CONNECTED.code)
    }

    private fun record(row: BtCallRecord) {
        val fields = arrayOf("", row.number, row.date.format(DATE))
        publish(ModuleUpdate(Modules.BT, BtCodes.U_RECORD, intArrayOf(row.type.code), strings = fields))
    }

    private fun publishPaired() = paired.forEach { device(BtCodes.U_PAIR_LIST, it) }

    private fun device(code: Int, device: BtDevice) {
        publish(ModuleUpdate(Modules.BT, code, intArrayOf(device.index), strings = arrayOf(device.address, device.name)))
    }

    private fun setNumber(value: String) {
        number = value
        text(BtCodes.U_PHONE_NUMBER, value)
    }

    private fun scalar(code: Int, value: Int) = publish(ModuleUpdate(Modules.BT, code, intArrayOf(value)))
    private fun text(code: Int, vararg value: String) = publish(ModuleUpdate(Modules.BT, code, strings = arrayOf(*value)))

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss", Locale.ROOT)
    }
}
