package com.phoenix.fytipc.profile

import com.phoenix.fytipc.CanbusCodes
import com.phoenix.fytipc.MainCodes
import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.climate.AirMode
import com.phoenix.fytipc.climate.ClimateAction
import com.phoenix.fytipc.climate.ClimateState
import com.phoenix.fytipc.climate.Zone

/**
 * Reference profile transcribed from chrisuthe/7870-Projects (Jeep Grand Cherokee WK2, UIS7870,
 * PA canbus base protocol 374, vendor class `Car_0374_PA_Jeep_All` / `..._Wrangler`).
 * Sources: wiki "5 Climate Data Codes" (read codes, sentinels), "6 Sending Commands" (write indices),
 * the wiki home page corrections (AUTO toggle, MAX A/C side effects, seat cycle) and the
 * `wk2-climate` app (`Values.kt`: HI sentinel -3, unavailable -1). Everything here was measured on a
 * WK2 by that project; none of it has been measured on an F-150.
 */
object Wk2ReferenceProfile : VehicleProfile, ClimateCodec {
    override val id = "wk2-reference"
    override val displayName = "Jeep WK2 (reference, UIS7870)"

    /** `FinalCanbus` `U_AIR_*` read codes (universal across FYT vehicles; wiki page 5). */
    object Codes {
        const val U_AIR_POWER = 10
        const val U_AIR_AC = 11
        const val U_AIR_CYCLE = 12              // recirculate
        const val U_AIR_AUTO = 13
        const val U_AIR_DUAL = 14               // NOT what the DUAL button drives; see U_AIR_DUAL_SYNC
        const val U_AIR_REAR_DEFROST = 16
        const val U_AIR_BLOW_UP_LEFT = 18       // windshield flag
        const val U_AIR_BLOW_BODY_LEFT = 19     // face flag
        const val U_AIR_BLOW_FOOT_LEFT = 20     // feet flag
        const val U_AIR_WIND_LEVEL = 21         // U_AIR_WIND_LEVEL_LEFT: 0..7, 15 = AUTO sentinel
        const val U_AIR_TEMP_LEFT = 27
        const val U_AIR_TEMP_RIGHT = 28
        const val U_AIR_SEAT_HEAT_LEFT = 29     // U_AIR_SEAT_HOT_LEFT, 0..3
        const val U_AIR_SEAT_HEAT_RIGHT = 30
        const val U_AIR_SEAT_BLOW_LEFT = 31     // ventilation, 0..3, mutually exclusive with heat
        const val U_AIR_SEAT_BLOW_RIGHT = 32
        const val U_AIR_TEMP_UNIT = 37          // 1 = Fahrenheit
        const val U_AIR_ACMAX = 53              // MAX A/C
        const val U_AIR_DUAL_SYNC = 62          // U_AIR_SYNC, DUAL polarity: 1 = zones independent
        const val U_AIR_FRONT_DEFROST = 65
        const val U_AIR_HOT_STEER = 66          // heated steering wheel
        const val U_CANBUS_ID = 1000            // packed: low 16 = protocol base, high 16 = variant
    }

    /** Fan value reported while AUTO owns the blower. Never a speed. */
    const val FAN_AUTO = 15

    /** Write: `canbus.cmd(CMD_CODE, intArrayOf(1, index))` (wiki page 6, `sendInt(7, 6, {1, N})`). */
    const val CMD_CODE = 6

    /** First element of every write payload. */
    const val CMD_PREFIX = 1

