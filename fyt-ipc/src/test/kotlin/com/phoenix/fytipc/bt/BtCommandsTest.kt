package com.phoenix.fytipc.bt

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ModuleCommand
import org.junit.Assert.assertThrows
import org.junit.Test

class BtCommandsTest {
    private fun scalar(code: Int, value: Int) = ModuleCommand(2, code, intArrayOf(value))
    private fun text(code: Int, value: String) = ModuleCommand(2, code, strings = arrayOf(value))

    @Test fun callControlsUseTheServiceDispatchShapes() {
        assertThat(BtCommands.dial("+1 (202) 555-0101")).isEqualTo(text(7, "+12025550101"))
        assertThat(BtCommands.setNumber("*123#")).isEqualTo(text(12, "*123#"))
        assertThat(BtCommands.clearNumber(false)).isEqualTo(scalar(15, 0))
        assertThat(BtCommands.clearNumber(true)).isEqualTo(scalar(15, 1))
        assertThat(BtCommands.redial()).isEqualTo(ModuleCommand(2, 8))
        assertThat(BtCommands.answer()).isEqualTo(ModuleCommand(2, 9))
        assertThat(BtCommands.hangup()).isEqualTo(ModuleCommand(2, 10))
        assertThat(BtCommands.reject()).isEqualTo(ModuleCommand(2, 11))
        assertThat(BtCommands.toggleAudioRoute()).isEqualTo(scalar(14, 2))
        assertThat(BtCommands.toggleMicMute()).isEqualTo(ModuleCommand(2, 42))
        assertThat(BtCodes.subscriptions.toList()).contains(42)
        assertThat(BtCodes.subscriptions.toList()).doesNotContain(49)
    }

    @Test fun keypadIsNotAsciiAndCannotTriggerDialOrHang() {
        "0123456789*#".toList().zip((2..11).toList() + listOf(13, 14)).forEach { (key, value) ->
            assertThat(BtCommands.sendDtmf(key)).isEqualTo(scalar(6, value))
        }
        assertThrows(IllegalArgumentException::class.java) { BtCommands.sendDtmf('+') }
        assertThrows(IllegalArgumentException::class.java) { BtCommands.dial("+") }
        assertThrows(IllegalArgumentException::class.java) { BtCommands.dial("12\n34") }
    }

    @Test fun profileAndDeviceCommandsUseTheNewServiceProtocol() {
        assertThat(BtCommands.queryPairList()).isEqualTo(scalar(5, 0))
        assertThat(BtCommands.startDiscovery()).isEqualTo(scalar(20, 1))
        assertThat(BtCommands.stopDiscovery()).isEqualTo(scalar(20, 0))
        assertThat(BtCommands.connectDevice("02:00:00:00:01:ab")).isEqualTo(text(24, "0200000001AB"))
        assertThat(BtCommands.disconnectDevice()).isEqualTo(scalar(13, 1))
        assertThat(BtCommands.setPin("0012")).isEqualTo(text(18, "0012"))
        assertThat(BtCommands.setLocalName("Demo")).isEqualTo(text(19, "Demo"))
        assertThat(BtCommands.setAutoAnswer(true)).isEqualTo(scalar(28, 5))
        assertThat(BtCommands.setAutoAnswer(false)).isEqualTo(scalar(28, -1))
        assertThat(BtCommands.setPower(false)).isEqualTo(scalar(29, 0))
        assertThat(BtCommands.setPower(true)).isEqualTo(scalar(29, 1))
        assertThat(BtCommands.reset()).isEqualTo(ModuleCommand(2, 17))
        assertThat(BtCommands.syncContacts()).isEqualTo(ModuleCommand(2, 26))
        assertThat(BtCommands.syncHistory(BtCallType.INCOMING)).isEqualTo(ModuleCommand(2, 36))
        assertThrows(IllegalArgumentException::class.java) { BtCommands.connectDevice("bad") }
        assertThrows(IllegalArgumentException::class.java) { BtCommands.setLocalName("Demo\r\n") }
        assertThrows(IllegalArgumentException::class.java) { BtCommands.setPin("p1n") }
    }
}
