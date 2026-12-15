package com.phoenix.mocksyums.sim

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.bt.BtCallState
import com.phoenix.fytipc.bt.BtCallType
import com.phoenix.fytipc.bt.BtCommands
import com.phoenix.fytipc.bt.BtHistorySync
import com.phoenix.fytipc.bt.BtReducer
import com.phoenix.fytipc.bt.BtState
import kotlinx.coroutines.runBlocking
import org.junit.Test

class BtSimulatorTest {
    private var state = BtState()
    private val sync = BtHistorySync()
    private val requests = ArrayDeque<ModuleCommand>()
    private lateinit var sim: BtSimulator

    // runBlocking owns the timer, so no real-time ticks interleave with the synchronous test body.
    private fun scenario(block: () -> Unit) = runBlocking {
        sim = BtSimulator(this) { update ->
            state = BtReducer.reduce(state, update)
            sync.onUpdate(update)?.let { requests.addLast(it) }
        }
        sim.coldBoot()
        try {
            block()
        } finally {
            sim.sleep()
        }
    }

    private fun send(cmd: ModuleCommand) {
        state = BtReducer.beforeCommand(state, cmd)
        sim.onCommand(cmd)
    }

    @Test fun dialTalkTransferMuteKeypadHangAndRedial() = scenario {
        assertThat(state.connected).isTrue()
        send(BtCommands.dial("2025550109"))
        assertThat(state.callState).isEqualTo(BtCallState.DIAL)
        repeat(4) { sim.tick() }
        assertThat(state.callState).isEqualTo(BtCallState.TALK)
        assertThat(state.talkSeconds).isEqualTo(2)
        send(BtCommands.toggleAudioRoute())
        send(BtCommands.toggleMicMute())
        send(BtCommands.sendDtmf('#'))
        assertThat(state.hfp).isFalse()
        assertThat(state.micMuted).isTrue()
        assertThat(state.phoneNumber).isEqualTo("2025550109")
        send(BtCommands.hangup())
        assertThat(state.talkSeconds).isEqualTo(0)
        assertThat(state.history.single().type).isEqualTo(BtCallType.OUTGOING)
        send(BtCommands.redial())
        assertThat(state.phoneNumber).isEqualTo("2025550109")
        send(BtCommands.hangup())
        repeat(3) { sim.tick() }
        assertThat(state.callState).isEqualTo(BtCallState.CONNECTED)
    }

    @Test fun incomingAnswerRejectAndAutoAnswer() = scenario {
        sim.incomingCall()
        assertThat(state.callState).isEqualTo(BtCallState.RING)
        sim.tick()
        assertThat(state.ringTimeMs).isEqualTo(1000)
        send(BtCommands.answer())
        assertThat(state.callState).isEqualTo(BtCallState.TALK)
        send(BtCommands.hangup())
        sim.incomingCall()
        send(BtCommands.reject())
        assertThat(state.history.map { it.type }).containsExactly(BtCallType.INCOMING, BtCallType.MISSED)
        send(BtCommands.setAutoAnswer(true))
        sim.incomingCall()
        repeat(5) { sim.tick() }
        assertThat(state.callState).isEqualTo(BtCallState.TALK)
        sim.sleep()
        sim.incomingCall()
        assertThat(state.connected).isFalse()
        assertThat(state.history).isEmpty()
    }

    @Test fun downloadsAreRequeryableAndPartitionedByPhone() = scenario {
        send(BtCommands.queryPairList())
        assertThat(state.pairedDevices).hasSize(2)
        repeat(2) {
            send(BtCommands.syncContacts())
            send(sync.start())
            while (requests.isNotEmpty()) send(requests.removeFirst())
        }
        assertThat(state.contacts).hasSize(3)
        assertThat(state.syncingContacts).isFalse()
        assertThat(state.history.map { it.type }).containsExactlyElementsIn(BtCallType.entries)
        send(BtCommands.startDiscovery())
        val target = state.discoveredDevices.single()
        send(BtCommands.connectDevice(target.address))
        assertThat(state.phoneName).isEqualTo(target.name)
        assertThat(state.pairedDevices).contains(target)
        assertThat(state.discoveredDevices).isEmpty()
        assertThat(state.history).isEmpty()
        assertThat(state.contacts).isEmpty()
        send(BtCommands.syncContacts())
        assertThat(state.contacts.single().name).isEqualTo("Roadside")
        send(BtCommands.disconnectDevice())
        assertThat(state.connected).isFalse()
        assertThat(state.contacts).isEmpty()
    }

    @Test fun settingsAndPowerObeyModuleBoundaries() = scenario {
        send(BtCommands.setPin("0123"))
        send(BtCommands.setLocalName("Demo"))
        send(BtCommands.setAutoAnswer(true))
        assertThat(state.pin).isEqualTo("0123")
        assertThat(state.localName).isEqualTo("Demo")
        assertThat(state.autoAnswer).isTrue()
        send(BtCommands.reset().copy(module = Modules.RADIO))
        assertThat(state.localName).isEqualTo("Demo")
        send(BtCommands.setPower(false))
        send(BtCommands.dial("101"))
        assertThat(state.callState).isEqualTo(BtCallState.DISCONNECTED)
        send(BtCommands.setPower(true))
        assertThat(state.connected).isTrue()
        send(BtCommands.reset())
        assertThat(state.autoAnswer).isFalse()
        assertThat(state.localName).isEqualTo("Phoenix")
    }
}
