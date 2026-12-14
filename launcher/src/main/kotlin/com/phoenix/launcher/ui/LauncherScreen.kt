package com.phoenix.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.phoenix.fytipc.ConnectionState
import com.phoenix.launcher.audio.AudioPathState
import com.phoenix.launcher.mode.LauncherMode
import com.phoenix.uitheme.PhoenixTheme

@Composable
fun LauncherScreen(
    panel: LauncherMode?,
    audioPath: AudioPathState,
    connection: ConnectionState,
    onSelectMode: (LauncherMode) -> Unit,
    onHome: () -> Unit,
    home: @Composable (Modifier) -> Unit,
    settings: @Composable () -> Unit,
) {
    val palette = PhoenixTheme.palette
    BackHandler(enabled = panel != null, onBack = onHome)
    Column(
        Modifier.fillMaxSize().background(palette.background).padding(bottom = LauncherLayout.HvacBarInset),
    ) {
        Column(
            Modifier.fillMaxWidth().background(palette.headerBand)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (panel == null) {
                HennesseyBadge()
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    GraphiteButton(onHome, Modifier.width(148.dp).height(68.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                            Text("HOME", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Text(panel.label, style = MaterialTheme.typography.headlineMedium)
                }
            }
            launcherWarning(connection, audioPath)?.let { warning ->
                Text(
                    warning, style = MaterialTheme.typography.bodyMedium, color = palette.warning,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        when (panel) {
            null -> home(Modifier.weight(1f))
            LauncherMode.SETTINGS -> Box(Modifier.weight(1f).padding(horizontal = 24.dp)) { settings() }
            else -> UnavailableDestination(panel, onSelectMode)
        }
    }
}

/** Normal startup transitions and healthy states belong in Diagnostics, not on the driving screen. */
internal fun launcherWarning(connection: ConnectionState, audio: AudioPathState): String? = when {
    connection == ConnectionState.UNAVAILABLE -> "Vehicle service unavailable. Climate and radio controls are offline."
    connection == ConnectionState.DISCONNECTED -> "Vehicle disconnected. Reconnecting…"
    audio == AudioPathState.FAILED -> "Audio startup timed out. Playback may be silent."
    else -> null
}

@Composable
private fun UnavailableDestination(mode: LauncherMode, onSelect: (LauncherMode) -> Unit) {
    val message = when (mode) {
        LauncherMode.AA -> "Android Auto couldn’t open. Check the receiver app and connection in Settings."
        LauncherMode.PHONE -> "The factory phone app couldn’t open. You can also make calls through Android Auto."
        LauncherMode.RADIO -> "The selected vehicle profile has no factory radio controls. Check the profile in Settings."
        LauncherMode.SETTINGS -> return
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        BigButton("Try again", { onSelect(mode) }, Modifier.fillMaxWidth())
        val alternative = if (mode == LauncherMode.PHONE) LauncherMode.AA else LauncherMode.SETTINGS
        BigButton(alternative.label, { onSelect(alternative) }, Modifier.fillMaxWidth())
    }
}
