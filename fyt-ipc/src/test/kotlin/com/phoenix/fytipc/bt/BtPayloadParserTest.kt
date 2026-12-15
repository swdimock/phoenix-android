package com.phoenix.fytipc.bt

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import org.junit.Test
import java.time.LocalDateTime

class BtPayloadParserTest {
    @Test fun bookIsOneNameNumberPairWithAnOptionalVendorSuffix() {
        fun row(vararg strings: String) =
            BtPayloadParser.contact(ModuleUpdate(Modules.BT, 22, strings = arrayOf(*strings)))

        assertThat(row("Alex/M", "+1 (202) 555-0100")).isEqualTo(BtContact("Alex", "+12025550100"))
        assertThat(row("Casey/H", "101")).isEqualTo(BtContact("Casey", "101"))
        assertThat(row("", "102")).isEqualTo(BtContact("102", "102"))
        assertThat(row("Alex")).isNull()
        assertThat(row("Alex", "+")).isNull()
    }

    @Test fun recordsUseVendorTypesNotAndroidCallLogValues() {
        fun row(type: Int, time: String = "2026/12/14 16:25:58") = BtPayloadParser.record(
            ModuleUpdate(Modules.BT, 35, intArrayOf(type), strings = arrayOf("unused", "101", time)),
        )
        val date = LocalDateTime.of(2026, 12, 14, 16, 25, 58)
        assertThat(row(4)).isEqualTo(BtCallRecord(BtCallType.OUTGOING, "101", date))
        assertThat(row(5)).isEqualTo(BtCallRecord(BtCallType.INCOMING, "101", date))
        assertThat(row(6, "20261214162558")).isEqualTo(BtCallRecord(BtCallType.MISSED, "101", date))
        assertThat(row(1)).isNull()
        assertThat(row(4, "2026/02/31 09:30:00")).isNull()
        assertThat(row(5, "bad")).isNull()
        assertThat(BtPayloadParser.record(ModuleUpdate(Modules.BT, 35, intArrayOf(4), strings = arrayOf("101")))).isNull()
    }

    @Test fun devicesCarryIndexAddressAndName() {
        val row = ModuleUpdate(Modules.BT, 5, intArrayOf(2), strings = arrayOf("02:00:00:00:00:ab", "Demo"))
        val target = BtDevice("0200000000AB", "Demo", 2)
        assertThat(BtPayloadParser.device(row)).isEqualTo(target)
        assertThat(BtPayloadParser.device(row.copy(code = 24))).isEqualTo(target)
        assertThat(BtPayloadParser.device(row.copy(ints = null))).isNull()
        assertThat(BtPayloadParser.device(row.copy(module = Modules.MAIN))).isNull()
        assertThat(BtPayloadParser.device(row.copy(strings = arrayOf("Demo", "0200000000AB")))).isNull()
        assertThat(BtPayloadParser.device(row.copy(strings = arrayOf("0200000000AB")))).isNull()
    }

    @Test fun stringRepresentationsDoNotExposePrivateFields() {
        val privateValue = "2025550101"
        val state = BtState(
            phoneName = privateValue, phoneNumber = privateValue, pin = privateValue,
            contacts = listOf(BtContact(privateValue, privateValue)),
            history = listOf(BtCallRecord(BtCallType.INCOMING, privateValue, LocalDateTime.MIN)),
            pairedDevices = listOf(BtDevice(privateValue, privateValue, 1)),
        )
        assertThat("$state ${state.contacts} ${state.history} ${state.pairedDevices}").doesNotContain(privateValue)
    }
}
