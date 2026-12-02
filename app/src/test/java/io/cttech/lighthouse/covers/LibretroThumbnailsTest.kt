package io.cttech.lighthouse.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibretroThumbnailsTest {
    private val base = "https://thumbnails.libretro.com"

    @Test fun exactNameFirstThenWithoutRevision() {
        val urls = LibretroThumbnails.candidateUrls("gba", "/sd/GBA/Golden Sun (USA, Europe) (Rev 1).gba")
        assertEquals("$base/Nintendo%20-%20Game%20Boy%20Advance/Named_Boxarts/Golden%20Sun%20%28USA%2C%20Europe%29%20%28Rev%201%29.png", urls.first())
        assertEquals("$base/Nintendo%20-%20Game%20Boy%20Advance/Named_Boxarts/Golden%20Sun%20%28USA%2C%20Europe%29.png", urls[1])
    }

    @Test fun unsafeCharactersBecomeUnderscores() {
        val urls = LibretroThumbnails.candidateUrls("snes", "/sd/SNES/Ys III: Wanderers (USA).sfc")
        assertTrue(urls.first(), urls.first().endsWith("/Ys%20III_%20Wanderers%20%28USA%29.png"))
    }

    @Test fun gbcAlsoTriesGameBoy() {
        val urls = LibretroThumbnails.candidateUrls("gbc", "/sd/GBC/Tetris (World).gb")
        assertTrue(urls.any { "/Nintendo%20-%20Game%20Boy/" in it })
    }

    @Test fun unknownPlatformHasNone() {
        assertEquals(emptyList<String>(), LibretroThumbnails.candidateUrls("switch", "/sd/Switch/Game.nsp"))
    }
}

class LibretroGitHubFallbackTest {
    @Test fun githubCopiesComeAfterTheServer() {
        val urls = LibretroThumbnails.candidateUrls("gba", "/sd/GBA/Advance Wars (USA).gba")
        val server = urls.indexOfFirst { it.startsWith("https://thumbnails.libretro.com/") }
        val github = urls.indexOfFirst { it.startsWith("https://raw.githubusercontent.com/libretro-thumbnails/") }
        assertEquals(0, server)
        assertTrue("GitHub after the server", github > server)
        assertTrue(urls.contains("https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Game_Boy_Advance/master/Named_Boxarts/Advance%20Wars%20%28USA%29.png"))
    }
}

class LibretroLinkTest {
    private val dir = "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Super_Nintendo_Entertainment_System/master/Named_Boxarts"

    @Test fun followsALinkInTheSameFolder() {
        assertEquals(
            "$dir/Donkey%20Kong%20Country%20%28USA%29.png",
            LibretroThumbnails.linkTarget("$dir/Donkey%20Kong%20Country%20%28USA%29%20%28Rev%202%29.png", "Donkey Kong Country (USA).png".toByteArray()),
        )
    }

    @Test fun imagesAndOtherTextAreNotLinks() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 0)
        assertTrue(LibretroThumbnails.isImage(png))
        assertEquals(null, LibretroThumbnails.linkTarget("$dir/x.png", "404: Not Found".toByteArray()))
    }
}
