package com.phoenix.fytipc.profile

import com.phoenix.fytipc.climate.AirMode
import com.phoenix.fytipc.climate.ClimateAction
import com.phoenix.fytipc.climate.ClimateState
import com.phoenix.fytipc.climate.Setpoint
import kotlin.math.roundToInt

/**
 * Optional profile capability: the inverse of [VehicleProfile.reduce]. `mock-syu-ms` uses it to turn
 * its simulated [ClimateState] back into the vendor's CANBUS read codes, so the emulator follows
 * whatever the profile says.
 */
interface ClimateCodec {
    /** Setpoint range in whole degrees F; stepping past either end lands on the LO/HI sentinel. */
    val tempRangeF: IntRange

    /** Highest manual fan step. */
    val fanMax: Int

    /** Order a seat heat/vent level walks through on each cycle press, starting from off. */
    val seatLevelCycle: List<Int>

    /** Airflow modes the vehicle has a direct setter for, in the order [ClimateAction.CycleMode] walks. */
    val settableModes: List<AirMode>

    /** CANBUS code -> single int value for every known field of [state], in reporting order. */
    fun encode(state: ClimateState): Map<Int, Int>
}

/**
 * FYT `U_AIR_TEMP_*` value encoding (wiki page 5, plus `wk2-climate` `Values.kt`, verified on WK2):
 * with `U_AIR_TEMP_UNIT = 1` the raw value is whole degrees F; with 0 it is half-degrees C.
 * -2 = LO (also set by the MAX A/C macro), -3 = HI, -1 = unavailable / not fitted.
 * Values outside [RAW_MIN]..[RAW_MAX] are treated as unknown, matching the OEM renderer.
 */
object FytTemperature {
    const val LO = -2
    const val HI = -3
    const val UNAVAILABLE = -1
    const val RAW_MIN = 30
    const val RAW_MAX = 128

    fun decode(raw: Int, celsius: Boolean = false): Setpoint = when {
        raw == LO -> Setpoint(sentinel = Setpoint.Sentinel.LO)
        raw == HI -> Setpoint(sentinel = Setpoint.Sentinel.HI)
        raw < RAW_MIN || raw > RAW_MAX -> Setpoint()
        celsius -> Setpoint(tenthsC = raw * 5)
        else -> Setpoint(tenthsC = fToTenthsC(raw))
    }

    /** Fahrenheit wire value for [setpoint], or null when it is unknown. */
    fun encodeF(setpoint: Setpoint): Int? = encode(setpoint, celsius = false)

    /** Wire value for [setpoint] in the given unit (whole F or half C), or null when it is unknown. */
    fun encode(setpoint: Setpoint, celsius: Boolean): Int? = when (setpoint.sentinel) {
        Setpoint.Sentinel.LO -> LO
        Setpoint.Sentinel.HI -> HI
        Setpoint.Sentinel.NONE -> setpoint.tenthsC?.let { if (celsius) (it / 5.0).roundToInt() else tenthsCToF(it) }
    }

    fun fToTenthsC(f: Int): Int = ((f - 32) * 50 / 9.0).roundToInt()

    /** Same rounding as [Setpoint.displayF], so a round trip shows the same number. */
    fun tenthsCToF(tenthsC: Int): Int = Math.round(tenthsC / 10.0 * 9 / 5 + 32).toInt()

    fun ofF(f: Int): Setpoint = Setpoint(tenthsC = fToTenthsC(f))

    /**
     * One button press of [deltaF] degrees. Measured on WK2: sweeping steps *into* the sentinels at
     * the ends of the range rather than clamping, and steps back out of them.
     */
    fun step(setpoint: Setpoint, deltaF: Int, range: IntRange): Setpoint {
        val next: Int = when (setpoint.sentinel) {
            Setpoint.Sentinel.LO -> if (deltaF > 0) range.first else return setpoint
            Setpoint.Sentinel.HI -> if (deltaF < 0) range.last else return setpoint
            Setpoint.Sentinel.NONE -> {
                val f = setpoint.tenthsC?.let(::tenthsCToF) ?: return setpoint
                when {
                    deltaF > 0 && f >= range.last -> return Setpoint(sentinel = Setpoint.Sentinel.HI)
                    deltaF < 0 && f <= range.first -> return Setpoint(sentinel = Setpoint.Sentinel.LO)
                    else -> (f + deltaF).coerceIn(range)
                }
            }
        }
        return ofF(next)
    }
}

/**
 * Airflow on FYT is three independent flags, `U_AIR_BLOW_UP/BODY/FOOT_LEFT` (18/19/20), not an
 * enum (wiki page 5); [ClimateState.mode] derives the name. Four combinations are named by the OEM
 * cycle button; [AirMode.DEFROST] for "windshield only" is our mapping and UNVERIFIED. All-clear
 * reads as [AirMode.AUTO]; the front-defrost macro's up+body combination reads as [AirMode.UNKNOWN].
 */
/**
 * FYT outside ambient on MAIN [com.phoenix.fytipc.MainCodes.U_TEMP_OUT] (wiki / `wk2-climate`):
 * bit 28 set means valid; low 16 bits are tenths °C offset by [OFFSET]. Cleared bit 28 or a value
 * outside [TENTHS_MIN]..[TENTHS_MAX] is treated as unknown. F-150 packing UNVERIFIED.
 */
object FytOutsideTemp {
    const val VALID_BIT = 1 shl 28
    const val OFFSET = 1_000
    const val TENTHS_MIN = -400  // -40.0 C
    const val TENTHS_MAX = 600   //  60.0 C

    fun decode(raw: Int): Setpoint {
        if (raw and VALID_BIT == 0) return Setpoint()
        val tenths = (raw and 0xFFFF) - OFFSET
        return if (tenths in TENTHS_MIN..TENTHS_MAX) Setpoint(tenthsC = tenths) else Setpoint()
    }

    /** Packed MAIN wire value for [setpoint], or null when unknown. */
    fun encode(setpoint: Setpoint): Int? =
        setpoint.tenthsC?.takeIf { it in TENTHS_MIN..TENTHS_MAX }?.let { VALID_BIT or ((it + OFFSET) and 0xFFFF) }

    /**
     * Status-bar packing used by `com.syu.view.OutTempView` on this unit.
     * Bits 30..31 select HIGH / LOW / blank; 0 is a normal reading.
     * Bit 28 set means the number is Fahrenheit, otherwise Celsius.
     * The low field is tenths of that unit, offset by [OFFSET].
     * The truck value `0x10000532` is 33.0 °F, matching the status bar.
     */
    fun decodeStatusBar(raw: Int): Setpoint {
        if (raw == 0) return Setpoint()
        if ((raw ushr 30) and 0x3 != 0) return Setpoint()
        val tenths = (raw and 0x0FFFFFFF) - OFFSET
        val fahrenheit = (raw ushr 28) and 1 == 1
        return if (fahrenheit) {
            val tenthsF = tenths
            if (tenthsF !in -600..1600) return Setpoint()
            Setpoint(tenthsC = Math.round((tenthsF / 10.0 - 32.0) * 50.0 / 9.0).toInt())
        } else {
            if (tenths !in TENTHS_MIN..TENTHS_MAX) return Setpoint()
            Setpoint(tenthsC = tenths)
        }
    }
}

object FytAirflow {
    /** Mode after [current] in [settable]; anything not in [settable] restarts at its first entry. */
    fun next(current: AirMode, settable: List<AirMode>): AirMode {
        require(settable.isNotEmpty()) { "no settable airflow modes" }
        val i = settable.indexOf(current)
        return settable[(i + 1) % settable.size]
    }
}
