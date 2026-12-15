package com.phoenix.launcher.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phoenix.fytipc.ConnectionState
import com.phoenix.fytipc.bt.BtCallState
import com.phoenix.fytipc.bt.BtState
import com.phoenix.launcher.ui.GraphiteButton
import com.phoenix.launcher.ui.LauncherLayout
import com.phoenix.launcher.ui.Slash
import com.phoenix.launcher.ui.grille
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixShapes
import com.phoenix.uitheme.PhoenixTheme

private enum class Tab { DIALER, CONTACTS, RECENTS, DEVICES }
internal val spacing = Arrangement.spacedBy(10.dp)

@Composable
fun PhonePane(repository: PhoneRepository, modifier: Modifier = Modifier) {
    val state by repository.state.collectAsStateWithLifecycle()
    val connection by repository.connection.collectAsStateWithLifecycle()
    val palette = PhoenixTheme.palette
    var tab by remember { mutableStateOf(Tab.DIALER) }
    Column(
        modifier.fillMaxSize().grille(palette.outline).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = spacing,
    ) {
        if (state.inCall) {
            ActiveCall(state, repository)
        } else {
            val status = when {
                connection != ConnectionState.CONNECTED -> "Vehicle service offline"
                state.powered == false -> "Bluetooth off"
                state.connected -> state.phoneName.ifBlank { "Connected" }
                state.callState == BtCallState.LINK -> "Connecting…"
                state.callState == BtCallState.PAIR -> "Pairing…"
                else -> "No phone connected"
            }
            PhoneHeading("BLUETOOTH HFP", status, if (state.connected) palette.success else palette.warning)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
                Tab.entries.forEach {
                    PhoneButton(it.name, { tab = it }, Modifier.weight(1f).height(72.dp), active = tab == it)
                }
            }
            // Don't restore numbers, searches or dialogs when switching phones or leaving this pane.
            key(state.phoneMac, state.connected) {
                when (tab) {
                    Tab.DIALER -> Dialer(state, repository)
                    Tab.CONTACTS -> Contacts(state, repository)
                    Tab.RECENTS -> Recents(state, repository)
                    Tab.DEVICES -> Devices(state, repository, connection == ConnectionState.CONNECTED)
                }
            }
        }
    }
}

@Composable
internal fun PhoneHeading(title: String, detail: String = "", tint: Color = PhoenixTheme.palette.silver) {
    val palette = PhoenixTheme.palette
    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing) {
        Box(Modifier.size(12.dp, 24.dp).background(palette.accent, Slash))
        Text(title, fontSize = 19.sp, letterSpacing = 1.sp, fontFamily = DisplayFont, color = palette.silver)
        Text(
            detail, modifier = Modifier.weight(1f), color = tint, fontSize = 21.sp,
            textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun PhoneButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean = true,
    active: Boolean? = null,
    tint: Color = Color.Unspecified,
    size: Int = 18,
) {
    GraphiteButton(onClick, modifier, active = active, enabled = enabled) {
        Text(
            label, fontFamily = DisplayFont, fontSize = size.sp, lineHeight = (size + 6).sp,
            textAlign = TextAlign.Center, maxLines = 2,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).padding(bottom = if (active != null) 6.dp else 0.dp),
            color = if (enabled) tint else PhoenixTheme.palette.textUnknown,
        )
    }
}

/** Keep all keys reachable on shorter panels and when a system warning consumes some height. */
@Composable
private fun KeyLayout(minHeight: Dp, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scroll = if (maxHeight < minHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            Modifier.fillMaxWidth().then(scroll).height(maxHeight.coerceAtLeast(minHeight)),
            verticalArrangement = spacing, content = content,
        )
    }
}

