package io.cttech.lighthouse.art

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.cttech.lighthouse.covers.LibretroThumbnails
import io.cttech.lighthouse.metadata.SteamStore
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.system.CardSize
import io.cttech.lighthouse.ui.components.wideCardWidth
import io.cttech.lighthouse.ui.home.ShowcasePicture
import io.cttech.lighthouse.ui.home.ShowcaseSizes
import io.cttech.lighthouse.ui.home.logoReadable
import io.cttech.lighthouse.ui.home.softPicture
import io.cttech.lighthouse.ui.home.showcasePicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameArtTest {
    @Test fun filesAreToldApartByName() {
        val a = ArtStore.parse(listOf("/x/screenshot-1.jpg", "/x/logo-87.webp", "/x/screenshot-0.png", "/x/background.jpg"))
        assertEquals(GameArt("/x/background.jpg", "/x/logo-87.webp", 0.87f, listOf("/x/screenshot-0.png", "/x/screenshot-1.jpg")), a)
        assertEquals("/x/background.jpg", a.wide)
        assertEquals("/x/screenshot-0.png", a.copy(background = null).wide)
        assertTrue(ArtStore.parse(emptyList()).isEmpty)
    }

    @Test fun theIndexSkipsWhatItCantUse() {
        val folder = "0123456789abcdef0123"
        assertEquals(mapOf("ps2|/a.iso" to folder, "ps2|/b.iso" to ""), ArtStore.readIndex("ps2|/a.iso\t$folder\nps2|/b.iso\t\nps2|/c.iso\t../../databases\n\n"))
    }

    @Test fun logosAreTrimmedAndTheirLightnessMeasured() {
        val w = 10
        val pixels = IntArray(w * 6)
        for (y in 2..3) for (x in 4..8) pixels[y * w + x] = 0xFFFFFFFF.toInt()
        val box = LogoBox.of(pixels, w, 6)!!
        assertEquals(listOf(4, 2, 5, 2), listOf(box.left, box.top, box.width, box.height))
        assertEquals(1f, box.lightness, 0.001f)
        assertNull("nothing drawn", LogoBox.of(IntArray(60), w, 6))
        assertNull("a whole picture isn't a logo", LogoBox.of(IntArray(60) { 0xFF336699.toInt() }, w, 6))
    }

    @Test fun onlyRealBackgroundsAreSharpBehindTheDetails() {
        val game = Game(key = "g", platformId = "gba", title = "G", coverPath = "/c.jpg")
        assertEquals(ShowcasePicture("/b.jpg", soft = false), softPicture(game, GameArt(background = "/b.jpg", screenshots = listOf("/s.png"))))
        assertEquals(ShowcasePicture("/s.png", soft = true), softPicture(game, GameArt(screenshots = listOf("/s.png"))))
        assertEquals(ShowcasePicture("/c.jpg", soft = true), softPicture(game, null))
        assertNull(softPicture(game.copy(coverPath = null), null))
    }

    @Test fun aWideCardFitsTheScreen() {
        assertEquals(400f, wideCardWidth(150.dp, 1067.dp, 1f)!!.value, 0.1f)
        assertEquals("small screens: what fits", (430 - 96) / 1.2f, wideCardWidth(150.dp, 430.dp, 1.2f)!!.value, 0.1f)
        assertNull("hardly wider than the cover", wideCardWidth(200.dp, 360.dp, 1f))
    }

    @Test fun logosThatWouldVanishArentUsed() {
        assertTrue(logoReadable(1f, Color.Black))
        assertFalse("white on a light theme", logoReadable(1f, Color(0xFFF4F6FA)))
        assertFalse("black on a dark theme", logoReadable(0.05f, Color(0xFF030912)))
        assertTrue(logoReadable(0.4f, Color(0xFF030912)))
    }

    @Test fun showcaseFallsBackToABlurredCover() {
        val g = Game(key = "k", platformId = "ps2", title = "G", coverPath = "/c.jpg")
        assertEquals(ShowcasePicture("/s.jpg", soft = false), showcasePicture(g, GameArt(screenshots = listOf("/s.jpg"))))
        assertEquals(ShowcasePicture("/c.jpg", soft = true), showcasePicture(g, null))
        assertNull(showcasePicture(null, null))
    }

    /** The cards never take the whole page, and always fit it, from the Portal to a small square screen with large text. */
    @Test fun showcaseFitsEveryScreen() {
        for ((w, h) in listOf(1067 to 504, 960 to 440, 430 to 230, 480 to 390)) for (size in CardSize.entries) for (text in listOf(1f, 1.5f)) for (rows in listOf(true, false)) {
            val s = ShowcaseSizes.of(size, w.dp, h.dp, text, rows)
            assertTrue("$w x $h $size $text: card ${s.card}", s.card >= 56.dp)
            assertTrue("$w x $h $size $text: hero ${s.hero}", s.hero.value >= h * 0.25f)
            assertTrue(s.hero.value + s.card.value * 1.5f <= h)
        }
    }

    @Test fun steamScreenshots() {
        val steam = SteamStore { """{"7":{"success":true,"data":{"screenshots":[{"path_full":"https://s/1.jpg"},{"path_full":""},{"path_full":"https://s/2.jpg"}]}}}""".toByteArray() }
        assertEquals(listOf("https://s/1.jpg", "https://s/2.jpg"), steam.screenshots(7))
        assertEquals(emptyList<String>(), SteamStore { """{"7":{"success":true,"data":[]}}""".toByteArray() }.screenshots(7))
    }

    @Test fun onlySystemsLibretroHas() {
        assertTrue(LibretroThumbnails.supports("ps2"))
        assertFalse(LibretroThumbnails.supports("android"))
    }
}
