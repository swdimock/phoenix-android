package com.phoenix.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phoenix.uitheme.HVAC_BAR_HEIGHT_PX

/** Screen-layout constants shared by all launcher panes. Truck panel is 768x1024 at density 160. */
object LauncherLayout {
    const val PANEL_WIDTH_DP = 768
    const val PANEL_HEIGHT_DP = 1024

    /** Bottom strip owned by the external HVAC bar overlay (`com.phoenix.hvacbar`). Nothing of ours goes here. */
    val HvacBarInset: Dp
        @Composable get() = with(LocalDensity.current) { HVAC_BAR_HEIGHT_PX.toDp() }

    /** Minimum height for primary touch targets. */
    val TouchTarget = 96.dp
}
