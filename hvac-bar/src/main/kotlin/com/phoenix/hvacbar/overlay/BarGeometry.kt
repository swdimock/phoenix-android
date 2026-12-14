package com.phoenix.hvacbar.overlay

import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager

/**
 * Size and window placement of the bar on the truck panel, 768x1024 at density 160.
 * The stock `com.syu.air` strip is 140 px tall. This bar keeps 227 px so its three rows stay tappable.
 */
object BarGeometry {

    const val PANEL_WIDTH_PX = 768
    const val PANEL_HEIGHT_PX = 1024

    /** Bar height in physical pixels. Density 160 makes this the same number of dp. */
    const val HEIGHT_PX = 227

    /** Stock climate strip height. The Phoenix bar sits above it while that strip is showing. */
    const val STOCK_BAR_PX = 140

    /** Collapsed handle height, small enough to leave the app underneath reachable. */
    const val COLLAPSED_HEIGHT_PX = 64

    /** Collapsed handle width. The rest of the bottom stays free for the app underneath. */
    const val COLLAPSED_WIDTH_PX = 220

    /**
     * Window parameters for the bottom-anchored overlay. Touches outside the bar pass through.
     *
     * The stock `com.syu.air` strip is the navigation bar, so the default overlay insets would
     * place this window above that strip. Fitting no insets, and allowing the window outside
     * the app frame, pins the bar to the bottom of the 1024 px panel and leaves the Android Auto
     * taskbar above it.
     */
    fun overlayLayoutParams(): WindowManager.LayoutParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        HEIGHT_PX,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM
        title = "HvacBar"
        setFitInsetsTypes(0)
        setFitInsetsSides(0)
    }

    /** Places the bar above the stock strip when that strip is showing, and shrinks it while collapsed. */
    fun applyPlacement(
        params: WindowManager.LayoutParams,
        collapsed: Boolean,
        stockBarVisible: Boolean,
    ) {
        params.y = if (stockBarVisible) STOCK_BAR_PX else 0
        if (collapsed) {
            params.width = COLLAPSED_WIDTH_PX
            params.height = COLLAPSED_HEIGHT_PX
            params.gravity = Gravity.BOTTOM or Gravity.START
        } else {
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = HEIGHT_PX
            params.gravity = Gravity.BOTTOM
        }
    }
}
