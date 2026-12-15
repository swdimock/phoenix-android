package com.phoenix.launcher.radio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.phoenix.fytipc.radio.FordSyncButton
import com.phoenix.fytipc.radio.FordSyncButton.*
import com.phoenix.fytipc.radio.RadioIndicator
import com.phoenix.fytipc.radio.RadioState
import com.phoenix.launcher.ui.GraphiteButton
import com.phoenix.launcher.ui.Slash
import com.phoenix.launcher.ui.TunerScale
import com.phoenix.launcher.ui.grille
import com.phoenix.launcher.vehicle.DashboardState
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixShapes
import com.phoenix.uitheme.PhoenixTheme

private val sources = listOf(AM_FM, SIRIUS, AUX, POWER)
private val indicators = listOf(
    RadioIndicator.TEXT, RadioIndicator.RDS, RadioIndicator.STEREO,
    RadioIndicator.CATEGORY, RadioIndicator.FOLDER, RadioIndicator.BT,
)
private val tuner = listOf(SEEK_DOWN, TUNE_DOWN, SCAN, TUNE_UP, SEEK_UP)
private val presets = FordSyncButton.digits.slice(1..6).chunked(3)
private val keypad = listOf(
    listOf(DIGIT_1, DIGIT_2, DIGIT_3, DIRECT, TEXT, MENU),
    listOf(DIGIT_4, DIGIT_5, DIGIT_6, FOLDER, UP, SOUND),
    listOf(DIGIT_7, DIGIT_8, DIGIT_9, CLOCK, DOWN, PHONE),
    listOf(TUNE_DOWN, DIGIT_0, TUNE_UP, SEEK_DOWN, OK, SEEK_UP),
)

