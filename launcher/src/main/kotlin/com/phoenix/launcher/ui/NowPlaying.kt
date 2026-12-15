package com.phoenix.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoenix.launcher.host.ProjectionCommand
import com.phoenix.launcher.vehicle.DashboardState
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixShapes
import com.phoenix.uitheme.PhoenixTheme

@Composable
internal fun NowPlaying(
    state: DashboardState,
    projecting: Boolean,
    onMedia: (ProjectionCommand) -> Unit,
    modifier: Modifier,
) {
    val palette = PhoenixTheme.palette
    val face = Brush.verticalGradient(listOf(palette.surfaceHigh, palette.surface, palette.backgroundRaised))
    Column(
        modifier.fillMaxWidth().background(face, PhoenixShapes.Large)
            .border(1.dp, palette.outline, PhoenixShapes.Large).padding(horizontal = 30.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp, 25.dp).background(palette.accent, Slash))
            Text(
                if (state.band != null || projecting) "NOW PLAYING" else "AUDIO SOURCE",
                fontFamily = DisplayFont, fontSize = 19.sp, letterSpacing = 2.sp, color = palette.silver,
                modifier = Modifier.padding(start = 12.dp),
            )
            Spacer(Modifier.weight(1f))
            state.volume?.let { volume ->
                Icon(
                    if (volume == 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Volume", tint = palette.silver, modifier = Modifier.size(28.dp),
                )
                Text(
                    if (volume == 0) "Muted" else volume.toString(),
                    fontFamily = DisplayFont, fontSize = 23.sp, modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
        val frequency = state.frequency
        if (frequency != null) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    state.source, fontFamily = DisplayFont, fontSize = 23.sp, color = palette.onAccent,
                    modifier = Modifier.background(palette.accent, PhoenixShapes.Chip).padding(12.dp, 5.dp),
                )
                Text(state.display, fontFamily = DisplayFont, fontSize = 94.sp, maxLines = 1)
                Text(if (state.band == "FM") "MHz" else "kHz", fontFamily = DisplayFont, fontSize = 24.sp, color = palette.silver)
            }
            TunerScale(frequency.toFloat(), fm = state.band == "FM")
        } else {
            SourceReadout(state, projecting, Modifier.weight(1f))
            if (projecting) PlaybackKeys(onMedia)
        }
    }
}

/** A read-only analog dial: the factory tuner owns station changes. */
@Composable
internal fun TunerScale(frequency: Float, fm: Boolean, compact: Boolean = false) {
    val palette = PhoenixTheme.palette
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontFamily = DisplayFont, fontSize = 16.sp, color = palette.textMuted)
    Canvas(Modifier.fillMaxWidth().height(if (compact) 74.dp else 94.dp)) {
        val low = if (fm) 87.5f else 500f
        val high = if (fm) 108.5f else 1750f
        fun x(value: Float) = (value - low) / (high - low) * size.width
        val base = (if (compact) 42.dp else 56.dp).toPx()
        val step = if (fm) 0.2f else 10f
        val first = if (fm) 88 else 500
        val count = if (fm) 100 else 125
        drawLine(palette.outline, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        for (i in 0..count) {
            val value = first + i * step
            val major = i % 10 == 0
            val height = when {
                major -> 34.dp
                i % 5 == 0 -> 24.dp
                else -> 13.dp
            }
            val pos = x(value)
            drawLine(
                if (major) palette.silver else palette.outlineStrong,
                Offset(pos, base - height.toPx()), Offset(pos, base), if (major) 3.dp.toPx() else 2.dp.toPx(),
            )
            if (major && (fm || i % 20 == 0)) {
                val label = measurer.measure(value.toInt().toString(), style)
                val left = (pos - label.size.width / 2f).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f))
                drawText(label, topLeft = Offset(left, base + (if (compact) 5.dp else 10.dp).toPx()))
            }
        }
        val pointer = x(frequency)
        drawLine(palette.badgeRed, Offset(pointer, 0f), Offset(pointer, base + 3.dp.toPx()), 4.dp.toPx())
        drawPath(Path().apply {
            moveTo(pointer - 9.dp.toPx(), 0f)
            lineTo(pointer + 9.dp.toPx(), 0f)
            lineTo(pointer, 12.dp.toPx())
            close()
        }, palette.badgeRed)
    }
}

@Composable
private fun SourceReadout(state: DashboardState, projecting: Boolean, modifier: Modifier) {
    val palette = PhoenixTheme.palette
    val off = state.source.equals("OFF", ignoreCase = true)
    val title = when {
        projecting -> "Android Auto"
        off -> "Audio off"
        state.source.isBlank() -> "No source reported"
        else -> state.source
    }
    val detail = when {
        projecting -> "Phone connected"
        off || state.source.isBlank() -> ""
        else -> state.display
    }
    Column(
        modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        Icon(
            when {
                projecting -> Icons.Filled.Navigation
                state.band != null -> Icons.Filled.Radio
                else -> Icons.Filled.MusicNote
            },
            contentDescription = null, tint = palette.accent, modifier = Modifier.size(54.dp),
        )
        Text(title, fontFamily = DisplayFont, fontSize = 40.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail.isNotBlank() && detail != title) {
            Text(detail, fontSize = 24.sp, color = palette.silver, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlaybackKeys(onMedia: (ProjectionCommand) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        GraphiteButton({ onMedia(ProjectionCommand.PREVIOUS) }, Modifier.size(108.dp, 76.dp)) {
            Icon(Icons.Filled.SkipPrevious, "Previous track", Modifier.size(36.dp))
        }
        GraphiteButton({ onMedia(ProjectionCommand.PLAY_PAUSE) }, Modifier.size(184.dp, 76.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(32.dp))
                Text("Play / Pause", fontFamily = DisplayFont, fontSize = 18.sp)
            }
        }
        GraphiteButton({ onMedia(ProjectionCommand.NEXT) }, Modifier.size(108.dp, 76.dp)) {
            Icon(Icons.Filled.SkipNext, "Next track", Modifier.size(36.dp))
        }
    }
}
