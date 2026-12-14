package com.phoenix.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoenix.launcher.mode.LauncherMode
import com.phoenix.uitheme.DisplayFont

/** Keep all four shortcuts within reach, just above the climate strip. */
@Composable
fun ModeSwitcher(selected: LauncherMode?, onSelect: (LauncherMode) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LauncherMode.entries.forEach { mode ->
            GraphiteButton(
                onClick = { onSelect(mode) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                active = mode == selected && mode != LauncherMode.SETTINGS,
            ) {
                val icon = when (mode) {
                    LauncherMode.AA -> Icons.Filled.Navigation
                    LauncherMode.RADIO -> Icons.Filled.Radio
                    LauncherMode.PHONE -> Icons.Filled.Phone
                    LauncherMode.SETTINGS -> Icons.Filled.Settings
                }
                Column(
                    Modifier.padding(bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(52.dp))
                    Text(mode.label.uppercase(), fontFamily = DisplayFont, fontSize = 17.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Draw one cached grille mesh in the gutters; fade it out where it meets the climate strip. */
internal fun Modifier.grille(color: Color) = drawWithCache {
    val radius = 10.dp.toPx()
    val halfHeight = radius * 0.866f
    val mesh = Path()
    var x = 0f
    var column = 0
    while (x < size.width + radius) {
        var y = if (column % 2 == 0) 0f else -halfHeight
        while (y < size.height + halfHeight) {
            // Three shared edges per cell, avoiding double strokes.
            mesh.moveTo(x - radius, y)
            mesh.lineTo(x - radius / 2, y - halfHeight)
            mesh.lineTo(x + radius / 2, y - halfHeight)
            mesh.lineTo(x + radius, y)
            y += halfHeight * 2
        }
        x += 1.5f * radius
        column++
    }
    val ink = Brush.verticalGradient(
        0f to Color.Transparent,
        0.1f to color.copy(alpha = 0.24f),
        0.5f to color.copy(alpha = 0.32f),
        1f to Color.Transparent,
    )
    val stroke = Stroke(1.dp.toPx())
    onDrawBehind { drawPath(mesh, ink, style = stroke) }
}
