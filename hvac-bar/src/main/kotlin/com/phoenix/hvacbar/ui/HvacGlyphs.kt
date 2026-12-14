package com.phoenix.hvacbar.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import com.phoenix.fytipc.climate.AirMode

/** Automotive pictograms, drawn on one 48-unit grid and tinted by the switch. */
internal object HvacGlyphs {
    val FrontDefrost by lazy { glyph("windshield") { defrostSymbol() } }

    private fun ImageVector.Builder.defrostSymbol() {
        outline("M3 14 Q24 2 45 14 L38 39 Q24 33 10 39 Z")
        heatWaves()
    }

    val SeatHeat by lazy { glyph("driver_seat") { seat() } }
    val SeatHeatMirrored by lazy {
        glyph("passenger_seat") {
            group(scaleX = -1f, translationX = 48f) { seat() }
        }
    }

    private fun ImageVector.Builder.seat() {
        solid(
            "M5 5 Q10 4 11 10 L14 29 Q15 33 19 33 L37 31 Q44 30 45 36 " +
                "L45 39 Q45 42 41 42 L14 42 Q8 42 7 35 L2 10 Q1 6 5 5 Z",
        )
        group(translationX = 4f, translationY = -6f) { heatWaves() }
    }

    private fun ImageVector.Builder.heatWaves() {
        for (offset in listOf(-9f, 0f, 9f)) {
            group(translationX = offset) {
                outline("M24 31 C29 25 19 23 24 17", width = 2.6f)
                solid("M24 12 L28 19 L20 19 Z")
            }
        }
    }

    val Recirculate by lazy {
        glyph("recirculation") {
            // Cabin and hood in profile, with the return arrow inside the car.
            outline(
                "M7 34 H3 V25 L6 22 L10 12 Q11 10 14 10 H25 Q28 10 30 13 " +
                    "L37 21 L44 23 Q46 24 46 27 V34 H43 M15 34 H33",
            )
            solid("M15 35 a4.5 4.5 0 1 1 -9 0 a4.5 4.5 0 1 1 9 0 M43 35 a4.5 4.5 0 1 1 -9 0 a4.5 4.5 0 1 1 9 0")
            outline("M13 25 C13 16 31 16 31 23 Q31 28 25 28 H20", width = 2.8f)
            solid("M14 28 L22 23 V33 Z")
        }
    }

    val Fan by lazy {
        glyph("fan") {
            solid("M29 24 a5 5 0 1 1 -10 0 a5 5 0 1 1 10 0")
            repeat(4) { i ->
                group(rotate = i * 90f, pivotX = 24f, pivotY = 24f) {
                    solid("M18 20 Q10 15 12 8 Q15 0 26 2 Q33 4 29 10 L25 17 Q21 16 18 20 Z")
                }
            }
        }
    }

    fun airflow(mode: AirMode): ImageVector? = when (mode) {
        AirMode.FACE -> Face
        AirMode.FACE_FEET -> FaceFeet
        AirMode.FEET -> Feet
        AirMode.FEET_DEFROST -> FeetDefrost
        AirMode.DEFROST -> Defrost
        AirMode.AUTO, AirMode.UNKNOWN -> null
    }

    private val Face by lazy { outlets("face", face = true) }
    private val FaceFeet by lazy { outlets("face_feet", face = true, feet = true) }
    private val Feet by lazy { outlets("feet", feet = true) }
    private val FeetDefrost by lazy { outlets("feet_defrost", feet = true, windshield = true) }
    private val Defrost by lazy { outlets("defrost", windshield = true) }

    private fun outlets(name: String, face: Boolean = false, feet: Boolean = false, windshield: Boolean = false) =
        glyph(name) {
            // Reclined torso, bent knee and lower leg. Keep arrows clear of the silhouette.
            solid("M44 8 a6 6 0 1 1 -12 0 a6 6 0 1 1 12 0")
            solid(
                "M31 18 C33 12 42 15 40 21 L36 32 Q35 36 30 35 L21 32 L17 44 " +
                    "Q16 47 12 45 Q10 44 11 41 L16 27 Q17 24 21 24 L28 26 Z",
            )
            if (face) solid("M3 10 L18 14 L19 10 L27 19 L16 22 L17 18 L2 14 Z")
            if (feet) solid("M2 24 L9 31 L12 28 L11 39 L1 36 L6 34 L0 28 Z")
            if (windshield) {
                // Match the adjacent defrost key, leaving space below for the floor arrow.
                group(scaleX = 0.6f, scaleY = 0.6f, translationY = -2f) { defrostSymbol() }
            }
        }

    private fun glyph(name: String, draw: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder("hvac_$name", 48.dp, 48.dp, 48f, 48f).apply(draw).build()

    private fun ImageVector.Builder.solid(path: String) {
        addPath(pathData = addPathNodes(path), fill = SolidColor(Color.White))
    }

    private fun ImageVector.Builder.outline(path: String, width: Float = 3f) {
        addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.White),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}