    /** WK2 command indices from `Car_0374_PA_Jeep_All` plus the wiki's live sweep (page 6). */
    object CmdIndex {
        const val AC = 1                 // toggle
        const val AUTO = 2               // toggle + macro: on = A/C on, airflow clear, fan 15; off = fan 3, FACE
        const val RECIRC = 3             // toggle
        const val TEMP_LEFT_UP = 4       // 1 F per press
        const val TEMP_LEFT_DOWN = 5
        const val FAN_UP = 6             // exits AUTO (lands on fan 3)
        const val FAN_DOWN = 7
        const val AIRFLOW_FACE = 8       // idempotent setter
        const val AIRFLOW_FACE_FEET = 9  // idempotent setter
        const val AIRFLOW_FEET = 10      // idempotent setter (25 is a duplicate)
        const val AIRFLOW_FEET_DEFROST = 11 // idempotent setter
        const val FRONT_DEFROST = 12     // macro: recirc on, fan 6
        const val DUAL = 13              // the OEM "DUAL" button; toggles U_AIR_SYNC (62)
        const val REAR_DEFROST = 14      // toggle
        const val MAX_AC = 15            // macro: temps -> LO, recirc on, A/C on, AUTO off, fan 7
        const val POWER = 16             // toggle; turns climate OFF. Dangerous on cars with no HVAC panel
        const val SEAT_HEAT_LEFT = 17    // cycles 0 -> 3 -> 1 -> 0
        const val SEAT_HEAT_RIGHT = 18
        const val TEMP_RIGHT_UP = 20
        const val TEMP_RIGHT_DOWN = 21
        const val SEAT_COOL_LEFT = 22    // cycles (order assumed same as heat; UNVERIFIED)
        const val SEAT_COOL_RIGHT = 23
        const val HEATED_WHEEL = 24      // toggle
    }

    /**
     * Idempotent airflow setters in OEM cycle order (wiki page 5). There is no cycle command:
     * [ClimateAction.CycleMode] sends the setter for the next entry, [ClimateAction.SetMode] its own.
     */
    val airflowSetters: Map<AirMode, Int> = linkedMapOf(
        AirMode.FACE to CmdIndex.AIRFLOW_FACE,
        AirMode.FACE_FEET to CmdIndex.AIRFLOW_FACE_FEET,
        AirMode.FEET to CmdIndex.AIRFLOW_FEET,
        AirMode.FEET_DEFROST to CmdIndex.AIRFLOW_FEET_DEFROST,
    )

    override val tempRangeF: IntRange = 60..84    // WK2 driver setpoint measured 60..84
    override val fanMax: Int = 7
    override val seatLevelCycle: List<Int> = listOf(0, 3, 1)
    override val settableModes: List<AirMode> = airflowSetters.keys.toList()

    override val climateReadCodes: Set<Int> = setOf(
        Codes.U_AIR_POWER, Codes.U_AIR_AC, Codes.U_AIR_CYCLE, Codes.U_AIR_AUTO, Codes.U_AIR_REAR_DEFROST,
        Codes.U_AIR_BLOW_UP_LEFT, Codes.U_AIR_BLOW_BODY_LEFT, Codes.U_AIR_BLOW_FOOT_LEFT,
        Codes.U_AIR_WIND_LEVEL, Codes.U_AIR_TEMP_LEFT, Codes.U_AIR_TEMP_RIGHT,
        Codes.U_AIR_SEAT_HEAT_LEFT, Codes.U_AIR_SEAT_HEAT_RIGHT, Codes.U_AIR_SEAT_BLOW_LEFT, Codes.U_AIR_SEAT_BLOW_RIGHT,
        Codes.U_AIR_TEMP_UNIT, Codes.U_AIR_ACMAX, Codes.U_AIR_DUAL_SYNC, Codes.U_AIR_FRONT_DEFROST,
    )

    override fun reduce(state: ClimateState, update: ModuleUpdate): ClimateState =
        ClimateReducers.reduceGeneric(state, update)

    override fun command(action: ClimateAction, current: ClimateState): ModuleCommand? =
        ClimateReducers.commandGeneric(action, current)

    override fun encode(state: ClimateState): Map<Int, Int> = ClimateReducers.encodeGeneric(state)

    override val audioReadinessCodes: Set<Int> = setOf(CanbusCodes.U_EXIST_AIR)
    override fun isAudioPathReadySignal(update: ModuleUpdate): Boolean =
        update.module == Modules.CANBUS && update.code in audioReadinessCodes && (update.int0 ?: 0) > 0

    override val audioSourceSelectCommand: ModuleCommand? = null
    override val audioSourceRadioCommand: ModuleCommand? = null
}