@Composable
private fun Dialer(state: BtState, repository: PhoneRepository) {
    var number by remember { mutableStateOf("") }
    val palette = PhoenixTheme.palette
    KeyLayout(546.dp) {
        Row(Modifier.fillMaxWidth().height(86.dp), horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) {
            PhoneButton("CLEAR", { number = "" }, Modifier.width(106.dp).fillMaxHeight(), enabled = number.isNotEmpty())
            Text(
                formatNumber(number).ifEmpty { "Enter number" }, modifier = Modifier.weight(1f),
                fontFamily = DisplayFont, fontSize = if (number.length in 1..12) 34.sp else 24.sp,
                color = if (number.isEmpty()) palette.textMuted else palette.text, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            GraphiteButton(
                { number = number.dropLast(1) }, Modifier.width(106.dp).fillMaxHeight(), enabled = number.isNotEmpty(),
            ) {
                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", modifier = Modifier.size(32.dp))
            }
        }
        Keypad(
            Modifier.weight(1f),
            onKey = { if (number.length < 32) number += it },
            onPlus = { if (number.isEmpty()) number = "+" },
        )
        Row(Modifier.fillMaxWidth().height(LauncherLayout.TouchTarget), horizontalArrangement = spacing) {
            PhoneButton(
                "CALL", { repository.dial(number) }, Modifier.weight(2f).fillMaxHeight(),
                enabled = state.connected && dialCommand(number) != null, tint = palette.success, size = 28,
            )
            PhoneButton("REDIAL", repository::redial, Modifier.weight(1f).fillMaxHeight(), enabled = state.connected, size = 22)
        }
    }
}

@Composable
private fun ActiveCall(state: BtState, repository: PhoneRepository) {
    val palette = PhoenixTheme.palette
    val ringing = state.callState == BtCallState.RING
    var keypad by remember(ringing) { mutableStateOf(false) }
    BackHandler(keypad) { keypad = false }
    val book = remember(state.contacts) { PhoneBook(state.contacts) }
    val status = when (state.callState) {
        BtCallState.RING -> "INCOMING CALL"
        BtCallState.DIAL -> "DIALING"
        BtCallState.CONSOLIDATED -> "CONFERENCE CALL"
        else -> "IN CALL"
    }
    KeyLayout(if (keypad) 640.dp else 420.dp) {
        PhoneHeading(status, formatDuration(if (ringing) state.ringTimeMs / 1_000 else state.talkSeconds), palette.success)
        Column(
            Modifier.weight(if (keypad) 1f else 2f).fillMaxWidth().background(palette.headerBand, PhoenixShapes.Large)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            book.name(state.phoneNumber)?.let {
                Text(
                    it, fontSize = if (keypad) 28.sp else 46.sp, lineHeight = if (keypad) 34.sp else 50.sp, fontFamily = DisplayFont,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                formatNumber(state.phoneNumber).ifBlank { "Unknown caller" }, fontFamily = DisplayFont,
                fontSize = if (keypad) 24.sp else 36.sp, lineHeight = if (keypad) 30.sp else 42.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (state.heldNumber.isNotBlank()) {
                Text(
                    "On hold: ${book.name(state.heldNumber) ?: formatNumber(state.heldNumber)}",
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = palette.silver,
                )
            }
        }
        if (ringing) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = spacing) {
                PhoneButton("ANSWER", repository::answer, Modifier.weight(1f).fillMaxHeight(), tint = palette.success, size = 31)
                PhoneButton("DECLINE", repository::reject, Modifier.weight(1f).fillMaxHeight(), tint = palette.error, size = 31)
            }
        } else {
            Row(Modifier.height(LauncherLayout.TouchTarget).fillMaxWidth(), horizontalArrangement = spacing) {
                PhoneButton(
                    if (state.micMuted) "UNMUTE" else "MUTE", repository::toggleMicMute,
                    Modifier.weight(1f).fillMaxHeight(), active = state.micMuted,
                )
                PhoneButton(
                    if (state.hfp) "TRUCK AUDIO" else "PHONE AUDIO", repository::toggleAudioRoute,
                    Modifier.weight(1.2f).fillMaxHeight(), active = state.hfp,
                )
                PhoneButton("KEYPAD", { keypad = !keypad }, Modifier.weight(1f).fillMaxHeight(), active = keypad)
            }
            if (keypad) Keypad(Modifier.weight(2.4f), repository::sendDtmf)
            PhoneButton(
                "END CALL", repository::hangup,
                Modifier.fillMaxWidth().height(if (keypad) LauncherLayout.TouchTarget else 120.dp),
                tint = palette.error, size = 32,
            )
        }
    }
}

@Composable
private fun Keypad(modifier: Modifier, onKey: (Char) -> Unit, onPlus: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth(), verticalArrangement = spacing) {
        for (digits in listOf("123", "456", "789", "*0#")) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = spacing) {
                for (digit in digits) {
                    val button = Modifier.weight(1f).fillMaxHeight()
                    if (digit == '0' && onPlus != null) {
                        ZeroKey(button, { onKey('0') }, onPlus)
                    } else {
                        PhoneButton(digit.toString(), { onKey(digit) }, button, size = 34)
                    }
                }
            }
        }
    }
}

@Composable
private fun ZeroKey(modifier: Modifier, onClick: () -> Unit, onPlus: () -> Unit) {
    val plus by rememberUpdatedState(onPlus)
    // Let GraphiteButton handle normal taps and feedback. Consume the release only after a hold.
    GraphiteButton(
        onClick,
        modifier.semantics { onLongClick("Insert plus") { plus(); true } }.pointerInput(Unit) {
            awaitEachGesture {
                // Wait on Main, after the button has consumed the down. The long-press
                // detector must start with the next event, not see that down as cancellation.
                val down = awaitFirstDown(requireUnconsumed = false)
                if (awaitLongPressOrCancellation(down.id) != null) {
                    plus()
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing) {
            Text("0", fontFamily = DisplayFont, fontSize = 34.sp)
            Text("+", fontFamily = DisplayFont, fontSize = 21.sp, color = PhoenixTheme.palette.silver)
        }
    }
}
