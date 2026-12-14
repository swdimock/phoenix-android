package com.phoenix.launcher.vehicle

import com.phoenix.fytipc.CanbusCodes
import com.phoenix.fytipc.MainCodes
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.climate.ClimateState
import com.phoenix.fytipc.profile.FordF150Profile
import com.phoenix.fytipc.profile.VehicleProfile
import java.util.Locale

/** Observed values only. A source selection is a request, not evidence of what is playing. */
data class DashboardState(
    val source: String = "",
    val display: String = "",
    val volume: Int? = null,
    val outsideF: String? = null,
    val headingDegrees: Int? = null,
) {
    fun receive(update: ModuleUpdate, profile: VehicleProfile): DashboardState {
        if (update.module == Modules.MAIN && update.code == MainCodes.U_TEMP_OUT) {
            val temp = profile.reduce(ClimateState.EMPTY, update).outsideTemp
            return copy(outsideF = temp.takeIf { it.isKnown }?.displayF())
        }
        if (update.module != Modules.CANBUS) return this
        return when (update.code) {
            FordF150Profile.SOURCE_NAME -> copy(source = update.strings?.firstOrNull()?.trim().orEmpty())
            FordF150Profile.DISPLAY_TEXT -> copy(display = update.strings?.firstOrNull()?.trim().orEmpty())
            FordF150Profile.VOLUME -> copy(volume = update.int0?.takeIf { it >= 0 })
            // UNVERIFIED on the F-150: omit the compass unless the vendor supplies a valid angle.
            CanbusCodes.U_GPS_ANGLE -> copy(headingDegrees = update.int0?.takeIf { it in 0..359 })
            else -> this
        }
    }

    val heading: String? get() = headingDegrees?.let { directions[((it + 22) / 45) % directions.size] }

    val band: String?
        get() = when {
            source.startsWith("FM", ignoreCase = true) -> "FM"
            source.startsWith("AM", ignoreCase = true) -> "AM"
            else -> null
        }

    /** The SYNC display can also contain scrolling text. Never place that text on the tuning scale. */
    val frequency: Double?
        get() {
            val value = display.replace(',', '.').toDoubleOrNull() ?: return null
            return when (band) {
                "FM" -> value.takeIf { it in 87.5..108.0 }
                "AM" -> value.takeIf { it in 520.0..1710.0 }
                else -> null
            }
        }

    fun showProjection(projecting: Boolean): Boolean {
        if (!projecting) return false
        if (source.isEmpty() || source.equals("AUX", true)) return true
        return source.equals("SYNC", true) && (display.isEmpty() || display.equals("AUX", true))
    }

    private companion object {
        val directions = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    }
}

/** Elapsed time uses the monotonic clock so wall-clock corrections do not change trip length. */
internal fun elapsedLabel(startMs: Long?, nowMs: Long): String {
    if (startMs == null) return "–:––:––"
    val seconds = (nowMs - startMs).coerceAtLeast(0) / 1_000
    return String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}
