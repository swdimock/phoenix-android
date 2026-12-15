package com.phoenix.launcher.doom

import android.content.ActivityNotFoundException
import android.content.Context
import android.hardware.input.InputManager
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phoenix.doom.DoomKey
import com.phoenix.launcher.ui.GraphiteButton
import com.phoenix.launcher.ui.Slash
import com.phoenix.launcher.ui.grille
import com.phoenix.uitheme.DisplayFont
import com.phoenix.uitheme.PhoenixShapes
import com.phoenix.uitheme.PhoenixTheme

@Composable
fun DoomPane(modifier: Modifier = Modifier) {
    val session = viewModel<DoomSession>()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) session.refresh(uri)
    }
    var restart by remember { mutableStateOf(false) }
    DisposableEffect(session) {
        session.refresh()
        // Returning to the panel always requires a tap, even with a live paused service.
        onDispose { session.showLibrary() }
    }
    LifecycleResumeEffect(session) {
        session.foreground(true)
        onPauseOrDispose { session.foreground(false) }
    }

    Box(
        modifier.fillMaxSize().grille(PhoenixTheme.palette.outline)
            .padding(if (session.playing) 0.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            session.playing -> Game(session, onRestart = {
                session.showLibrary()
                restart = true
            })
            restart && session.current != null -> Column(
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Restart the game? Unsaved progress will be lost.", textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Action("CANCEL", Modifier.weight(1f).height(76.dp)) {
                        restart = false
                        session.play()
                    }
                    Action("RESTART", Modifier.weight(1f).height(76.dp)) {
                        restart = false
                        session.play(restart = true)
                    }
                }
            }
            else -> Library(session) {
                try {
                    picker.launch(arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    session.error = "No document picker installed. Copy a trusted IWAD to the app’s doom folder."
                }
            }
        }
    }
}

