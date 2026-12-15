package com.phoenix.launcher.doom

import android.view.KeyEvent
import android.view.MotionEvent
import com.google.common.truth.Truth.assertThat
import com.phoenix.doom.DoomKey
import org.junit.Test

class DoomInputTest {
    private val events = mutableListOf<Pair<Int, Boolean>>()
    private val input = DoomInput { code, down -> events.add(code to down) }

    @Test fun independentHoldsAndTapsDoNotInterruptEachOther() {
        input.touch(DoomKey.UP, true)
        input.touch(DoomKey.STRAFE_LEFT, true)
        input.touch(DoomKey.FIRE, true)
        input.tap(DoomKey.FIRE)
        input.tap(DoomKey.MAP)
        input.touch(DoomKey.UP, false)
        input.touch(DoomKey.FIRE, false)
        input.touch(DoomKey.STRAFE_LEFT, false)
        assertThat(events).containsExactly(
            DoomKey.UP.code to true, DoomKey.STRAFE_LEFT.code to true, DoomKey.FIRE.code to true,
            DoomKey.MAP.code to true, DoomKey.MAP.code to false,
            DoomKey.UP.code to false, DoomKey.FIRE.code to false, DoomKey.STRAFE_LEFT.code to false,
        ).inOrder()
    }

    @Test fun overlappingTouchKeyboardAndPadReleaseOnlyAfterTheLastSource() {
        input.touch(DoomKey.UP, true)
        input.key(1, KeyEvent.KEYCODE_W, true)
        input.key(1, KeyEvent.KEYCODE_W, true, repeat = 1)
        input.axis(2, MotionEvent.AXIS_Y, -0.8f)
        input.touch(DoomKey.UP, false)
        input.key(1, KeyEvent.KEYCODE_W, false)
        assertThat(events).containsExactly(DoomKey.UP.code to true)
        input.disconnect(2)
        assertThat(events.last()).isEqualTo(DoomKey.UP.code to false)
    }

    @Test fun joystickHysteresisAndImmediateDirectionChange() {
        for (value in listOf(0.45f, 0.55f, 0.4f, 0.65f, -0.75f, -0.2f)) {
            input.axis(7, MotionEvent.AXIS_Z, value)
        }
        assertThat(events).containsExactly(
            DoomKey.RIGHT.code to true, DoomKey.RIGHT.code to false,
            DoomKey.LEFT.code to true, DoomKey.LEFT.code to false,
        ).inOrder()
    }

    @Test fun disconnectReleasesOnlyThatDeviceIncludingTriggerAliases() {
        input.key(1, KeyEvent.KEYCODE_BUTTON_A, true)
        input.key(2, KeyEvent.KEYCODE_BUTTON_R2, true)
        input.axis(2, MotionEvent.AXIS_RTRIGGER, 1f)
        input.axis(2, MotionEvent.AXIS_GAS, 1f)
        input.key(2, KeyEvent.KEYCODE_BUTTON_R2, false)
        input.disconnect(2)
        assertThat(events).containsExactly(
            DoomKey.USE.code to true, DoomKey.FIRE.code to true, DoomKey.FIRE.code to false,
        ).inOrder()
        input.disconnect(1)
        assertThat(events.last()).isEqualTo(DoomKey.USE.code to false)
    }

    @Test fun clearingIsIdempotentAndStaleRepeatsCannotRestartHolds() {
        input.touch(DoomKey.RUN, true)
        input.key(1, KeyEvent.KEYCODE_SHIFT_LEFT, true)
        input.key(1, KeyEvent.KEYCODE_DPAD_LEFT, true)
        input.clear()
        input.clear()
        input.touch(DoomKey.RUN, false)
        input.key(1, KeyEvent.KEYCODE_DPAD_LEFT, true, repeat = 4)
        input.key(1, KeyEvent.KEYCODE_DPAD_LEFT, false)
        assertThat(events).containsExactly(
            DoomKey.RUN.code to true, DoomKey.LEFT.code to true,
            DoomKey.RUN.code to false, DoomKey.LEFT.code to false,
        ).inOrder()
    }

    @Test fun printableKeyReleaseUsesOriginalCharacterAndSystemKeysPassThrough() {
        assertThat(input.key(1, KeyEvent.KEYCODE_2, true, '@'.code)).isTrue()
        assertThat(input.key(1, KeyEvent.KEYCODE_2, false, '2'.code)).isTrue()
        assertThat(input.key(1, KeyEvent.KEYCODE_BACK, true)).isFalse()
        assertThat(input.key(1, KeyEvent.KEYCODE_VOLUME_DOWN, true)).isFalse()
        assertThat(input.key(1, KeyEvent.KEYCODE_MEDIA_PLAY, true)).isFalse()
        assertThat(events).containsExactly('@'.code to true, '@'.code to false).inOrder()
    }

    @Test fun keyboardAndGamepadCanNavigateMenusWithoutCapturingAndroidBack() {
        for ((key, action) in listOf(
            KeyEvent.KEYCODE_ESCAPE to DoomKey.MENU,
            KeyEvent.KEYCODE_BUTTON_START to DoomKey.MENU,
            KeyEvent.KEYCODE_BUTTON_B to DoomKey.MENU,
            KeyEvent.KEYCODE_TAB to DoomKey.MAP,
            KeyEvent.KEYCODE_BUTTON_SELECT to DoomKey.MAP,
            KeyEvent.KEYCODE_ENTER to DoomKey.FIRE,
            KeyEvent.KEYCODE_NUMPAD_ENTER to DoomKey.FIRE,
            KeyEvent.KEYCODE_CTRL_LEFT to DoomKey.FIRE,
            KeyEvent.KEYCODE_CTRL_RIGHT to DoomKey.FIRE,
            KeyEvent.KEYCODE_DPAD_CENTER to DoomKey.ENTER,
            KeyEvent.KEYCODE_BUTTON_A to DoomKey.USE,
            KeyEvent.KEYCODE_F2 to DoomKey.SAVE,
            KeyEvent.KEYCODE_F3 to DoomKey.LOAD,
        )) {
            assertThat(input.key(1, key, true)).isTrue()
            assertThat(input.key(1, key, false)).isTrue()
            assertThat(events).containsExactly(action.code to true, action.code to false).inOrder()
            events.clear()
        }
        assertThat(input.key(1, KeyEvent.KEYCODE_BACK, true)).isFalse()
    }
}
