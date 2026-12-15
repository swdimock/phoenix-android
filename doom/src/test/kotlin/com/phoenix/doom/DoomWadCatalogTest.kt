package com.phoenix.doom

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

class DoomWadCatalogTest {
    @get:Rule val temp = TemporaryFolder()

    private fun wad(map: String = "E1M1"): ByteArray =
        ByteBuffer.allocate(12 + 768 + 32).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("IWAD".toByteArray()).putInt(2).putInt(780)
            position(780)
            putInt(12).putInt(768).put("PLAYPAL\u0000".toByteArray())
            putInt(0).putInt(0).put(map.toByteArray())
        }.array()

    @Test fun bundledPhase1IsPinnedAndUnpackedOnlyOnce() {
        val store = WadStore(temp.root)
        val source = File("src/main/assets/wads/freedoom1.wad")
        val first = store.list { source.inputStream() }.single()
        assertEquals("Freedoom: Phase 1", first.title)
        val hash = MessageDigest.getInstance("SHA-256").digest(first.file.readBytes())
        assertEquals("7323bcc168c5a45ff10749b339960e98314740a734c30d4b9f3337001f9e703d",
            hash.joinToString("") { "%02x".format(it) })
        assertEquals(first, store.list { error("Already installed") }.single())
    }

    @Test fun scansEpisodeAndCommercialLayoutsInStableOrderAndRepairsTruncatedBundle() {
        val store = WadStore(temp.root)
        File(temp.root, "freedoom1.wad").writeBytes(byteArrayOf(1))
        File(temp.root, "DOOM2.WAD").writeBytes(wad("MAP01"))
        File(temp.root, "Doom.wad").writeBytes(wad())
        File(temp.root, "bad.wad").writeBytes(wad("OTHER"))
        File(temp.root, "ignore.tmp").writeBytes(wad())
        assertEquals(listOf("freedoom1.wad", "Doom.wad", "DOOM2.WAD"),
            store.list { wad().inputStream() }.map { it.file.name })
    }

    @Test fun importsAreConfinedAndNeverReplaceAnExistingGame() {
        val store = WadStore(temp.root)
        val first = store.importWad("../../DOOM.WAD", wad().inputStream())
        val second = store.importWad("D:\\usb\\doom.wad", wad("MAP01").inputStream())
        assertEquals(File(temp.root, "DOOM.wad"), first.file)
        assertEquals(File(temp.root, "doom-2.wad"), second.file)
        assertArrayEquals(wad(), first.file.readBytes())
        assertEquals("freedoom1-2.wad", store.importWad("freedoom1.wad", wad().inputStream()).file.name)
    }

    @Test fun invalidDirectoryEntriesAndAddOnsAreRejectedWithoutDebris() {
        val store = WadStore(temp.root)
        val invalid = listOf(wad().copyOf(11), wad().apply { this[0] = 'P'.code.toByte() },
            wad().apply { this[7] = 0x7f }, wad().apply { this[11] = 0x7f },
            wad().apply { this[783] = 0x7f }, wad().apply { this[787] = -1 })
        for (bytes in invalid) {
            assertThrows(IllegalArgumentException::class.java) {
                store.importWad("broken.wad", bytes.inputStream())
            }
        }
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun interruptedImportLeavesNoPartialWad() {
        val stream = object : InputStream() {
            override fun read(): Int = throw IOException("Drive removed")
        }
        assertThrows(IOException::class.java) { WadStore(temp.root).importWad("doom.wad", stream) }
        assertFalse(File(temp.root, "doom.wad").exists())
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }
}
