package com.phoenix.doom

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class DoomWad(val file: File, val title: String)

/** Blocking disk and document-provider operations: call from Dispatchers.IO. */
class DoomWadCatalog(context: Context) {
    private val app = context.applicationContext
    val directory: File get() = app.getExternalFilesDir("doom") ?: File(app.filesDir, "doom")

    fun list(): List<DoomWad> {
        val store = WadStore(directory)
        return store.list { app.assets.open("wads/freedoom1.wad") }
    }

    fun importWad(uri: Uri): DoomWad {
        val resolver = app.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment ?: "import.wad"
        val store = WadStore(directory)
        return resolver.openInputStream(uri)?.use { store.importWad(name, it) }
            ?: throw IOException("Could not open WAD")
    }
}

internal class WadStore(private val dir: File) {
    init {
        check(dir.isDirectory || dir.mkdirs()) { "Game storage unavailable" }
    }

    fun list(bundled: () -> InputStream): List<DoomWad> {
        val phase1 = File(dir, "freedoom1.wad")
        if (!valid(phase1)) bundled().use { install(phase1, it) }
        val others = dir.listFiles().orEmpty().filter {
            it != phase1 && it.extension.equals("wad", true) && valid(it)
        }.sortedBy { it.name.lowercase() }
        return listOf(DoomWad(phase1, "Freedoom: Phase 1")) + others.map { DoomWad(it, it.name) }
    }

    fun importWad(displayName: String, input: InputStream): DoomWad {
        val stem = displayName.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9_-]"), "_").take(60)
            .ifBlank { "import" }
        val names = dir.list().orEmpty().map { it.lowercase() }.toSet() + "freedoom1.wad"
        var name = "$stem.wad"
        var index = 2
        while (name.lowercase() in names) name = "$stem-${index++}.wad"
        val file = File(dir, name)
        install(file, input)
        return DoomWad(file, name)
    }

    private fun install(file: File, input: InputStream) {
        val temp = File.createTempFile("wad", ".tmp", dir)
        try {
            temp.outputStream().use { output ->
                val buffer = ByteArray(65536)
                var size = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    size += n
                    require(size <= MAX_SIZE) { "IWAD exceeds 128 MiB" }
                    output.write(buffer, 0, n)
                }
            }
            require(valid(temp)) { "Select a complete Doom-compatible IWAD, not an add-on PWAD" }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            temp.delete()
        }
    }

    companion object {
        private const val MAX_SIZE = 128L * 1024 * 1024

        /** Screen out incomplete files and unrelated games before the native loader sees them. */
        fun valid(file: File): Boolean {
            if (!file.isFile || file.length() !in 12..MAX_SIZE) return false
            try {
                RandomAccessFile(file, "r").use { data ->
                    if (data.readInt() != 0x49574144) return false // IWAD
                    val count = Integer.reverseBytes(data.readInt())
                    val offset = Integer.reverseBytes(data.readInt())
                    val length = data.length()
                    if (count !in 1..65536 || offset < 12 || offset + count * 16L > length) return false
                    data.seek(offset.toLong())
                    val entries = ByteBuffer.wrap(ByteArray(count * 16).also(data::readFully))
                        .order(ByteOrder.LITTLE_ENDIAN)
                    var map = false
                    var palette = false
                    val name = ByteArray(8)
                    repeat(count) {
                        val start = entries.int
                        val size = entries.int
                        if (size < 0 || start < 0 || start.toLong() + size > length) return false
                        entries.get(name)
                        when (String(name, Charsets.US_ASCII).trimEnd('\u0000').uppercase()) {
                            "E1M1", "MAP01" -> map = true
                            "PLAYPAL" -> palette = size >= 768
                        }
                    }
                    return map && palette
                }
            } catch (_: IOException) {
                return false
            }
        }
    }
}
