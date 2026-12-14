package com.phoenix.hvacbar.overlay

import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import com.phoenix.uitheme.HVAC_BAR_HEIGHT_PX

/** Window placement on the truck panel, 768x1024 at density 160. */
object BarGeometry {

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
        HVAC_BAR_HEIGHT_PX,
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

}
