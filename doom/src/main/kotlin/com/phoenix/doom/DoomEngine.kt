package com.phoenix.doom

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.io.Closeable

enum class DoomKey(val code: Int) {
    UP(0xad), DOWN(0xaf), LEFT(0xac), RIGHT(0xae),
    STRAFE_LEFT(0xa0), STRAFE_RIGHT(0xa1), USE(0xa2), FIRE(0xa3), RUN(0xb6),
    PREV_WEAPON('['.code), NEXT_WEAPON(']'.code),
    MENU(27), MAP(9), ENTER(13), BACKSPACE(127), YES('y'.code), NO('n'.code),
    SAVE(0xbc), LOAD(0xbd),
}

/** Main-thread controller. Keep one instance across panel visits to resume the same session. */
class DoomEngine(context: Context, private val onError: (String) -> Unit = {}) :
    Closeable, SurfaceHolder.Callback, ServiceConnection {
    private val app = context.applicationContext
    private var holder: SurfaceHolder? = null
    private var wad: DoomWad? = null
    private var remote: Messenger? = null
    private var bound = false
    private var restarting = false
    private var resumed = false
    private var muted = false
    private val pressed = mutableSetOf<Int>()

    fun attach(view: SurfaceView) {
        if (view.holder === holder) return
        detach()
        holder = view.holder
        view.holder.addCallback(this)
        if (view.holder.surface.isValid) surfaceCreated(view.holder)
    }

    fun detach() {
        holder?.let {
            it.removeCallback(this)
            surfaceDestroyed(it)
        }
        holder = null
    }

    fun start(wad: DoomWad) {
        if (this.wad == wad && bound) return
        this.wad = wad
        if (remote != null) restart() else if (!bound) bind()
    }

    fun restart() {
        if (wad == null || restarting) return
        if (!bound) return bind()
        if (remote == null) return
        releaseAll()
        restarting = true
        send(STOP)
    }

    fun pause() {
        resumed = false
        releaseAll()
        send(RESUME, 0)
    }

    fun resume() {
        resumed = true
        send(RESUME, 1)
    }

    fun setMuted(muted: Boolean) {
        this.muted = muted
        send(MUTE, if (muted) 1 else 0)
    }

    fun key(key: DoomKey, down: Boolean) = key(key.code, down)

    /** Also accepts printable ASCII for save names and number keys. */
    fun key(code: Int, down: Boolean) {
        if (code !in 1..255 || !resumed || restarting || remote == null) return
        if (if (down) pressed.add(code) else pressed.remove(code)) {
            send(KEY, code, if (down) 1 else 0)
        }
    }

    fun tap(key: DoomKey) {
        key(key, true)
        key(key, false)
    }

    fun releaseAll() {
        pressed.forEach { send(KEY, it, 0) }
        pressed.clear()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        send(SURFACE, obj = holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceCreated(holder)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        releaseAll()
        send(SURFACE)
    }

    private fun bind() {
        bound = app.bindService(Intent(app, DoomService::class.java), this, Context.BIND_AUTO_CREATE)
        if (!bound) onError("Could not start the game service")
    }

    private fun send(what: Int, a: Int = 0, b: Int = 0, obj: Any? = null) {
        try {
            remote?.send(Message.obtain(null, what, a, b, obj))
        } catch (_: RemoteException) {
            // onServiceDisconnected handles process death, including explicit restarts.
        }
    }

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        if (!bound) return
        remote = Messenger(service)
        send(MUTE, if (muted) 1 else 0)
        holder?.takeIf { it.surface.isValid }?.let(::surfaceCreated)
        send(RESUME, if (resumed) 1 else 0)
        send(START, obj = android.os.Bundle().apply { putString("path", wad!!.file.path) })
    }

    override fun onServiceDisconnected(name: ComponentName) {
        unbind()
        if (restarting) {
            restarting = false
            bind()
        } else {
            onError("Game exited. Restart or select a different IWAD.")
        }
    }

    private fun unbind() {
        pressed.clear()
        remote = null
        if (bound) app.unbindService(this)
        bound = false
    }

    override fun close() {
        pause()
        detach()
        restarting = false
        unbind()
        wad = null
    }
}

internal const val START = 1
internal const val STOP = 2
internal const val RESUME = 3
internal const val SURFACE = 4
internal const val MUTE = 5
internal const val KEY = 6
