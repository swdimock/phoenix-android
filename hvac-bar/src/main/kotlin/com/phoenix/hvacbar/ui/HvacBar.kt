package com.phoenix.hvacbar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoenix.hvacbar.R
import com.phoenix.uitheme.PhoenixShapes
import com.phoenix.uitheme.PhoenixTheme

// Two 64 dp rows and three 4 dp gaps fill the stock 140 px strip at 160 dpi.
private val Gap = 4.dp

/** HOME remains available even when the vehicle link is down. */
@Composable
fun HvacBar(
    state: BarUiState,
    onControl: (BarControl) -> Unit,
    onToggleUnits: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
    homeActive: Boolean = false,
    hint: String? = null,
) {
    val palette = PhoenixTheme.palette
    val backing = Brush.verticalGradient(listOf(palette.background, palette.backgroundRaised))
    Box(modifier.fillMaxSize().background(backing)) {
        Row(Modifier.fillMaxSize().padding(Gap), horizontalArrangement = Arrangement.spacedBy(Gap)) {
            HomeButton(homeActive, onHome, Modifier.width(68.dp))
            Column(
                Modifier.weight(1f).alpha(if (state.interactive) 1f else 0.4f),
                verticalArrangement = Arrangement.spacedBy(Gap),
            ) {
                ToggleRow(state, onControl, Modifier.weight(1f))
                AdjustmentRow(state, onControl, onToggleUnits, Modifier.weight(1f))
            }
        }
        val label = if (!state.interactive) stringResource(R.string.vehicle_link) else hint
        if (label != null) {
            Text(
                label,
                color = palette.text,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center)
                    .background(palette.surfaceHigh, PhoenixShapes.Chip)
                    .padding(horizontal = 12.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(state: BarUiState, onControl: (BarControl) -> Unit, modifier: Modifier) {
    val enabled = state.interactive
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        val key = Modifier.weight(1f)
        SeatHeatButton(state.driverSeatHeat, "Driver seat heat", enabled, { onControl(BarControl.DRIVER_SEAT_HEAT) }, key)
        IconToggle(Icons.Filled.PowerSettingsNew, "Power", state.power, enabled, { onControl(BarControl.POWER) }, key, size = 34.dp)
        LabelButton("AUTO", state.auto, enabled, { onControl(BarControl.AUTO) }, key)
        LabelButton("A/C", state.ac, enabled, { onControl(BarControl.AC) }, key)
        ModeButton(state.mode, enabled, { onControl(BarControl.MODE) }, key)
        IconToggle(HvacGlyphs.FrontDefrost, "Front defrost", state.frontDefrost, enabled, { onControl(BarControl.FRONT_DEFROST) }, key)
        IconToggle(HvacGlyphs.Recirculate, "Recirculation", state.recirculate, enabled, { onControl(BarControl.RECIRCULATE) }, key)
        LabelButton("DUAL", state.dual, enabled, { onControl(BarControl.DUAL) }, key)
        SeatHeatButton(state.passengerSeatHeat, "Passenger seat heat", enabled, { onControl(BarControl.PASSENGER_SEAT_HEAT) }, key, mirrored = true)
    }
}

@Composable
private fun AdjustmentRow(
    state: BarUiState,
    onControl: (BarControl) -> Unit,
    onToggleUnits: () -> Unit,
    modifier: Modifier,
) {
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        // Each group lines up with three keys above it; the readout takes the spare width.
        val group = Modifier.weight(1f)
        AdjustmentGroup(
            "Driver temperature", state.interactive, group,
            onDown = { onControl(BarControl.DRIVER_TEMP_DOWN) },
            onUp = { onControl(BarControl.DRIVER_TEMP_UP) },
        ) { Temperature(state.driverTemp, onToggleUnits) }
        AdjustmentGroup(
            "Fan", state.interactive, group, temperature = false,
            onDown = { onControl(BarControl.FAN_DOWN) },
            onUp = { onControl(BarControl.FAN_UP) },
        ) { FanSpeed(state.fanSegments, state.fanAuto) }
        AdjustmentGroup(
            "Passenger temperature", state.interactive, group,
            onDown = { onControl(BarControl.PASSENGER_TEMP_DOWN) },
            onUp = { onControl(BarControl.PASSENGER_TEMP_UP) },
        ) { Temperature(state.passengerTemp, onToggleUnits) }
    }
}