@Composable
private fun Library(session: DoomSession, onImport: () -> Unit) {
    val palette = PhoenixTheme.palette
    val switching = session.current != null && session.selected != session.current
    val list = rememberLazyListState()
    LaunchedEffect(session.wads) {
        val index = session.wads.indexOfFirst { it == session.selected }
        if (index >= 0) list.scrollToItem(index)
    }
    Column(
        Modifier.widthIn(max = 760.dp).fillMaxSize().background(palette.surface, PhoenixShapes.Large)
            .border(1.dp, palette.outline, PhoenixShapes.Large).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(12.dp, 26.dp).background(palette.accent, Slash))
            Text("GAME LIBRARY", fontFamily = DisplayFont, letterSpacing = 2.sp, fontSize = 22.sp)
        }
        Text(
            "Parked use only. Never play while driving.",
            color = palette.warning, fontFamily = DisplayFont, fontSize = 20.sp,
        )
        if (session.loading) Text("Reading game files…", color = palette.silver)
        session.error?.let { Text(it, color = palette.error, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(session.wads, key = { it.file.path }) { wad ->
                GraphiteButton(
                    onClick = { session.selected = wad },
                    modifier = Modifier.fillMaxWidth().height(76.dp),
                    active = session.selected == wad, enabled = !session.loading,
                ) {
                    Text(
                        if (session.current == wad) "PAUSED   /   ${wad.title}" else wad.title,
                        Modifier.padding(horizontal = 14.dp), fontSize = 20.sp, fontFamily = DisplayFont,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            item {
                Text(
                    "Import only trusted, complete IWADs (up to 128 MiB). Add-on PWADs are not supported.",
                    color = palette.silver, fontSize = 16.sp, lineHeight = 22.sp,
                )
            }
            item {
                Text(
                    "Use MENU to start, save or load. Select with USE or FIRE. " +
                        "Keyboard: WASD and arrows to move, Enter or Ctrl to fire, Space to use. " +
                        "Gamepad: sticks, A, X, Start.",
                    color = palette.textMuted, fontSize = 16.sp, lineHeight = 22.sp,
                )
            }
        }
        if (switching) Text("Switching games discards unsaved progress.", color = palette.warning, fontSize = 17.sp)
        Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action("REFRESH", Modifier.weight(1f).fillMaxHeight(), enabled = !session.loading) { session.refresh() }
            Action("IMPORT WAD", Modifier.weight(1.25f).fillMaxHeight(), enabled = !session.loading, onClick = onImport)
            Action(
                when {
                    switching -> "SWITCH & PLAY"
                    session.current != null -> "RESUME"
                    else -> "PLAY"
                },
                Modifier.weight(1.5f).fillMaxHeight(), active = true,
                enabled = !session.loading && session.selected != null,
            ) { session.play() }
        }
    }
}

@Composable
private fun Game(session: DoomSession, onRestart: () -> Unit) {
    val palette = PhoenixTheme.palette
    BoxWithConstraints(Modifier.fillMaxSize().onPreviewKeyEvent { session.input.key(it.nativeKeyEvent) }) {
        val gap = 6.dp
        val toolbar = (maxHeight * 0.07f).coerceIn(52.dp, 72.dp)
        // Prefer edge-to-edge 4:3. For shorter panels reserve two 48dp touch rows;
        // the native renderer centers the image without cropping or stretching it.
        val available = maxHeight - toolbar - gap * 3
        val controller = (available - maxWidth * 0.75f).coerceIn(48.dp * 2 + gap, 260.dp)
        val controls = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
        Column(Modifier.fillMaxSize().padding(bottom = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(controls.height(toolbar), horizontalArrangement = Arrangement.spacedBy(gap)) {
                GraphiteButton(session::showLibrary, Modifier.weight(1.7f).fillMaxHeight()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("WAD  /  PAUSE", fontFamily = DisplayFont, fontSize = 16.sp, lineHeight = 20.sp)
                        Text(
                            session.current?.title.orEmpty(), Modifier.padding(horizontal = 8.dp),
                            fontSize = 14.sp, lineHeight = 18.sp, color = palette.silver,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Action("MENU", Modifier.weight(1f).fillMaxHeight()) { session.input.tap(DoomKey.MENU) }
                Action("MAP", Modifier.weight(1f).fillMaxHeight()) { session.input.tap(DoomKey.MAP) }
                Action(
                    if (session.muted) "UNMUTE" else "MUTE", Modifier.weight(1.2f).fillMaxHeight(),
                    active = session.muted, onClick = session::toggleMute,
                )
                Action("RESTART", Modifier.weight(1.2f).fillMaxHeight(), onClick = onRestart)
            }
            AndroidView(
                factory = { context -> GameSurface(context, session).also(session.engine::attach) },
                modifier = Modifier.fillMaxWidth().weight(1f).background(palette.background),
                onRelease = { session.engine.detach() },
                update = {},
            )
            DoomController(session, controls.height(controller))
        }
    }
}

/** Android routes joystick motion to the focused View. Keep it focused even in touch mode. */
private class GameSurface(context: Context, private val session: DoomSession) :
    SurfaceView(context), InputManager.InputDeviceListener {
    private val devices = context.getSystemService(InputManager::class.java)

    init {
        isFocusableInTouchMode = true
        setOnKeyListener { _, _, event -> session.input.key(event) }
        setOnGenericMotionListener { _, event -> session.input.motion(event) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        devices?.registerInputDeviceListener(this, null)
        post { if (isAttachedToWindow) requestFocus() }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) requestFocus() else session.clearInput()
    }

    override fun onDetachedFromWindow() {
        devices?.unregisterInputDeviceListener(this)
        session.clearInput()
        super.onDetachedFromWindow()
    }

    override fun onInputDeviceRemoved(deviceId: Int) = session.input.disconnect(deviceId)
    override fun onInputDeviceAdded(deviceId: Int) = Unit
    override fun onInputDeviceChanged(deviceId: Int) = Unit
}

@Composable
internal fun Action(
    label: String,
    modifier: Modifier,
    active: Boolean? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    GraphiteButton(onClick, modifier, active = active, enabled = enabled) {
        Text(
            label, fontFamily = DisplayFont, fontSize = 16.sp, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
