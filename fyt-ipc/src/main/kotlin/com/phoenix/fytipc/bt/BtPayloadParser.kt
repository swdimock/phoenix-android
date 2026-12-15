package com.phoenix.fytipc.bt

import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

/** Each callback is ONE row, as consumed by Ipc_NewNotifyPage.onNotify(Page_Contact/History/Pair). */
object BtPayloadParser {
    private val timestamp = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val mac = Regex("[0-9a-fA-F]{12}|(?:[0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}")

    fun contact(update: ModuleUpdate): BtContact? {
        if (update.module != Modules.BT || update.code != BtCodes.U_BOOK) return null
        val row = update.strings ?: return null
        val raw = row.getOrNull(1)?.trim() ?: return null
        val digits = raw.filter { it in '0'..'9' }.ifEmpty { return null }
        val number = if (raw.startsWith('+')) "+$digits" else digits
        val name = row.firstOrNull().orEmpty().trim().removeSuffix("/H").removeSuffix("/M").trim()
        return BtContact(name.ifEmpty { number }, number)
    }

    fun record(update: ModuleUpdate): BtCallRecord? {
        if (update.module != Modules.BT || update.code != BtCodes.U_RECORD) return null
        val type = BtCallType.entries.firstOrNull { it.code == update.int0 } ?: return null
        val row = update.strings ?: return null
        // The vendor ignores slot 0; it is not a verified contact name or deletion key.
        val number = row.getOrNull(1)?.trim()?.ifEmpty { return null } ?: return null
        val raw = row.getOrNull(2) ?: return null
        // BTUtil.replaceFormatTime strips these three separators and parses local wall time.
        val compact = raw.filterNot { it == '/' || it == ':' || it == ' ' }
        val date = try {
            LocalDateTime.parse(compact, timestamp)
        } catch (_: DateTimeParseException) {
            return null
        }
        return BtCallRecord(type, number, date)
    }

    fun device(update: ModuleUpdate): BtDevice? {
        if (update.module != Modules.BT ||
            (update.code != BtCodes.U_PAIR_LIST && update.code != BtCodes.U_SEARCH_LIST)
        ) return null
        val index = update.int0 ?: return null
        val row = update.strings ?: return null
        val address = row.firstOrNull()?.let(::compactAddress) ?: return null
        val name = row.getOrNull(1)?.trim()?.ifEmpty { return null } ?: return null
        return BtDevice(address, name, index)
    }

    internal fun compactAddress(value: String): String? =
        value.takeIf(mac::matches)?.replace(":", "")?.uppercase(Locale.ROOT)
}
