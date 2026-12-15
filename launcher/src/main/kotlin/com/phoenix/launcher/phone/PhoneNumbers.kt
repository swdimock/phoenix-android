package com.phoenix.launcher.phone

import com.phoenix.fytipc.bt.BtContact

/** Only fold the North American country code. Suffix matches can misidentify callers. */
private fun String.lookupKey(): String? {
    val compact = filterNot { it in " ()-." }
    val digits = compact.removePrefix("+")
    if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return null
    return if (digits.length == 11 && digits.startsWith('1')) digits.drop(1) else compact
}

/** Build once per downloaded book, not once per recent call or timer tick. */
internal class PhoneBook(contacts: List<BtContact>) {
    private val names = mutableMapOf<String, String?>()

    init {
        for (contact in contacts) {
            val number = contact.number.lookupKey() ?: continue
            if (contact.name.isBlank() || contact.name == contact.number) continue
            // A shared line with conflicting names should show only the number.
            names[number] = if (number in names && names[number] != contact.name) null else contact.name
        }
    }

    fun name(number: String): String? = names[number.lookupKey()]
}

internal fun formatNumber(number: String): String {
    val compact = number.filterNot { it in " ()-." }
    val local = when {
        compact.startsWith("+1") && compact.length == 12 -> compact.drop(2)
        compact.startsWith('1') && compact.length == 11 -> compact.drop(1)
        compact.length == 10 -> compact
        else -> return number
    }
    if (local.any { it !in '0'..'9' }) return number
    val prefix = compact.dropLast(10).let { if (it.isEmpty()) "" else "$it " }
    return "$prefix(${local.take(3)}) ${local.substring(3, 6)}-${local.takeLast(4)}"
}

internal fun formatDuration(seconds: Int): String =
    "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
