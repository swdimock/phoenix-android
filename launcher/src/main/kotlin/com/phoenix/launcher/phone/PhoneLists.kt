package com.phoenix.launcher.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoenix.fytipc.bt.BtCallRecord
import com.phoenix.fytipc.bt.BtCallType
import com.phoenix.fytipc.bt.BtPbapState
import com.phoenix.fytipc.bt.BtState
import com.phoenix.launcher.ui.GraphiteButton
import com.phoenix.launcher.ui.LauncherLayout
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixTheme
import java.time.format.DateTimeFormatter

@Composable
internal fun Contacts(state: BtState, repository: PhoneRepository) {
    val focus = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    val matches = remember(state.contacts, query) {
        val term = query.trim()
        val number = term.filterNot { it in " ()-." }
        if (term.isEmpty()) state.contacts else state.contacts.filter {
            it.name.contains(term, ignoreCase = true) || (number.isNotEmpty() && it.number.contains(number))
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing) {
        OutlinedTextField(
            query, { query = it }, Modifier.weight(1f), singleLine = true,
            label = { Text("Search name or number") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        PhoneButton("SYNC", { focus.clearFocus(); repository.syncContacts() }, Modifier.width(154.dp).height(72.dp), state.canSync)
    }
    PhoneHeading("${matches.size} CONTACTS", state.syncStatus())
    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = spacing) {
        if (matches.isEmpty()) {
            item {
                Text(
                    when {
                        !state.connected -> "Connect a phone in Devices."
                        state.syncingContacts -> "Downloading contacts…"
                        state.contacts.isEmpty() -> "Tap Sync and allow contact sharing on your phone."
                        else -> "No matches."
                    },
                )
            }
        }
        items(matches) { contact ->
            CallRow(
                contact.name.takeUnless { it == contact.number }, contact.number, Modifier.fillMaxWidth(),
                onClick = { focus.clearFocus(); repository.dial(contact.number) },
            )
        }
    }
}

private val timestamp = DateTimeFormatter.ofPattern("MMM d, yyyy  HH:mm")

@Composable
internal fun Recents(state: BtState, repository: PhoneRepository) {
    var filter by remember { mutableStateOf<BtCallType?>(null) }
    var clearAll by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<BtCallRecord?>(null) }
    val book = remember(state.contacts) { PhoneBook(state.contacts) }
    val rows = remember(state.history, filter) {
        if (filter == null) state.history else state.history.filter { it.type == filter }
    }
    val palette = PhoenixTheme.palette
    Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
        for (type in listOf(null, BtCallType.INCOMING, BtCallType.OUTGOING, BtCallType.MISSED)) {
            PhoneButton(type?.name ?: "ALL", { filter = type }, Modifier.weight(1f).height(62.dp), active = type == filter)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing) {
        Text(state.syncStatus(), Modifier.weight(1f), fontSize = 19.sp, color = palette.silver)
        PhoneButton("SYNC", repository::syncHistory, Modifier.width(128.dp).height(64.dp), state.canSync)
        PhoneButton(
            "CLEAR ALL", { clearAll = true }, Modifier.width(152.dp).height(64.dp),
            enabled = state.history.isNotEmpty() && !state.syncingHistory, tint = palette.error,
        )
    }
    Text("Deletes are local to Phoenix. Sync can restore calls from your phone.", color = palette.silver, fontSize = 18.sp)
    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = spacing) {
        if (rows.isEmpty()) {
            item {
                Text(
                    when {
                        !state.connected -> "Connect a phone in Devices."
                        state.syncingHistory -> "Downloading calls…"
                        state.history.isEmpty() -> "Tap Sync to get call history from your phone."
                        else -> "No calls match this filter."
                    },
                )
            }
        }
        items(rows) { record ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
                CallRow(
                    book.name(record.number), record.number, Modifier.weight(1f), record,
                    onClick = { repository.dial(record.number) },
                )
                PhoneButton(
                    "DELETE", { remove = record }, Modifier.width(120.dp).height(LauncherLayout.TouchTarget),
                    enabled = !state.syncingHistory, tint = palette.error,
                )
            }
        }
    }
    if (clearAll || remove != null) {
        val close = { clearAll = false; remove = null }
        ConfirmPhoneAction(
            if (clearAll) "Clear all recent calls?" else "Delete this recent call?",
            "This removes ${if (clearAll) "all calls across all filters" else "one call"} from Phoenix only. " +
                "Your phone is unchanged. Syncing can restore deleted calls.",
            if (clearAll) "CLEAR ALL" else "DELETE", close,
        ) {
            repository.deleteHistory(remove)
            close()
        }
    }
}

private fun BtState.syncStatus(): String = when {
    !connected -> "Offline"
    syncingContacts -> "Syncing contacts…"
    syncingHistory -> "Syncing calls…"
    pbapState == BtPbapState.DISCONNECTED -> "PBAP disconnected"
    else -> "PBAP connected"
}

@Composable
private fun CallRow(name: String?, number: String, modifier: Modifier, record: BtCallRecord? = null, onClick: () -> Unit) {
    val palette = PhoenixTheme.palette
    val callable = remember(number) { dialCommand(number) != null }
    GraphiteButton(onClick, modifier.height(LauncherLayout.TouchTarget), enabled = callable) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = spacing,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text(
                    name ?: formatNumber(number), fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val detail = listOfNotNull(
                    if (name != null) formatNumber(number) else null,
                    record?.let { "${it.type.name}   ${timestamp.format(it.date)}" },
                ).joinToString("   •   ")
                if (detail.isNotEmpty()) {
                    Text(
                        detail, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (record?.type == BtCallType.MISSED) palette.error else palette.silver,
                    )
                }
            }
            if (callable) Text("CALL", fontFamily = DisplayFont, fontSize = 18.sp, color = palette.success)
        }
    }
}
