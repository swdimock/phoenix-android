package com.phoenix.launcher.doom

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phoenix.doom.DoomEngine
import com.phoenix.doom.DoomKey
import com.phoenix.doom.DoomWad
import com.phoenix.doom.DoomWadCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Activity-scoped: leaving the panel keeps the paused service, never a View or Activity. */
internal class DoomSession(app: Application) : AndroidViewModel(app) {
    private val catalog = DoomWadCatalog(app)
    private var scan: Job? = null
    private val audio = app.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null
    private var foreground = false
    val engine = DoomEngine(app, ::gameExited)
    val input = DoomInput(engine::key)

    var wads by mutableStateOf(emptyList<DoomWad>())
        private set
    var selected by mutableStateOf<DoomWad?>(null)
    var current by mutableStateOf<DoomWad?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var playing by mutableStateOf(false)
        private set
    var muted by mutableStateOf(false)
        private set
    var runLocked by mutableStateOf(false)
        private set

    fun refresh(uri: Uri? = null) {
        // A restored document picker result may arrive during the initial library scan.
        val previous = scan
        if (previous?.isActive == true && uri == null) return
        scan = viewModelScope.launch {
            previous?.join()
            loading = true
            error = null
            try {
                val (imported, available) = withContext(Dispatchers.IO) {
                    uri?.let(catalog::importWad) to catalog.list()
                }
                wads = available
                selected = imported ?: available.firstOrNull { it == selected } ?: available.firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not read game files."
            } finally {
                loading = false
            }
        }
    }

    /** Only invoked by an explicit Play, Resume or Restart action. Never restore from saved state. */
    fun play(restart: Boolean = false) {
        val wad = selected ?: return
        if (!foreground || loading) return
        error = null
        playing = true
        val restarting = restart && current == wad
        current = wad
        if (restarting) engine.restart() else engine.start(wad)
        resumeIfPlaying()
    }

    fun foreground(visible: Boolean) {
        foreground = visible
        // Ignition wake or a dismissed call must not restart gameplay or reclaim audio.
        if (!visible) showLibrary()
    }

    private fun resumeIfPlaying() {
        if (!foreground || !playing) return
        if (!muted) requestFocus()
        engine.setMuted(muted)
        engine.resume()
    }

    fun showLibrary() {
        playing = false
        pause()
    }

    private fun gameExited(message: String) {
        current = null
        error = message
        showLibrary()
    }

    fun toggleRun() {
        runLocked = !runLocked
        input.touch(DoomKey.RUN, runLocked)
    }

    fun clearInput() {
        runLocked = false
        input.clear()
    }

    private fun pause() {
        clearInput()
        engine.pause()
        abandonFocus()
    }

    fun toggleMute() {
        if (!foreground || !playing) return
        if (muted) {
            requestFocus()
            engine.setMuted(muted)
        } else {
            mute()
        }
    }

    private fun mute() {
        muted = true
        engine.setMuted(true)
        abandonFocus()
    }

    private fun requestFocus() {
        if (focus != null) return
        lateinit var request: AudioFocusRequest
        request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { change ->
                // Even a transient loss (e.g. a call) needs an explicit Unmute. Ignore stale
                // callbacks after leaving the pane or acquiring a new request.
                if (focus === request && change < 0) mute()
            }
            .build()
        muted = audio?.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!muted) focus = request
    }

    private fun abandonFocus() {
        val request = focus ?: return
        focus = null
        audio?.abandonAudioFocusRequest(request)
    }

    override fun onCleared() {
        engine.close()
        abandonFocus()
    }
}
