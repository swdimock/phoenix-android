package com.phoenix.launcher.ui

import androidx.compose.ui.unit.dp

/** Screen-layout constants shared by all launcher panes. Truck panel is 768x1024 at density 160. */
object LauncherLayout {
    const val PANEL_WIDTH_DP = 768
    const val PANEL_HEIGHT_DP = 1024

    /** Bottom strip owned by the external HVAC bar overlay (`com.phoenix.hvacbar`). Nothing of ours goes here. */
    val HvacBarInset = 227.dp

    /** Minimum height for primary touch targets. */
    val TouchTarget = 96.dp
}
