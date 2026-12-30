package io.cttech.lighthouse.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class ArtStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dir = File(context.filesDir, "art")
    private val game = "ps2|/storage/1234-ABCD/PS2/Game.iso"

    @Before @After fun clean() { dir.deleteRecursively() }

    private fun image(w: Int, h: Int, draw: (Canvas) -> Unit = { it.drawColor(Color.RED) }): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(b))
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private val logo = image(400, 200) { it.drawRect(100f, 50f, 300f, 150f, Paint().apply { color = Color.WHITE }) }
    private fun size(path: String) = BitmapFactory.decodeFile(path).let { it.width to it.height }

    @Test fun storesWhatItsGivenAndRemembersIt() = runBlocking {
        val store = ArtStore(context)
        assertTrue(store.save(game, RawArt(image(3840, 1240), logo, listOf(image(240, 160), image(1920, 1080)))))
        val a = store.art.value.getValue(game)
        assertEquals(1920 to 620, size(a.background!!))
        assertEquals("trimmed to what's drawn", 200 to 100, size(a.logo!!))
        assertEquals(1f, a.logoLightness, 0.01f)
        assertEquals("whole pixels, four times as big", 960 to 640, size(a.screenshots[0]))
        assertEquals(1280 to 720, size(a.screenshots[1]))

        val again = ArtStore(context)
        again.load()
        assertEquals(store.art.value, again.art.value)
    }

    @Test fun nothingFoundIsRememberedAndNothingIsLostToAWorseAnswer() = runBlocking {
        val store = ArtStore(context)
        assertFalse(store.save(game, RawArt()))
        assertEquals(setOf(game), ArtStore(context).keys())
        assertTrue(store.save(game, RawArt(logo = logo, screenshots = listOf(image(640, 480)))))
        val before = store.art.value.getValue(game)
        store.save(game, RawArt())
        store.save(game, RawArt(logo = logo))
        store.save(game, RawArt(background = "not an image".toByteArray()))
        assertEquals(before, store.art.value.getValue(game))
        assertEquals("no folders left over", 1, dir.listFiles { f -> f.isDirectory }!!.size)
    }

    @Test fun followsAGameThatMoved() = runBlocking {
        val store = ArtStore(context)
        store.save(game, RawArt(logo = logo))
        val moved = "ps2|/storage/9999-0000/PS2/Game.iso"
        store.moveKeys(mapOf(game to moved))
        assertNull(store.art.value[game])
        assertNotNull(ArtStore(context).also { it.load() }.art.value[moved])
    }

    @Test fun aBackupBringsItBackOntoAnotherDevice() = runBlocking {
        val store = ArtStore(context)
        store.save(game, RawArt(image(1920, 620), logo))
        store.save("gba|/x.gba", RawArt())
        val files = store.backupFiles().mapValues { (_, f) -> f.readBytes() }
        dir.deleteRecursively()

        val new = ArtStore(context)
        new.restore(files.mapValues { (_, b) -> { b.inputStream() } } + ("../evil.png" to { "x".byteInputStream() })) { it.replace("1234-ABCD", "9999-0000") }
        val a = new.art.value.getValue("ps2|/storage/9999-0000/PS2/Game.iso")
        assertEquals(1920 to 620, size(a.background!!))
        assertEquals(setOf("ps2|/storage/9999-0000/PS2/Game.iso", "gba|/x.gba"), new.keys())
        assertFalse(File(context.filesDir, "evil.png").exists())
    }
}
