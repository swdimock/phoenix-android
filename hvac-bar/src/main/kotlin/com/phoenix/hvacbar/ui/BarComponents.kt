package com.phoenix.hvacbar.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoenix.fytipc.climate.AirMode
import com.phoenix.hvacbar.R
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixShapes
import com.phoenix.uitheme.PhoenixTheme

private val KeyShape = PhoenixShapes.chamfer(8.dp, 2.dp)
private val HomeShape = CutCornerShape(9.dp)
private val LampShape = CutCornerShape(1.dp)
private val SegmentShape = CutCornerShape(topEnd = 3.dp)

/** Keep the key face graphite. A small illuminated strip indicates a latched switch. */
@Composable
private fun BarButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    lamp: Lamp? = null,
    home: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = PhoenixTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = if (home) HomeShape else KeyShape
    val outline = when {
        pressed -> palette.accentPressed
        lamp == Lamp.ON -> palette.accentDim
        else -> palette.outline
    }
    Box(
        modifier.fillMaxHeight()
            .clip(shape)
            .background(if (pressed) SolidColor(palette.outline) else palette.inactiveFillBrush)
            .border(1.dp, outline, shape)
            .semantics {
                if (lamp == Lamp.ON || lamp == Lamp.OFF) selected = lamp == Lamp.ON
            }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (lamp == Lamp.ON) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                    .size(34.dp, 4.dp).background(palette.accent, LampShape),
            )
        }
    }
}

@Composable
private fun keyColor(lamp: Lamp) = with(PhoenixTheme.palette) {
    when (lamp) {
        Lamp.ON -> text
        Lamp.OFF -> inactiveText
        Lamp.UNKNOWN -> textUnknown
    }
}

@Composable
internal fun LabelButton(label: String, lamp: Lamp, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    BarButton(enabled, onClick, modifier, lamp) {
        Text(label, color = keyColor(lamp), fontFamily = DisplayFont, fontSize = 19.sp, maxLines = 1)
    }
}

@Composable
internal fun IconToggle(
    icon: ImageVector,
    description: String,
    lamp: Lamp,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    size: Dp = 44.dp,
) {
    BarButton(enabled, onClick, modifier, lamp) {
        Icon(icon, contentDescription = description, tint = keyColor(lamp), modifier = Modifier.size(size))
    }
}

@Composable
internal fun ModeButton(mode: AirMode, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val palette = PhoenixTheme.palette
    BarButton(enabled, onClick, modifier) {
        val glyph = HvacGlyphs.airflow(mode)
        if (glyph != null) {
            Icon(glyph, contentDescription = modeText(mode), tint = palette.text, modifier = Modifier.size(44.dp))
        } else {
            Text(
                modeText(mode),
                color = if (mode == AirMode.UNKNOWN) palette.textUnknown else palette.text,
                fontFamily = DisplayFont,
                fontSize = 19.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun HomeButton(active: Boolean, onClick: () -> Unit, modifier: Modifier) {
    BarButton(true, onClick, modifier, Lamp.of(active), home = true) {
        Image(
            painter = painterResource(R.drawable.hennessey_logo_square),
            contentDescription = "Home",
            modifier = Modifier.size(52.dp),
        )
    }
}

@Composable
internal fun SeatHeatButton(
    seat: SeatUi,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    mirrored: Boolean = false,
) {
    val palette = PhoenixTheme.palette
    val key = modifier.semantics {
        seat.level?.let { stateDescription = "$it of ${BarUiState.SEAT_LEVELS}" }
    }
    BarButton(enabled, onClick, key) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(
                if (mirrored) HvacGlyphs.SeatHeatMirrored else HvacGlyphs.SeatHeat,
                contentDescription = description,
                tint = keyColor(seat.lamp),
                modifier = Modifier.size(40.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(BarUiState.SEAT_LEVELS) { i ->
                    val color = if (i < (seat.level ?: 0)) palette.warning else palette.outline
                    Box(Modifier.size(11.dp, 5.dp).background(color, LampShape))
                }
            }
        }
    }
}

@Composable
internal fun AdjustmentGroup(
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    temperature: Boolean = true,
    onDown: () -> Unit,
    onUp: () -> Unit,
    readout: @Composable () -> Unit,
) {
    val palette = PhoenixTheme.palette
    Row(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        BarButton(enabled, onDown, Modifier.width(64.dp)) {
            Icon(Icons.Filled.Remove, "$label down", Modifier.size(36.dp), tint = if (temperature) palette.cool else palette.silver)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { readout() }
        BarButton(enabled, onUp, Modifier.width(64.dp)) {
            Icon(Icons.Filled.Add, "$label up", Modifier.size(36.dp), tint = if (temperature) palette.heat else palette.silver)
        }
    }
}

/** Long-press a setpoint to switch units. Leave room for the extra decimal in Celsius. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Temperature(temp: TempText, onToggleUnits: () -> Unit) {
    val palette = PhoenixTheme.palette
    Row(
        Modifier.fillMaxSize().combinedClickable(onClick = {}, onLongClick = onToggleUnits, onLongClickLabel = "Switch °F/°C"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            temp.value,
            color = if (temp.value == BarUiState.UNKNOWN_TEXT) palette.textUnknown else palette.text,
            fontFamily = DisplayFont,
            fontSize = if (temp.value.length > 2) 27.sp else 38.sp,
            maxLines = 1,
        )
        if (temp.unit != null) {
            Text(temp.unit, color = palette.silver, fontFamily = DisplayFont, fontSize = 15.sp, modifier = Modifier.padding(bottom = 11.dp))
        }
    }
}

@Composable
internal fun FanSpeed(segments: Int?, auto: Boolean) {
    val palette = PhoenixTheme.palette
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 9.dp).semantics {
            if (segments != null && !auto) contentDescription = "Fan $segments of ${BarUiState.FAN_SEGMENTS}"
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(HvacGlyphs.Fan, contentDescription = null, tint = palette.silver, modifier = Modifier.size(24.dp))
        if (auto || segments == null) {
            Text(
                if (auto) BarUiState.AUTO_TEXT else BarUiState.UNKNOWN_TEXT,
                color = if (auto) palette.text else palette.textUnknown,
                fontFamily = DisplayFont,
                fontSize = 18.sp,
                maxLines = 1,
            )
        } else {
            Row(Modifier.height(21.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                repeat(BarUiState.FAN_SEGMENTS) { i ->
                    Box(
                        Modifier.weight(1f)
                            .fillMaxHeight(0.35f + 0.65f * (i + 1) / BarUiState.FAN_SEGMENTS)
                            .background(if (i < segments) palette.activeFill else SolidColor(palette.outline), SegmentShape),
                    )
                }
            }
        }
    }
}
