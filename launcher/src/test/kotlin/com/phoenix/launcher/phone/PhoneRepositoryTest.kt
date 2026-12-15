package com.phoenix.launcher.phone

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ConnectionState
import com.phoenix.fytipc.FytModule
import com.phoenix.fytipc.FytToolkit
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.bt.BtCallState
import com.phoenix.fytipc.bt.BtCallType
import com.phoenix.fytipc.bt.BtCodes
import com.phoenix.fytipc.bt.BtCommands
import com.phoenix.fytipc.bt.BtPbapState
import com.phoenix.fytipc.bt.BtState
import com.phoenix.launcher.vehicle.UnavailableToolkit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneRepositoryTest {
    private val link = MutableStateFlow(ConnectionState.CONNECTED)
    private val events = MutableSharedFlow<ModuleUpdate>(extraBufferCapacity = 4096)
    private val registrations = mutableListOf<List<Int>>()
    private val sent = mutableListOf<ModuleCommand>()
    private var writeDelay = 0L
    private val toolkit = object : FytToolkit by UnavailableToolkit {
        override val connectionState = link

        override fun module(id: Int): FytModule {
            check(id == Modules.BT)
            return object : FytModule by UnavailableToolkit.module(id) {
                override fun updates(vararg codes: Int) = events.filter { it.module == id && it.code in codes }
                    .also { registrations.add(codes.toList()) }

                override suspend fun cmd(command: ModuleCommand) {
                    delay(writeDelay)
                    sent.add(command)
                }
            }
        }
    }

    private fun TestScope.start(): PhoneRepository {
        val repository = PhoneRepository(backgroundScope, toolkit, StandardTestDispatcher(testScheduler))
        runCurrent()
        call(BtCallState.CONNECTED)
        runCurrent()
        return repository
    }

    private fun update(code: Int, value: Int? = null, vararg strings: String) {
        check(events.tryEmit(ModuleUpdate(Modules.BT, code, value?.let { intArrayOf(it) }, strings = arrayOf(*strings))))
    }

    private fun call(state: BtCallState) = update(BtCodes.U_PHONE_STATE, state.code)
    private fun pbap(state: BtPbapState) = update(BtCodes.U_PBAP_STATE, state.code)

    @Test
    fun `single subscription preserves PBAP markers and every row across a large burst`() = runTest {
        val repository = start()
        assertThat(registrations).containsExactly(BtCodes.subscriptions.toList())
        repository.syncContacts()
        runCurrent()
        assertThat(sent).containsExactly(BtCommands.syncContacts())
        pbap(BtPbapState.LOAD)
        repeat(2_000) { update(BtCodes.U_BOOK, null, "Contact $it/M", "202555${1000 + it}") }
        pbap(BtPbapState.CONNECTED)
        update(BtCodes.U_PHONE_NUMBER, null, "+12025552999")
        call(BtCallState.RING)
        runCurrent()
        val state = repository.state.value
        assertThat(state.contacts).hasSize(2_000)
        assertThat(state.syncingContacts).isFalse()
        assertThat(state.callState).isEqualTo(BtCallState.RING)
        assertThat(PhoneBook(state.contacts).name(state.phoneNumber)).isEqualTo("Contact 1999")
    }

    @Test
    fun `process continues receiving calls while idle and forgets private data on service loss`() = runTest {
        val repository = start()
        update(BtCodes.U_PHONE_NAME, null, "Demo Phone")
        update(BtCodes.U_PIN_CODE, null, "0000")
        update(BtCodes.U_PHONE_NUMBER, null, "2025550101")
        call(BtCallState.RING)
        runCurrent()
        assertThat(repository.state.value.inCall).isTrue()
        link.value = ConnectionState.CONNECTING
        runCurrent()
        assertThat(repository.state.value).isEqualTo(BtState())
        assertThat(events.subscriptionCount.value).isEqualTo(0)
        repository.reset()
        repository.dial("2025550101")
        link.value = ConnectionState.CONNECTED
        runCurrent()
        assertThat(sent).isEmpty()
        assertThat(events.subscriptionCount.value).isEqualTo(1)
        call(BtCallState.RING)
        runCurrent()
        assertThat(repository.state.value.callState).isEqualTo(BtCallState.RING)
    }

    @Test
    fun `call controls are guarded and rapid DTMF is serialized without rewriting caller ID`() = runTest {
        val repository = start()
        repository.dial("Unknown caller")
        repository.dial("+1 (202) 555-0101")
        repository.redial()
        repository.answer()
        runCurrent()
        assertThat(sent).containsExactly(BtCommands.dial("+12025550101"), BtCommands.redial()).inOrder()
        sent.clear()
        update(BtCodes.U_PHONE_NUMBER, null, "2025550102")
        call(BtCallState.RING)
        runCurrent()
        repository.answer()
        repository.reject()
        repository.dial("2025550101")
        repository.reset()
        repository.sendDtmf('5')
        runCurrent()
        assertThat(sent).containsExactly(BtCommands.answer(), BtCommands.reject()).inOrder()
        sent.clear()
        call(BtCallState.TALK)
        update(BtCodes.U_TALK_TIME, 125_000)
        runCurrent()
        writeDelay = 10
        "1*0#+".forEach(repository::sendDtmf)
        repository.toggleMicMute()
        repository.toggleAudioRoute()
        repository.hangup()
        advanceTimeBy(71)
        assertThat(sent).containsExactly(
            BtCommands.sendDtmf('1'), BtCommands.sendDtmf('*'), BtCommands.sendDtmf('0'), BtCommands.sendDtmf('#'),
            ModuleCommand(Modules.BT, 42), BtCommands.toggleAudioRoute(), BtCommands.hangup(),
        ).inOrder()
        assertThat(repository.state.value.phoneNumber).isEqualTo("2025550102")
        assertThat(repository.state.value.talkSeconds).isEqualTo(125)
    }

    @Test
    fun `history downloads directions sequentially and deletes only from memory`() = runTest {
        val repository = start()
        repository.syncHistory()
        runCurrent()
        pbap(BtPbapState.RECORD_CONNECTED)
        runCurrent()
        assertThat(sent).containsExactly(BtCommands.syncHistory(BtCallType.OUTGOING))
        for (type in BtCallType.entries) {
            assertThat(sent.last()).isEqualTo(BtCommands.syncHistory(type))
            pbap(BtPbapState.RECORD_LOAD)
            update(BtCodes.U_RECORD, type.code, "", "2025550101", "2026/12/14 10:00:0${type.code}")
            pbap(BtPbapState.RECORD_CONNECTED)
            runCurrent()
        }
        assertThat(sent.map { it.code }).containsExactly(35, 36, 37).inOrder()
        val calls = repository.state.value.history
        assertThat(calls.map { it.type }).containsExactlyElementsIn(BtCallType.entries.reversed()).inOrder()
        sent.clear()
        repository.deleteHistory(calls[1])
        runCurrent()
        assertThat(repository.state.value.history).containsExactly(calls[0], calls[2]).inOrder()
        repository.deleteHistory()
        runCurrent()
        assertThat(repository.state.value.history).isEmpty()
        assertThat(sent).isEmpty()
    }

    @Test
    fun `changing phones cancels history continuations and clears the book`() = runTest {
        val repository = start()
        update(BtCodes.U_PHONE_MAC_ADDR, null, "020000000001")
        pbap(BtPbapState.LOAD)
        update(BtCodes.U_BOOK, null, "Alex", "2025550101")
        pbap(BtPbapState.CONNECTED)
        runCurrent()
        repository.syncHistory()
        runCurrent()
        pbap(BtPbapState.RECORD_LOAD)
        update(BtCodes.U_PHONE_MAC_ADDR, null, "020000000002")
        pbap(BtPbapState.RECORD_CONNECTED)
        runCurrent()
        assertThat(sent).containsExactly(BtCommands.syncHistory(BtCallType.OUTGOING))
        assertThat(repository.state.value.contacts).isEmpty()
    }

    @Test
    fun `refresh clears stale devices and settings use validated vendor commands`() = runTest {
        val repository = start()
        update(BtCodes.U_PAIR_LIST, 1, "020000000001", "Demo Phone")
        update(BtCodes.U_SEARCH_LIST, 2, "020000000002", "Nearby")
        runCurrent()
        assertThat(repository.state.value.pairedDevices).hasSize(1)
        assertThat(repository.state.value.discoveredDevices).hasSize(1)
        repository.queryPairList()
        repository.startDiscovery()
        repository.stopDiscovery()
        repository.disconnectDevice()
        repository.connectDevice("02:00:00:00:00:02")
        repository.setPin("0012")
        repository.setLocalName("Phoenix")
        repository.setAutoAnswer(true)
        repository.setPower(false)
        repository.reset()
        repository.connectDevice("invalid")
        repository.setPin("oops")
        repository.setLocalName("a\nb")
        runCurrent()
        assertThat(repository.state.value.pairedDevices).isEmpty()
        assertThat(repository.state.value.discoveredDevices).isEmpty()
        assertThat(sent).containsExactly(
            BtCommands.queryPairList(), BtCommands.startDiscovery(), BtCommands.stopDiscovery(),
            BtCommands.disconnectDevice(), BtCommands.connectDevice("020000000002"), BtCommands.setPin("0012"),
            BtCommands.setLocalName("Phoenix"), BtCommands.setAutoAnswer(true), BtCommands.setPower(false), BtCommands.reset(),
        ).inOrder()
    }
}
