package com.phoenix.hvacbar.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.phoenix.fytipc.ConnectionState
import com.phoenix.fytipc.climate.ClimateState
import com.phoenix.uitheme.AccentPreset
import com.phoenix.uitheme.HVAC_BAR_HEIGHT_PX

@Composable
private fun SampleBar(
    climate: ClimateState,
    connection: ConnectionState = ConnectionState.CONNECTED,
    preset: AccentPreset = AccentPreset.DEFAULT,
) {
    BarTheme(preset) {
        HvacBar(
            state = barUiState(climate, connection, useCelsius = false),
            onControl = {},
            onToggleUnits = {},
            onHome = {},
            homeActive = true,
        )
    }
}

@Preview(name = "All unknown", widthDp = 768, heightDp = HVAC_BAR_HEIGHT_PX)
@Composable
private fun PreviewAllUnknown() = SampleBar(ClimateState.EMPTY)

@Preview(name = "Typical driving", widthDp = 768, heightDp = HVAC_BAR_HEIGHT_PX)
@Composable
private fun PreviewTypical() = SampleBar(BarSamples.typicalDriving)

@Preview(name = "Typical driving, Race Red", widthDp = 768, heightDp = HVAC_BAR_HEIGHT_PX)
@Composable
private fun PreviewTypicalRaceRed() = SampleBar(BarSamples.typicalDriving, preset = AccentPreset.RACE_RED)

@Preview(name = "AUTO with DUAL", widthDp = 768, heightDp = HVAC_BAR_HEIGHT_PX)
@Composable
private fun PreviewAutoDual() = SampleBar(BarSamples.autoDual)

@Preview(name = "Full AUTO (fan and airflow)", widthDp = 768, heightDp = HVAC_BAR_HEIGHT_PX)
@Composable
private fun PreviewFullAuto() = SampleBar(BarSamples.fullAuto)

@Preview(name = "Defrost (front defrost, FEET+DEF)", widthDp = 768, heightDp = HVAC_BAR_HEIGHT_PX)
@Composable
private fun PreviewDefrost() = SampleBar(BarSamples.defrost)

@Preview(name = "Disconnected", widthDp = 768, heightDp = HVAC_BAR_HEIGHT_PX)
@Composable
private fun PreviewDisconnected() = SampleBar(BarSamples.typicalDriving, ConnectionState.DISCONNECTED)
