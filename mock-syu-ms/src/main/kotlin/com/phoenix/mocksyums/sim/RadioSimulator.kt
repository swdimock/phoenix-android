package com.phoenix.mocksyums.sim

import com.phoenix.fytipc.ModuleCommand
import com.phoenix.fytipc.ModuleUpdate
import com.phoenix.fytipc.Modules
import com.phoenix.fytipc.profile.FordF150Profile
import com.phoenix.fytipc.profile.VehicleProfile
import com.phoenix.fytipc.radio.FordSyncButton
import com.phoenix.fytipc.radio.FordSyncButton.*
import com.phoenix.fytipc.radio.RadioIndicator
import com.phoenix.fytipc.radio.RadioReducer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Stand-in for the Ford ACM, not the Android RADIO module. FM is in tenths of MHz, AM in kHz. */
class RadioSimulator(
    private val scope: CoroutineScope,
    private val profile: VehicleProfile,
    private val publish: (ModuleUpdate) -> Unit,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private enum class Source { FM1, FM2, AM, SYNC, SIRIUS, OFF }

    private val stations = mapOf(
        Source.FM1 to listOf(891, 925, 963, 987, 1011, 1057),
        Source.FM2 to listOf(883, 907, 947, 995, 1035, 1079),
        Source.AM to listOf(550, 710, 850, 1000, 1210, 1510),
    )
    private val presets = stations.mapValues { it.value.toMutableList() }
    private val frequency = stations.mapValues { it.value[2] }.toMutableMap()
    private var source = Source.FM1
    private var resumeSource = source
    private var volume = 12
    private var direct: String? = null
    private var info: String? = null
    private var channel = 1
    private var awake = true
    private val pressed = mutableMapOf<FordSyncButton, Long>()
    private val repeats = mutableMapOf<FordSyncButton, Job>()
    private var scanJob: Job? = null
    private val last = mutableMapOf<Int, ModuleUpdate>()

    /** MockRuntime can mirror this to the audio path after manual source changes. */
    val isAux: Boolean
        @Synchronized get() = awake && profile == FordF150Profile && source == Source.SYNC

    @Synchronized
    fun coldBoot() {
        awake = true
        volume = 12
        last.clear()
        select(Source.FM1)
    }

    @Synchronized
    fun sleep() {
        awake = false
        stopKeys()
    }

    private fun stopKeys() {
        pressed.clear()
        repeats.values.forEach { it.cancel() }
        repeats.clear()
        scanJob?.cancel()
        scanJob = null
    }

    private fun select(next: Source) {
        stopKeys()
        if (next != Source.OFF) resumeSource = next
        source = next
        direct = null
        info = null
        emitDisplay()
    }

    @Synchronized
    fun cycleSource() {
        if (awake) select(Source.entries[(source.ordinal + 1) % Source.entries.size])
    }

    @Synchronized
    fun updateRds(text: String) {
        if (!awake || source == Source.OFF) return
        info = text
        emitDisplay()
    }

    /** Pass AUX through only if AudioPathSimulator accepted the selection after its boot delay. */
    @Synchronized
    fun onCommand(cmd: ModuleCommand): Boolean {
        if (!awake || profile != FordF150Profile || cmd.module != Modules.CANBUS ||
            cmd.code != FordF150Profile.SYNC_BUTTON_CMD
        ) return false
        val args = cmd.ints ?: return false
        if (args.size != 2 || args[1] !in 0..1) return false
        val key = FordSyncButton.fromCode(args[0]) ?: return false
        if (key == CD || key == LOAD || key == EJECT) return false
        if (args[1] == 0) {
            val start = pressed.remove(key) ?: return true
            val digit = key.digit
            if (digit != null) number(digit, nowMs() - start >= 1_000)
            repeats.remove(key)?.cancel()
        } else {
            if (key in pressed) return true
            pressed[key] = nowMs()
            press(key)
        }
        emitDisplay()
        return true
    }

    private fun press(key: FordSyncButton) {
        if (key != SCAN && key != VOLUME_UP && key != VOLUME_DOWN) {
            scanJob?.cancel()
            scanJob = null
        }
        when (key) {
            AM_FM -> select(when (source) {
                Source.FM1 -> Source.FM2
                Source.FM2 -> Source.AM
                else -> Source.FM1
            })
            AUX -> select(Source.SYNC)
            SIRIUS -> select(Source.SIRIUS)
            POWER -> select(if (source == Source.OFF) resumeSource else Source.OFF)
            in repeatKeys -> {
                step(key)
                repeats[key] = scope.launch {
                    delay(550)
                    while (isActive) {
                        synchronized(this@RadioSimulator) {
                            if (!isActive || key !in pressed) return@launch
                            step(key)
                            emitDisplay()
                        }
                        delay(180)
                    }
                }
            }
            SCAN -> if (source in stations) {
                if (scanJob != null) {
                    scanJob?.cancel()
                    scanJob = null
                } else {
                    step(SEEK_UP)
                    scanJob = scope.launch {
                        while (isActive) {
                            delay(3_000)
                            synchronized(this@RadioSimulator) {
                                if (!isActive) return@launch
                                step(SEEK_UP)
                                emitDisplay()
                            }
                        }
                    }
                }
            }
            DIRECT -> if (source in stations) direct = if (direct == null) "" else null
            OK -> {
                direct?.toIntOrNull()?.takeIf { it in dial() }?.let { frequency[source] = it }
                direct = null
                info = null
            }
            TEXT -> info = if (info == null) "Phoenix Radio • On air" else null
            else -> if (key.digit == null) info = key.name
        }
    }

    private fun number(digit: Int, store: Boolean) {
        val bank = presets[source] ?: return
        if (direct != null) {
            direct = (direct.orEmpty() + digit).take(4)
        } else if (digit in 1..6) {
            if (store) {
                bank[digit - 1] = frequency.getValue(source)
                info = "Preset $digit saved"
            } else {
                frequency[source] = bank[digit - 1]
                info = null
            }
        }
    }

    private fun dial() = if (source == Source.AM) 530..1710 step 10 else 879..1079 step 2

    private fun step(key: FordSyncButton) {
        val up = key == SEEK_UP || key == TUNE_UP || key == VOLUME_UP
        val delta = if (up) 1 else -1
        if (key == VOLUME_UP || key == VOLUME_DOWN) {
            volume = (volume + delta).coerceIn(0, 30)
            return
        }
        direct = null
        info = null
        when (source) {
            Source.SIRIUS -> channel = (channel + delta).coerceIn(1, 999)
            else -> {
                val current = frequency[source] ?: return
                val choices = if (key == SEEK_DOWN || key == SEEK_UP) stations.getValue(source) else dial().toList()
                frequency[source] = if (up) choices.firstOrNull { it > current } ?: choices.first()
                else choices.lastOrNull { it < current } ?: choices.last()
            }
        }
    }

    private fun emitDisplay() {
        if (profile != FordF150Profile) return
        fun emit(update: ModuleUpdate) {
            if (last.put(update.code, update) != update) publish(update)
        }
        fun line(code: Int, value: String) = emit(ModuleUpdate(Modules.CANBUS, code, strings = arrayOf(value)))
        fun value(code: Int, number: Int) = emit(ModuleUpdate(Modules.CANBUS, code, intArrayOf(number)))
        val tuned = frequency[source]
        val fm = source == Source.FM1 || source == Source.FM2
        val display = when (source) {
            Source.FM1, Source.FM2 -> frequency.getValue(source).let { "${it / 10}.${it % 10}" }
            Source.AM -> tuned.toString()
            Source.SYNC -> "AUX"
            Source.SIRIUS -> "Channel $channel"
            Source.OFF -> ""
        }
        val metadata = when {
            source == Source.OFF -> ""
            direct != null -> "DIRECT  ${direct.orEmpty()}  •  OK to tune"
            scanJob != null -> "Scanning • Press SCAN to stop"
            else -> info ?: when {
                tuned == null || tuned !in stations.getValue(source) -> ""
                fm -> "Phoenix FM $display • Desert Drive"
                else -> "Valley News $display"
            }
        }
        line(FordF150Profile.SOURCE_NAME, source.name)
        line(FordF150Profile.DISPLAY_TEXT, display)
        line(RadioReducer.INFO, metadata)
        value(FordF150Profile.VOLUME, volume)
        for (flag in RadioIndicator.entries) {
            val lit = when (flag) {
                RadioIndicator.STEREO, RadioIndicator.RDS -> fm && metadata.isNotEmpty()
                RadioIndicator.TEXT -> metadata.isNotEmpty()
                RadioIndicator.CATEGORY -> source == Source.SIRIUS
                else -> false
            }
            value(flag.code, if (lit) 1 else 0)
        }
    }

    private companion object {
        val repeatKeys = setOf(SEEK_DOWN, SEEK_UP, TUNE_DOWN, TUNE_UP, VOLUME_DOWN, VOLUME_UP)
    }
}
