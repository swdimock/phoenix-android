package com.phoenix.fytipc.steer

import com.phoenix.fytipc.mcu.McuFrame

/**
 * Steering-wheel keys from raw MCU frame 0x20 on this F-150.
 *
 * The frame payload is `[key, pressed]`. Pressed is 1 on the press and 0 on the release.
 * Confirmed mapping: next track is key 3, previous track is key 4, MEDIA is key 7.
 */
object SteeringWheelKey {
    const val FRAME_ID = 0x20
    const val NEXT = 3
    const val PREVIOUS = 4
    const val MEDIA = 7

    /** Android Auto command for a press of [key], or null when that key is not a media control. */
    fun mediaCommand(key: Int): String? = when (key) {
        NEXT -> "next"
        PREVIOUS -> "previous"
        MEDIA -> "playpause"
        else -> null
    }

    /**
     * The pressed key from a CANBUS 1019 frame, or null when the frame is not a key press.
     * Releases and malformed frames return null.
     */
    fun pressedKey(ints: IntArray?): Int? {
        val frame = McuFrame.fromInts(ints) ?: return null
        if (frame.id != FRAME_ID) return null
        val key = frame.u8(0) ?: return null
        val pressed = frame.u8(1) ?: return null
        if (pressed != 1) return null
        return key
    }
}
