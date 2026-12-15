package com.phoenix.launcher.phone

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.phoenix.fytipc.bt.BtDevice
import com.phoenix.fytipc.bt.BtState
import com.phoenix.launcher.ui.GraphiteButton
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixTheme
import kotlinx.coroutines.delay

private enum class Prompt { NAME, PIN, RESET, POWER_OFF }

@Composable
internal fun Devices(state: BtState, repository: PhoneRepository, online: Boolean) {
    val palette = PhoenixTheme.palette
    val enabled = online && state.powered != false
    var prompt by remember(enabled) { mutableStateOf<Prompt?>(null) }
    var scanning by remember(enabled) { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (enabled) repository.queryPairList() }
    // The service has no verified discovery-complete signal. Limit the scan and stop on exit.
    if (scanning) {
        DisposableEffect(repository) {
            repository.startDiscovery()
            onDispose { repository.stopDiscovery() }
        }
        LaunchedEffect(Unit) {
            delay(20_000)
            scanning = false
        }
    }

    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = spacing) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
                PhoneButton(
                    if (enabled) "BLUETOOTH ON" else "TURN ON BLUETOOTH",
                    { if (enabled) prompt = Prompt.POWER_OFF else repository.setPower(true) },
                    Modifier.weight(1f).height(76.dp), enabled = online, active = enabled,
                )
                if (state.connected) {
                    PhoneButton("DISCONNECT", repository::disconnectDevice, Modifier.weight(1f).height(76.dp))
                }
            }
        }
        if (!enabled) return@LazyColumn
        item { PhoneHeading("PAIRED DEVICES", "${state.pairedDevices.size} saved") }
        if (state.pairedDevices.isEmpty()) item { Text("No paired devices reported.") }
        items(state.pairedDevices) { device ->
            val current = state.connected && device.address == state.phoneMac
            DeviceRow(device, if (current) "CONNECTED" else "CONNECT", !current) {
                scanning = false
                repository.connectDevice(device.address)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    PhoneHeading("NEARBY DEVICES")
                    if (state.pairResult == 0) Text("Pairing failed. Try again.", color = palette.warning, fontSize = 18.sp)
                }
                PhoneButton(
                    if (scanning) "STOP SCAN" else "SCAN", { scanning = !scanning },
                    Modifier.width(184.dp).height(68.dp), active = scanning,
                )
            }
        }
        items(state.discoveredDevices) { device ->
            DeviceRow(device, "PAIR", true) {
                scanning = false
                repository.connectDevice(device.address)
            }
        }
        item { PhoneHeading("HEAD UNIT") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
                PhoneButton(
                    "NAME: ${state.localName.ifBlank { "Edit" }}", { prompt = Prompt.NAME },
                    Modifier.weight(1f).height(76.dp),
                )
                PhoneButton(
                    if (state.pin.isEmpty()) "SET PIN" else "PIN: ••••", { prompt = Prompt.PIN },
                    Modifier.weight(1f).height(76.dp),
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
                PhoneButton(
                    if (state.autoAnswer) "AUTO-ANSWER: ON" else "AUTO-ANSWER: OFF",
                    { repository.setAutoAnswer(!state.autoAnswer) },
                    Modifier.weight(1f).height(76.dp), active = state.autoAnswer,
                )
                PhoneButton(
                    "RESET BLUETOOTH", { prompt = Prompt.RESET },
                    Modifier.weight(1f).height(76.dp), tint = palette.error,
                )
            }
        }
    }
    val dismiss = { prompt = null }
    when (prompt) {
        Prompt.RESET -> ConfirmPhoneAction(
            "Reset Bluetooth?", "This can disconnect your phone and erase pairings, the unit name and PIN.",
            "RESET", dismiss,
        ) {
            scanning = false
            repository.reset()
            dismiss()
        }
        Prompt.POWER_OFF -> ConfirmPhoneAction(
            "Turn Bluetooth off?", "This will disconnect Bluetooth devices and stop hands-free calls.",
            "TURN OFF", dismiss,
        ) {
            scanning = false
            repository.setPower(false)
            dismiss()
        }
        Prompt.NAME -> EditSetting(state.localName, false, dismiss, repository::setLocalName)
        Prompt.PIN -> EditSetting(state.pin, true, dismiss, repository::setPin)
        null -> Unit
    }
}

@Composable
private fun DeviceRow(device: BtDevice, action: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = PhoenixTheme.palette
    GraphiteButton(onClick, Modifier.fillMaxWidth().height(82.dp), enabled = enabled) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = spacing,
        ) {
            Text(device.name, Modifier.weight(1f), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(action, color = if (enabled) palette.silver else palette.success, fontFamily = DisplayFont, fontSize = 18.sp)
        }
    }
}

private val dialogButton = Modifier.width(142.dp).height(60.dp)

@Composable
internal fun ConfirmPhoneAction(title: String, message: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(message) },
        dismissButton = { PhoneButton("CANCEL", dismiss, dialogButton) },
        confirmButton = { PhoneButton(action, confirm, dialogButton, tint = PhoenixTheme.palette.error) },
    )
}

@Composable
private fun EditSetting(current: String, pin: Boolean, dismiss: () -> Unit, save: (String) -> Unit) {
    // Don't copy an existing pairing secret into a text editor or save it in an activity bundle.
    var value by remember { mutableStateOf(if (pin) "" else current) }
    var reveal by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (pin) "Pairing PIN" else "Bluetooth name") },
        text = {
            Column(verticalArrangement = spacing) {
                if (pin && current.isNotEmpty()) {
                    PhoneButton(
                        if (reveal) "CURRENT PIN: $current" else "SHOW CURRENT PIN",
                        { reveal = !reveal }, Modifier.fillMaxWidth().height(60.dp),
                    )
                }
                OutlinedTextField(
                    value,
                    onValueChange = { input ->
                        if (pin) {
                            if (input.length <= 16 && input.all { it in '0'..'9' }) value = input
                        } else if (input.length <= 32 && input.none(Char::isISOControl)) value = input
                    },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (pin) "New PIN" else "Name") },
                    visualTransformation = if (pin) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = if (pin) KeyboardType.NumberPassword else KeyboardType.Text),
                )
            }
        },
        dismissButton = { PhoneButton("CANCEL", dismiss, dialogButton) },
        confirmButton = {
            PhoneButton(
                "SAVE", { save(value.trim()); dismiss() }, dialogButton,
                enabled = value.isNotBlank() && value.none(Char::isISOControl) && value.trim() != current,
            )
        },
    )
}