/**
 * 2009-2014 Ford F-150 (2011 Raptor, Sync 2, dual-zone auto climate) on Phoenix Automotive FYT UIS7862.
 * CAN box id 721349 (`CAR_453_PA_Ford_F150_10_CD`), protocol name `10F150_240117`.
 *
 * Read codes were observed on the truck on 2026-12-12. Write indices come from
 * `Car_0452_PA_Ford_F150.sendCmd`, which sends module 7, command 0, payload `{1, index}`.
 * Those writes have not been sent from this app yet.
 *
 * Seat heat is assumed: levels on codes 29 and 30, cycle commands 17 and 18. Both levels stayed 0
 * while the stock seat icons were tapped.
 */
object FordF150Profile : VehicleProfile, ClimateCodec {
    override val id = "ford-f150-2009-2014"
    override val displayName = "Ford F-150 2009-2014 (Phoenix)"

    /** Observed CAN box id on codes 1000 and 1037. */
    const val CANBUS_ID = 721349

    /** Volume and mute. Not a climate code. Mute is the value 0. */
    const val VOLUME = 127

    /** Factory audio source and its text readout, e.g. FM1 / 96.3 or SYNC / AUX. */
    const val SOURCE_NAME = 129
    const val DISPLAY_TEXT = 142

    /** `Car_0452_PA_Ford_F150.CMD_AIR_CTRL`. */
    const val CMD_CODE = 0

    const val CMD_PREFIX = 1

    object CmdIndex {
        const val AC = 1
        const val AUTO = 2
        const val RECIRC = 3
        const val TEMP_LEFT_UP = 4
        const val TEMP_LEFT_DOWN = 5
        const val FAN_UP = 6
        const val FAN_DOWN = 7
        const val AIRFLOW_FACE = 8
        const val AIRFLOW_FACE_FEET = 9
        const val AIRFLOW_FEET = 10
        const val AIRFLOW_FEET_DEFROST = 11
        const val FRONT_DEFROST = 12
        const val DUAL = 13
        const val REAR = 14
        const val POWER = 16
        const val SEAT_HEAT_LEFT = 17
        const val SEAT_HEAT_RIGHT = 18
        const val TEMP_RIGHT_UP = 20
        const val TEMP_RIGHT_DOWN = 21
        const val SEAT_COOL_LEFT = 22
        const val SEAT_COOL_RIGHT = 23
        const val HEATED_WHEEL = 24
    }

    val airflowSetters: Map<AirMode, Int> = linkedMapOf(
        AirMode.FACE to CmdIndex.AIRFLOW_FACE,
        AirMode.FACE_FEET to CmdIndex.AIRFLOW_FACE_FEET,
        AirMode.FEET to CmdIndex.AIRFLOW_FEET,
        AirMode.FEET_DEFROST to CmdIndex.AIRFLOW_FEET_DEFROST,
    )

    // Ford dual-zone range. Captures showed 70..73 F; the ends of the range were not swept.
    override val tempRangeF: IntRange = 60..85
    override val fanMax: Int = 7
    /** Assumed cycle. Seat levels stayed 0 during the truck captures. */
    override val seatLevelCycle: List<Int> = listOf(0, 3, 1)
    override val settableModes: List<AirMode> = airflowSetters.keys.toList()

    override val climateReadCodes: Set<Int> = setOf(
        Wk2ReferenceProfile.Codes.U_AIR_POWER,
        Wk2ReferenceProfile.Codes.U_AIR_AC,
        Wk2ReferenceProfile.Codes.U_AIR_CYCLE,
        Wk2ReferenceProfile.Codes.U_AIR_AUTO,
        Wk2ReferenceProfile.Codes.U_AIR_BLOW_UP_LEFT,
        Wk2ReferenceProfile.Codes.U_AIR_BLOW_BODY_LEFT,
        Wk2ReferenceProfile.Codes.U_AIR_BLOW_FOOT_LEFT,
        Wk2ReferenceProfile.Codes.U_AIR_WIND_LEVEL,
        Wk2ReferenceProfile.Codes.U_AIR_TEMP_LEFT,
        Wk2ReferenceProfile.Codes.U_AIR_TEMP_RIGHT,
        Wk2ReferenceProfile.Codes.U_AIR_SEAT_HEAT_LEFT,
        Wk2ReferenceProfile.Codes.U_AIR_SEAT_HEAT_RIGHT,
        Wk2ReferenceProfile.Codes.U_AIR_TEMP_UNIT,
        Wk2ReferenceProfile.Codes.U_AIR_DUAL_SYNC,
        Wk2ReferenceProfile.Codes.U_AIR_FRONT_DEFROST,
    )