/** [onSourceChange] arms focus recovery once per source-key down, not on display replays. */
@Composable
fun RadioPane(
    repository: RadioRepository,
    modifier: Modifier = Modifier,
    onSourceChange: () -> Unit = {},
) {
    val state by repository.state.collectAsState()
    val enabled by repository.enabled.collectAsState()
    val palette = PhoenixTheme.palette
    var expanded by rememberSaveable { mutableStateOf(false) }
    BackHandler(expanded) { expanded = false }

    BoxWithConstraints(modifier.fillMaxSize().grille(palette.outline)) {
        if (!enabled) {
            Text(
                "Factory radio unavailable. Check the vehicle connection and Ford F-150 profile in Settings.",
                modifier = Modifier.align(Alignment.Center).padding(36.dp),
                color = palette.silver, fontSize = 24.sp, textAlign = TextAlign.Center,
            )
            return@BoxWithConstraints
        }
        // Keep keys in place when a source has no frequency or metadata. On short screens
        // allow scrolling instead of shrinking the keys under the HVAC overlay.
        val height = maxHeight.coerceAtLeast(640.dp)
        val scroll = if (height > maxHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            Modifier.fillMaxWidth().then(scroll).height(height).padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Readout(state, compact = height < 700.dp)
            if (expanded) {
                keypad.forEach { row -> KeyRow(repository, row, Modifier.weight(1f)) }
            } else {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    sources.forEach { key ->
                        RadioKey(
                            repository, key, Modifier.weight(1f).fillMaxHeight(),
                            active = key.matches(state.source), onSourceChange = onSourceChange,
                        )
                    }
                }
                KeyRow(repository, tuner, Modifier.weight(1.08f))
                presets.forEach { row -> KeyRow(repository, row, Modifier.weight(1.16f)) }
            }
            Row(Modifier.fillMaxWidth().weight(0.9f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RadioKey(repository, VOLUME_DOWN, Modifier.weight(1f).fillMaxHeight())
                GraphiteButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.weight(1.65f).fillMaxHeight(),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (expanded) "BACK TO PRESETS" else "KEYPAD & MORE", fontFamily = DisplayFont, fontSize = 19.sp)
                        if (!expanded) Text("Hold a preset to save", color = palette.silver, fontSize = 15.sp)
                    }
                }
                RadioKey(repository, VOLUME_UP, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun Readout(state: RadioState, compact: Boolean) {
    val palette = PhoenixTheme.palette
    val face = Brush.verticalGradient(listOf(palette.surfaceHigh, palette.surface, palette.backgroundRaised))
    val dash = DashboardState(source = state.source, display = state.display)
    val frequency = dash.frequency
    val off = state.source.equals("OFF", true)
    Column(
        Modifier.fillMaxWidth().height(if (compact) 208.dp else 232.dp)
            .background(face, PhoenixShapes.Large).border(1.dp, palette.outline, PhoenixShapes.Large)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(12.dp, 24.dp).background(palette.accent, Slash))
            Text("FORD SYNC", fontFamily = DisplayFont, letterSpacing = 2.sp, fontSize = 18.sp, color = palette.silver)
            Text(
                indicators.filter { it in state.indicators }.joinToString("  ") {
                    when (it) {
                        RadioIndicator.STEREO -> "ST"
                        RadioIndicator.CATEGORY -> "CAT"
                        RadioIndicator.FOLDER -> "FLD"
                        else -> it.name
                    }
                },
                modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontFamily = DisplayFont,
                fontSize = 14.sp, color = palette.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(
                if (state.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Volume", tint = palette.silver, modifier = Modifier.size(26.dp),
            )
            Text(if (state.muted) "Muted" else state.volume?.toString() ?: "–", fontFamily = DisplayFont, fontSize = 21.sp)
        }
        Row(
            Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        ) {
            if (state.source.isNotEmpty() && state.display.isNotEmpty() && !off) {
                Text(
                    state.source, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontFamily = DisplayFont, fontSize = 22.sp, color = palette.onAccent,
                    modifier = Modifier.background(palette.accent, PhoenixShapes.Chip).padding(12.dp, 5.dp),
                )
            }
            BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                // Station info, the scale and the header are measured first. Fit a complete
                // line in the remaining row even when Android scales the text up.
                val preferred = when {
                    frequency == null -> 38.sp
                    compact -> 48.sp
                    else -> 68.sp
                }
                val lineSpacing = 1.2f
                val limit = with(LocalDensity.current) {
                    ((maxHeight - 2.dp).coerceAtLeast(1.dp) / lineSpacing).toSp()
                }
                Text(
                    if (off) "Audio off" else state.display.ifBlank { state.source.ifBlank { "Waiting for radio" } },
                    fontFamily = DisplayFont, fontSize = if (preferred <= limit) preferred else limit,
                    lineHeight = lineSpacing.em,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (frequency != null) {
                Text(if (dash.band == "FM") "MHz" else "kHz", fontFamily = DisplayFont, fontSize = 23.sp, color = palette.silver)
            }
        }
        if (!off && state.info.isNotBlank()) {
            Text(state.info, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 21.sp, lineHeight = 25.sp, color = palette.silver)
        }
        if (frequency != null) TunerScale(frequency.toFloat(), fm = dash.band == "FM", compact = true)
    }
}

@Composable
private fun KeyRow(repository: RadioRepository, buttons: List<FordSyncButton>, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        buttons.forEach { RadioKey(repository, it, Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable
private fun RadioKey(
    repository: RadioRepository,
    key: FordSyncButton,
    modifier: Modifier,
    active: Boolean? = null,
    onSourceChange: () -> Unit = {},
) {
    // Observe the same gesture as GraphiteButton. Initial precedes its clickable, Final
    // follows its onClick, so a pointer never triggers a second (accessibility) tap.
    var touching by remember { mutableStateOf(false) }
    val notify by rememberUpdatedState(onSourceChange)
    GraphiteButton(
        onClick = {
            if (!touching) {
                repository.tap(key)
                if (key.changesSource) notify()
            }
        },
        active = active,
        modifier = modifier.pointerInput(repository, key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touching = true
                val release = repository.press(key)
                try {
                    if (key.changesSource) notify()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if ((change.isConsumed && change.position != change.previousPosition) ||
                            change.position.x !in 0f..size.width.toFloat() ||
                            change.position.y !in 0f..size.height.toFloat()
                        ) {
                            // Release on a drag/scroll but suppress click until this pointer lifts.
                            release()
                        }
                    }
                } finally {
                    release()
                    touching = false
                }
            }
        },
    ) {
        Text(
            key.label(), fontFamily = DisplayFont, maxLines = 1,
            fontSize = if (key.digit != null) 36.sp else 18.sp,
        )
    }
}

private fun FordSyncButton.label() = when (this) {
    AM_FM -> "AM/FM"
    SEEK_DOWN -> "SEEK −"
    SEEK_UP -> "SEEK +"
    TUNE_DOWN -> "TUNE −"
    TUNE_UP -> "TUNE +"
    VOLUME_DOWN -> "VOL −"
    VOLUME_UP -> "VOL +"
    else -> digit?.toString() ?: name
}

private fun FordSyncButton.matches(source: String) = when (this) {
    AM_FM -> source.startsWith("FM", true) || source.startsWith("AM", true)
    AUX -> source.equals("SYNC", true) || source.equals("AUX", true)
    POWER -> source.isNotBlank() && !source.equals("OFF", true)
    else -> source.startsWith(name, true)
}
