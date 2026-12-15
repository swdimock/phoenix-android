package com.phoenix.launcher.phone

import com.phoenix.fytipc.ConnectionState
import com.phoenix.fytipc.FytToolkit
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.bt.BtCallRecord
import com.phoenix.fytipc.bt.BtCallState
import com.phoenix.fytipc.bt.BtCodes
import com.phoenix.fytipc.bt.BtCommands
import com.phoenix.fytipc.bt.BtHistorySync
import com.phoenix.fytipc.bt.BtReducer
import com.phoenix.fytipc.bt.BtState
import com.phoenix.launcher.vehicle.retryForever
import com.phoenix.launcher.vehicle.trySend
import com.phoenix.launcher.vehicle.updatesOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Process-local only. Never send phone data through the launcher's command recorder or logs. */
class PhoneRepository internal constructor(
    private val appScope: CoroutineScope,
    private val toolkit: FytToolkit,
    dispatcher: CoroutineDispatcher,
) {
    constructor(appScope: CoroutineScope, toolkit: FytToolkit) : this(appScope, toolkit, Dispatchers.Default)

    private val snapshot = MutableStateFlow(BtState())
    val state: StateFlow<BtState> = snapshot.asStateFlow()
    internal val connection = toolkit.connectionState

    // Serialize user writes (especially rapid DTMF), PBAP continuations and local deletions.
    private val serial = Mutex()
    private var historySync = BtHistorySync()

    init {
        appScope.launch(dispatcher) {
            connection.collectLatest { link ->
                serial.withLock {
                    snapshot.value = BtState()
                    historySync = BtHistorySync()
                }
                if (link != ConnectionState.CONNECTED) return@collectLatest

                // One ordered module subscription. allUpdates can drop rows, and separate flows
                // for BOOK and PBAP_STATE could reorder the start/end markers around a burst.
                toolkit.updatesOf(Modules.BT, *BtCodes.subscriptions).retryForever(2_000).collect { event ->
                    serial.withLock {
                        val old = snapshot.value
                        val next = BtReducer.reduce(old, event)
                        snapshot.value = next
                        if (old.phoneMac != next.phoneMac || !next.connected) historySync = BtHistorySync()
                        historySync.onUpdate(event)?.let { send(it) }
                    }
                }
            }
        }
    }

    private suspend fun send(command: ModuleCommand) {
        if (connection.value != ConnectionState.CONNECTED) return
        snapshot.value = BtReducer.beforeCommand(snapshot.value, command)
        if (!toolkit.trySend(command)) historySync = BtHistorySync()
    }

    private fun request(command: (BtState) -> ModuleCommand?) {
        if (connection.value != ConnectionState.CONNECTED) return
        val phone = state.value.phoneMac
        appScope.launch {
            serial.withLock {
                val current = snapshot.value
                if (connection.value != ConnectionState.CONNECTED || phone != current.phoneMac) return@withLock
                val validated = try {
                    command(current)
                } catch (_: IllegalArgumentException) {
                    // The codec rejects malformed user/device strings. Don't log their contents.
                    return@withLock
                }
                validated?.let { send(it) }
            }
        }
    }

    fun dial(number: String) = request {
        if (it.callState == BtCallState.CONNECTED) dialCommand(number) else null
    }

    fun redial() = request { if (it.callState == BtCallState.CONNECTED) BtCommands.redial() else null }
    fun answer() = request { if (it.callState == BtCallState.RING) BtCommands.answer() else null }
    fun reject() = request { if (it.callState == BtCallState.RING) BtCommands.reject() else null }
    fun hangup() = request { if (it.inCall) BtCommands.hangup() else null }
    fun toggleMicMute() = request { if (it.inCall) BtCommands.toggleMicMute() else null }
    fun toggleAudioRoute() = request { if (it.inCall) BtCommands.toggleAudioRoute() else null }
    fun sendDtmf(key: Char) = request {
        if (it.inCall && it.callState != BtCallState.RING && key in "0123456789*#") BtCommands.sendDtmf(key) else null
    }

    fun syncContacts() = request { if (it.canSync) BtCommands.syncContacts() else null }
    fun syncHistory() = request { if (it.canSync) historySync.start() else null }

    /** Vendor commands 40/41 would delete pairings. This affects only the current session. */
    fun deleteHistory(record: BtCallRecord? = null) = request {
        snapshot.value = it.deleteHistory(record)
        null
    }

    fun queryPairList() = request { BtCommands.queryPairList() }
    fun startDiscovery() = request { if (!it.inCall) BtCommands.startDiscovery() else null }
    fun stopDiscovery() = request { BtCommands.stopDiscovery() }
    fun connectDevice(address: String) = request {
        if (!it.inCall) BtCommands.connectDevice(address) else null
    }
    fun disconnectDevice() = request {
        if (it.callState == BtCallState.CONNECTED) BtCommands.disconnectDevice() else null
    }
    fun setLocalName(name: String) = request { BtCommands.setLocalName(name.trim()) }
    fun setPin(pin: String) = request { BtCommands.setPin(pin) }
    fun setAutoAnswer(enabled: Boolean) = request { BtCommands.setAutoAnswer(enabled) }
    fun setPower(enabled: Boolean) = request { if (!it.inCall) BtCommands.setPower(enabled) else null }
    fun reset() = request { if (!it.inCall) BtCommands.reset() else null }
}

internal val BtState.canSync: Boolean
    get() = callState == BtCallState.CONNECTED && !syncingContacts && !syncingHistory

// U_RECORD can include non-dialable identifiers (e.g. withheld calls).
internal fun dialCommand(number: String): ModuleCommand? = try {
    BtCommands.dial(number)
} catch (_: IllegalArgumentException) {
    null
}
