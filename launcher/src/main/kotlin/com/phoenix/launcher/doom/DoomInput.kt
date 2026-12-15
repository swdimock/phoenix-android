package com.phoenix.launcher.doom

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.phoenix.doom.DoomKey

/** Main thread. A logical key stays down until the last finger, axis or physical key lets go. */
internal class DoomInput(private val send: (Int, Boolean) -> Unit) {
    private data class Hardware(val device: Int, val control: Int)

    // One touch target per DoomKey. Hardware uses positive key codes and negative axis IDs.
    private val held = mutableMapOf<Any, Int>()

    private fun update(source: Any, code: Int?) {
        val previous = held[source]
        if (previous == code) return
        held.remove(source)
        if (previous != null && previous !in held.values) send(previous, false)
        if (code != null) {
            if (code !in held.values) send(code, true)
            held[source] = code
        }
    }

    fun touch(key: DoomKey, down: Boolean) = update(key, key.code.takeIf { down })

    fun tap(key: DoomKey) {
        if (key.code !in held.values) {
            send(key.code, true)
            send(key.code, false)
        }
    }

    fun key(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        return key(
            event.deviceId, event.keyCode, event.action == KeyEvent.ACTION_DOWN,
            event.unicodeChar, event.repeatCount,
        )
    }

    fun key(device: Int, key: Int, down: Boolean, char: Int = 0, repeat: Int = 0): Boolean {
        val source = Hardware(device, key)
        // A modifier may have been released since key-down, changing the printable character.
        val code = held[source] ?: binding(key)?.code ?: char.takeIf { it in 32..126 } ?: return false
        if (!down || repeat == 0) update(source, code.takeIf { down })
        return true
    }

    fun motion(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_CLASS_JOYSTICK)) return false
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            disconnect(event.deviceId)
            return true
        }
        if (event.actionMasked != MotionEvent.ACTION_MOVE) return false
        for (axis in axes) axis(event.deviceId, axis, event.getAxisValue(axis))
        return true
    }

    fun axis(device: Int, axis: Int, value: Float) {
        val source = Hardware(device, -1 - axis)
        // Separate press and release thresholds avoid rapid repeats near the dead zone.
        val threshold = if (source in held) 0.3f else 0.5f
        val key = when {
            value < -threshold -> when (axis) {
                MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_Y -> DoomKey.UP
                MotionEvent.AXIS_X -> DoomKey.STRAFE_LEFT
                MotionEvent.AXIS_Z, MotionEvent.AXIS_RX, MotionEvent.AXIS_HAT_X -> DoomKey.LEFT
                else -> null
            }
            value > threshold -> when (axis) {
                MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_Y -> DoomKey.DOWN
                MotionEvent.AXIS_X -> DoomKey.STRAFE_RIGHT
                MotionEvent.AXIS_Z, MotionEvent.AXIS_RX, MotionEvent.AXIS_HAT_X -> DoomKey.RIGHT
                MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE -> DoomKey.RUN
                MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS -> DoomKey.FIRE
                else -> null
            }
            else -> null
        }
        update(source, key?.code)
    }

    fun disconnect(device: Int) {
        held.keys.filterIsInstance<Hardware>().filter { it.device == device }.forEach { update(it, null) }
    }

    fun clear() {
        held.values.toSet().forEach { send(it, false) }
        held.clear()
    }

    private companion object {
        val axes = intArrayOf(
            MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RX,
            MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y, MotionEvent.AXIS_LTRIGGER,
            MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS,
        )

        fun binding(key: Int): DoomKey? = when (key) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> DoomKey.UP
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> DoomKey.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> DoomKey.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> DoomKey.RIGHT
            KeyEvent.KEYCODE_A -> DoomKey.STRAFE_LEFT
            KeyEvent.KEYCODE_D -> DoomKey.STRAFE_RIGHT
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_X -> DoomKey.FIRE
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_BUTTON_A -> DoomKey.USE
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_BUTTON_L2 -> DoomKey.RUN
            KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.KEYCODE_BUTTON_L1 -> DoomKey.PREV_WEAPON
            KeyEvent.KEYCODE_RIGHT_BRACKET, KeyEvent.KEYCODE_BUTTON_R1 -> DoomKey.NEXT_WEAPON
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_B -> DoomKey.MENU
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_Y -> DoomKey.MAP
            KeyEvent.KEYCODE_DPAD_CENTER -> DoomKey.ENTER
            KeyEvent.KEYCODE_DEL -> DoomKey.BACKSPACE
            KeyEvent.KEYCODE_Y -> DoomKey.YES
            KeyEvent.KEYCODE_N -> DoomKey.NO
            KeyEvent.KEYCODE_F2 -> DoomKey.SAVE
            KeyEvent.KEYCODE_F3 -> DoomKey.LOAD
            else -> null // In particular, leave Android Back, media and volume keys alone.
        }
    }
}
