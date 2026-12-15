package com.phoenix.launcher.doom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoenix.doom.DoomKey
import com.phoenix.launcher.ui.GraphiteButton
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixTheme

@Composable
internal fun DoomController(session: DoomSession, modifier: Modifier) {
    val input = session.input
    val gap = Arrangement.spacedBy(6.dp)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = gap) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = gap) {
                val target = Modifier.weight(1f).fillMaxHeight()
                Hold(input, DoomKey.STRAFE_LEFT, "STRAFE L", target)
                Hold(input, DoomKey.UP, "Forward", target, 180f)
                Hold(input, DoomKey.STRAFE_RIGHT, "STRAFE R", target)
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = gap) {
                val target = Modifier.weight(1f).fillMaxHeight()
                Hold(input, DoomKey.LEFT, "Turn left", target, 90f)
                Hold(input, DoomKey.DOWN, "Backward", target, 0f)
                Hold(input, DoomKey.RIGHT, "Turn right", target, -90f)
            }
        }
        Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = gap) {
            Column(Modifier.weight(1.6f).fillMaxHeight(), verticalArrangement = gap) {
                val target = Modifier.weight(1f).fillMaxWidth()
                Row(target, horizontalArrangement = gap) {
                    val action = Modifier.weight(1f).fillMaxHeight()
                    Hold(input, DoomKey.USE, "USE", action)
                    Action("RUN", action, active = session.runLocked, onClick = session::toggleRun)
                }
                Row(target, horizontalArrangement = gap) {
                    val step = Modifier.weight(1f).fillMaxHeight()
                    Action("WEP −", step) { input.tap(DoomKey.PREV_WEAPON) }
                    Action("WEP +", step) { input.tap(DoomKey.NEXT_WEAPON) }
                }
            }
            Hold(input, DoomKey.FIRE, "FIRE", Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Hold(input: DoomInput, key: DoomKey, label: String, modifier: Modifier, angle: Float? = null) {
    var pressed by remember(input, key) { mutableStateOf(false) }
    GraphiteButton(
        // Accessibility activation still gets a discrete tap. Physical touches are consumed
        // before clickable, so lifting a held key never generates a second press.
        onClick = { input.tap(key) },
        active = pressed,
        modifier = modifier.pointerInput(input, key) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                        val down = changes.any {
                            it.pressed && it.position.x in 0f..size.width.toFloat() &&
                                it.position.y in 0f..size.height.toFloat()
                        }
                        changes.forEach { it.consume() }
                        if (pressed != down) {
                            pressed = down
                            input.touch(key, down)
                        }
                    }
                }
            } finally {
                if (pressed) input.touch(key, false)
                pressed = false
            }
        },
    ) {
        when {
            angle != null -> Icon(Icons.Filled.ArrowDropDown, label, Modifier.size(48.dp).rotate(angle))
            key == DoomKey.FIRE -> Text(
                label, fontFamily = DisplayFont, fontSize = 24.sp,
                color = if (pressed) PhoenixTheme.palette.text else PhoenixTheme.palette.accent,
            )
            else -> Text(label, fontFamily = DisplayFont, fontSize = 16.sp, maxLines = 1)
        }
    }
}
