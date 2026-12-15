package com.phoenix.launcher.ui

import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.phoenix.launcher.host.ProjectionCommand
import com.phoenix.launcher.mode.LauncherMode
import com.phoenix.launcher.vehicle.DashboardState
import com.phoenix.launcher.vehicle.elapsedLabel
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixTheme
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun Dashboard(
    state: DashboardState,
    tripStart: Long?,
    projecting: Boolean,
    mode: LauncherMode?,
    onSelect: (LauncherMode) -> Unit,
    onMedia: (ProjectionCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = PhoenixTheme.palette
    val showProjection = state.showProjection(projecting)
    val selected = when {
        state.band != null -> LauncherMode.RADIO
        showProjection -> LauncherMode.AA
        state.source.isEmpty() || mode == LauncherMode.PHONE -> mode
        else -> null
    }
    Column(
        modifier.fillMaxWidth().grille(palette.outline).padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Instruments(state, tripStart, Modifier.weight(1f))
        NowPlaying(state, showProjection, onMedia, Modifier.weight(2.15f))
        ModeSwitcher(selected, onSelect, Modifier.height(144.dp))
    }
}

@Composable
private fun Instruments(state: DashboardState, tripStart: Long?, modifier: Modifier) {
    val owner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                delay(1_000)
            }
        }
    }
    val palette = PhoenixTheme.palette
    // Read the tick here so the wall clock and date refresh along with the trip duration.
    val tripText = elapsedLabel(tripStart, now)
    val wallTime = LocalDateTime.now()
    val use24 = DateFormat.is24HourFormat(LocalContext.current)
    val time = remember(use24) { DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm") }
    val period = remember { DateTimeFormatter.ofPattern("a") }
    val date = remember { DateTimeFormatter.ofPattern("EEE, MMM d") }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Instrument(date.format(wallTime).uppercase(), Modifier.weight(1.4f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(time.format(wallTime), fontFamily = DisplayFont, fontSize = 56.sp, maxLines = 1)
                if (!use24) {
                    Text(
                        period.format(wallTime), color = palette.silver, fontFamily = DisplayFont,
                        fontSize = 18.sp, modifier = Modifier.padding(start = 6.dp, top = 22.dp),
                    )
                }
            }
        }
        Divider()
        Instrument("OUTSIDE", Modifier.weight(1f)) {
            Text(
                state.outsideF?.let { "$it°F" } ?: "––",
                fontFamily = DisplayFont, fontSize = 39.sp, color = palette.silver, maxLines = 1,
            )
        }
        Divider()
        Instrument("TRIP TIME", Modifier.weight(1.25f)) {
            Text(tripText, fontFamily = DisplayFont, fontSize = 33.sp, color = palette.silver, maxLines = 1)
        }
        state.headingDegrees?.let { degrees ->
            Divider()
            Instrument("HEADING", Modifier.weight(0.85f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompassNeedle(degrees)
                    Text(state.heading.orEmpty(), fontFamily = DisplayFont, fontSize = 27.sp, color = palette.silver)
                }
            }
        }
    }
}

@Composable
private fun Instrument(label: String, modifier: Modifier, value: @Composable () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(74.dp), contentAlignment = Alignment.Center) { value() }
        Text(
            label, color = PhoenixTheme.palette.textMuted, fontFamily = DisplayFont,
            fontSize = 15.sp, letterSpacing = 1.5.sp, maxLines = 1,
        )
    }
}

@Composable
private fun Divider() {
    Spacer(Modifier.size(1.dp, 76.dp).background(PhoenixTheme.palette.outline))
}

@Composable
private fun CompassNeedle(degrees: Int) {
    val palette = PhoenixTheme.palette
    Canvas(Modifier.size(34.dp).rotate(degrees.toFloat())) {
        val north = Path().apply {
            moveTo(center.x, 0f)
            lineTo(center.x + 6.dp.toPx(), center.y)
            lineTo(center.x - 6.dp.toPx(), center.y)
            close()
        }
        drawPath(north, palette.badgeRed)
        rotate(180f) { drawPath(north, palette.silver) }
        drawCircle(palette.background, 2.dp.toPx())
    }
}
