package com.phoenix.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.phoenix.uitheme.PhoenixShapes
import com.phoenix.uitheme.PhoenixTheme

/** Use the same dark switch face and lower-edge lamp on Home and in Settings. */
@Composable
internal fun GraphiteButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    enabled: Boolean = true,
    shape: Shape = PhoenixShapes.Medium,
    content: @Composable () -> Unit,
) {
    val palette = PhoenixTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val outline = when {
        pressed -> palette.accentPressed
        active == true -> palette.accent
        else -> palette.outline
    }
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { if (active != null) selected = active },
        shape = shape,
        color = Color.Transparent,
        contentColor = when {
            !enabled -> palette.textUnknown
            active == false -> palette.silver
            else -> palette.text
        },
        enabled = enabled,
        border = BorderStroke(1.dp, outline),
        interactionSource = interaction,
    ) {
        Box(
            Modifier.background(if (pressed) SolidColor(palette.outline) else palette.inactiveFillBrush),
            contentAlignment = Alignment.Center,
        ) {
            content()
            if (active != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 7.dp)
                        .size(40.dp, 4.dp)
                        .background(if (active || pressed) palette.accent else palette.background, CutCornerShape(2.dp)),
                )
            }
        }
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    GraphiteButton(onClick, modifier.heightIn(min = LauncherLayout.TouchTarget), enabled = enabled) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    }
}

@Composable
fun ChoiceButton(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GraphiteButton(onClick, modifier.heightIn(min = 76.dp), active = selected, shape = PhoenixShapes.Small) {
        Text(
            text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 14.dp),
        )
    }
}
