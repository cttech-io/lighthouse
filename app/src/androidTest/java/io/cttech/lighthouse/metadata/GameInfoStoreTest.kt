package io.cttech.lighthouse.metadata

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPInputStream

@RunWith(AndroidJUnit4::class)
class GameInfoStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val files = File(app.cacheDir, "gameinfo-test")
    private val context = object : ContextWrapper(app) { override fun getFilesDir() = files }
    private val dir = File(files, "gameinfo")

    @Before fun clean() { files.deleteRecursively(); dir.mkdirs() }
    @After fun tidy() { files.deleteRecursively() }

    /** A database of [n] games called "[name] 0", "[name] 1"… */
    private fun rdb(name: String, n: Int): ByteArray = ByteArrayOutputStream().apply {
        fun str(s: String) { write(0xd9); write(s.length); write(s.toByteArray()) }
        write("RARCHDB".toByteArray()); write(ByteArray(9))
        repeat(n) { write(0x82); str("name"); str("$name $it (USA)"); str("genre"); str("Racing") }
        write(0xc0)
    }.toByteArray()

    private fun saved(platformId: String) = GZIPInputStream(File(dir, "$platformId.tsv.gz").inputStream()).bufferedReader().readLines()

    @Test fun downloadsAtTheSameTimeAreComplete() = runBlocking {
        val store = GameInfoStore(context, getFile = { url, to, _ ->
            val name = if ("Advance" in url) "Advance" else "Super"
            to.outputStream().use { out -> rdb(name, 400).toList().chunked(2_000).forEach { out.write(it.toByteArray()); Thread.sleep(5) } }
            true
        })
        val results = listOf("gba", "snes").map { async(Dispatchers.IO) { store.download(it) } }.awaitAll()
        assertEquals(listOf(true, true), results)
        assertEquals(400, saved("gba").count { "Advance" in it })
        assertEquals(400, saved("snes").count { "Super" in it })
    }

    @Test fun aDownloadCutShortIsNotKept() = runBlocking {
        val store = GameInfoStore(context, getFile = { _, to, _ -> to.writeBytes(rdb("Advance", 50).copyOf(1_000)); true })
        assertFalse(store.download("gba"))
        assertFalse(store.isDownloaded("gba"))
        assertEquals(emptyList<File>(), dir.listFiles().orEmpty().toList())
    }

    @Test fun ownDescriptions() = runBlocking {
        val hack = io.cttech.lighthouse.model.Game(key = "gba|/a/Rocket.gba", platformId = "gba", title = "Rocket Edition", path = "/a/Rocket.gba")
        val moved = hack.copy(key = "gba|/b/Rocket.gba", path = "/b/Rocket.gba")
        val text = "Play as a Rocket.\n\nA \\ tab\tand a second paragraph."
        val store = GameInfoStore(context)
        assertTrue(store.setOwnDescription(hack, "  $text\n"))
        assertEquals(text, GameInfoStore(context).find(hack)!!.description) // read back from the file
        assertEquals("Rocket Edition", store.find(hack)!!.name)
        store.deleteAll()
        assertEquals(text, store.ownDescription(hack)) // not something that was downloaded
        store.moveKeys(mapOf(hack.key to moved.key))
        assertEquals(null, store.ownDescription(hack))
        assertEquals(text, GameInfoStore(context).ownDescription(moved))
        store.restore(emptyMap(), emptyMap(), written = null) { it } // a backup from before 0.5.0
        assertEquals(text, store.ownDescription(moved))
        assertTrue(store.setOwnDescription(moved, " "))
        assertEquals(null, GameInfoStore(context).find(moved))
    }

    @Test fun answersFollowAMovedFile() = runBlocking {
        File(dir, "online.version").writeText("5")
        File(dir, "online.tsv").writeText("ps2|/a/Okami.iso\t\n") // looked up, not found
        val store = GameInfoStore(context)
        store.moveKeys(mapOf("ps2|/a/Okami.iso" to "ps2|/b/Okami.iso"))
        assertEquals("ps2|/b/Okami.iso", File(dir, "online.tsv").readText().trim())
        assertEquals(setOf("ps2|/b/Okami.iso"), GameInfoStore(context).gameKeys())
    }

    @Test fun notFoundFromBeforeIsAskedAgainOnce() = runBlocking {
        File(dir, "online.version").writeText("3") // 0.4.0 also saved failed lookups as not found
        File(dir, "online.tsv").writeText("ps2|/a/Okami.iso\t\n")
        assertTrue(GameInfoStore(context).gameKeys().isEmpty())
        assertEquals("5", File(dir, "online.version").readText())
    }
}