    override val climateSubscriptions: Map<Int, Set<Int>>
        get() = mapOf(
            Modules.CANBUS to climateReadCodes,
            Modules.MAIN to setOf(MainCodes.U_TEMP_OUT),
        )

    override fun reduce(state: ClimateState, update: ModuleUpdate): ClimateState {
        if (update.module == Modules.MAIN && update.code == MainCodes.U_TEMP_OUT) {
            val raw = update.int0 ?: return state
            return state.copy(outsideTemp = FytOutsideTemp.decodeStatusBar(raw), lastUpdateMs = update.timestampMs)
        }
        if (update.module == Modules.CANBUS && update.code == VOLUME) return state
        return ClimateReducers.reduceGeneric(state, update)
    }

    override fun command(action: ClimateAction, current: ClimateState): ModuleCommand? {
        val i = CmdIndex
        val index = when (action) {
            ClimateAction.Power -> i.POWER
            ClimateAction.ToggleAuto -> i.AUTO
            ClimateAction.ToggleAc -> i.AC
            ClimateAction.ToggleMaxAc -> return null
            ClimateAction.ToggleDual -> i.DUAL
            ClimateAction.ToggleRecirculate -> i.RECIRC
            ClimateAction.ToggleRearDefrost -> return null
            ClimateAction.ToggleFrontDefrost -> i.FRONT_DEFROST
            ClimateAction.FanUp -> i.FAN_UP
            ClimateAction.FanDown -> i.FAN_DOWN
            ClimateAction.CycleMode -> airflowSetters.getValue(
                FytAirflow.next(current.mode, settableModes),
            )
            is ClimateAction.SetMode -> airflowSetters[action.mode] ?: return null
            is ClimateAction.TempUp -> if (action.zone == Zone.DRIVER) i.TEMP_LEFT_UP else i.TEMP_RIGHT_UP
            is ClimateAction.TempDown -> if (action.zone == Zone.DRIVER) i.TEMP_LEFT_DOWN else i.TEMP_RIGHT_DOWN
            is ClimateAction.CycleSeatHeat -> if (action.zone == Zone.DRIVER) i.SEAT_HEAT_LEFT else i.SEAT_HEAT_RIGHT
            is ClimateAction.CycleSeatCool -> return null
        }
        return ModuleCommand(Modules.CANBUS, CMD_CODE, intArrayOf(CMD_PREFIX, index))
    }

    override fun encode(state: ClimateState): Map<Int, Int> = ClimateReducers.encodeGeneric(state)

    override val audioReadinessCodes: Set<Int> = setOf(CanbusCodes.U_EXIST_AIR)
    override fun isAudioPathReadySignal(update: ModuleUpdate): Boolean =
        update.module == Modules.CANBUS && update.code in audioReadinessCodes && (update.int0 ?: 0) > 0

    /**
     * `PAFordCarSyncActi.sendCmd` sends CANBUS command 2 with `{button, pressed}`.
     * AUX is button 11 and AM/FM is button 12. Press is 1, release is 0.
     */
    const val SYNC_BUTTON_CMD = 2
    const val SYNC_POWER = 3
    const val SYNC_AUX = 11
    const val SYNC_AMFM = 12

    private fun syncButton(button: Int, pressed: Int) =
        ModuleCommand(Modules.CANBUS, SYNC_BUTTON_CMD, intArrayOf(button, pressed))

    override val audioSourceSelectCommand: ModuleCommand = syncButton(SYNC_AUX, 1)
    override val audioSourceRadioCommand: ModuleCommand = syncButton(SYNC_AMFM, 1)
    override val audioSourceSelectCommands: List<ModuleCommand> =
        listOf(syncButton(SYNC_AUX, 1), syncButton(SYNC_AUX, 0))
    override val audioSourceRadioCommands: List<ModuleCommand> =
        listOf(syncButton(SYNC_AMFM, 1), syncButton(SYNC_AMFM, 0))
    override val audioSourcePowerCommands: List<ModuleCommand> =
        listOf(syncButton(SYNC_POWER, 1), syncButton(SYNC_POWER, 0))
}
