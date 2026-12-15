package com.phoenix.doom

import android.app.Application
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import android.os.Process
import android.util.Log
import android.view.Surface
import java.io.File
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private object Native {
    init { System.loadLibrary("phoenixdoom") }
    external fun run(wad: String, home: String)
    external fun tick()
    external fun pauseClock(paused: Boolean)
    external fun surface(surface: Surface?)
    external fun key(code: Int, down: Boolean)
    external fun mix(buffer: ShortArray)
}

/** One session per process: upstream retains global state and calls exit on fatal errors. */
class DoomService : Service() {
    private val gate = Object()
    private var started = false
    private var stopping = false
    private var resumed = false
    private var hasSurface = false
    @Volatile private var muted = false

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
        when (msg.what) {
            START -> if (!started) {
                started = true
                val wad = File((msg.obj as Bundle).getString("path")!!)
                thread(name = "Doom") { runGame(wad) }
            }
            STOP -> shutdown()
            RESUME -> changeState { resumed = msg.arg1 != 0 }
            SURFACE -> {
                val surface = msg.obj as? Surface
                Native.surface(surface)
                changeState { hasSurface = surface?.isValid == true }
                surface?.release() // JNI now holds its own ANativeWindow reference.
            }
            MUTE -> muted = msg.arg1 != 0
            KEY -> Native.key(msg.arg1, msg.arg2 != 0)
        }
        true
    })

    override fun onBind(intent: Intent): IBinder {
        check(Application.getProcessName() == "$packageName:doom")
        return messenger.binder
    }

    private fun changeState(update: () -> Unit) = synchronized(gate) {
        update()
        gate.notifyAll()
    }

    private fun awaitActive(onPause: () -> Unit, onResume: () -> Unit): Boolean {
        synchronized(gate) {
            if (resumed && hasSurface && !stopping) return true
        }
        onPause()
        synchronized(gate) {
            while (!stopping && !(resumed && hasSurface)) gate.wait()
            if (stopping) return false
        }
        onResume()
        return true
    }

    private fun runGame(wad: File) {
        val home = File(wad.parentFile, "sessions/${wad.name}")
        if (!WadStore.valid(wad) || (!home.isDirectory && !home.mkdirs())) exitProcess(1)
        Native.run(wad.absolutePath, home.absolutePath)
        thread(name = "DoomAudio") {
            try {
                streamAudio()
            } catch (e: RuntimeException) {
                Log.w("Doom", "Audio unavailable; continuing silently", e)
            }
        }
        while (awaitActive({ Native.pauseClock(true) }, { Native.pauseClock(false) })) {
            Native.tick()
        }
        exitProcess(0)
    }

    private fun streamAudio() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val channels = AudioFormat.CHANNEL_OUT_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val audio = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(44100).setChannelMask(channels)
                .setEncoding(encoding).build())
            .setBufferSizeInBytes(maxOf(8192, AudioTrack.getMinBufferSize(44100, channels, encoding)))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        try {
            val pcm = ShortArray(1024)
            audio.play()
            while (awaitActive({ audio.pause(); audio.flush() }, { audio.play() })) {
                Native.mix(pcm)
                if (muted) pcm.fill(0)
                var offset = 0
                while (offset < pcm.size) {
                    val count = audio.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_BLOCKING)
                    if (count <= 0) return
                    offset += count
                }
            }
        } finally {
            audio.release()
        }
    }

    private fun shutdown() {
        if (!started) exitProcess(0)
        changeState { stopping = true }
        // Prevent malformed content hanging a restart inside a native tick.
        Handler(mainLooper).postDelayed({ Process.killProcess(Process.myPid()) }, 2000)
    }

    override fun onDestroy() {
        super.onDestroy()
        shutdown()
    }
}
