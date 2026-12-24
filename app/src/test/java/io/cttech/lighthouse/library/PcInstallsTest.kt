package io.cttech.lighthouse.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PcInstallsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val card = "/storage/FBF8-FBFF"
    private val internal = "/storage/emulated/0"
    private val stray = mapOf("/s/Stray.steam" to "1332010")

    @Test fun readsGameNativesManifests() {
        val apps = File(tmp.root, "GameNative/Steam/steamapps").apply { mkdirs() }
        fun manifest(id: String, dir: String) = File(apps, "appmanifest_$id.acf").writeText("\"AppState\"\n{\n\t\"appid\"\t\t\"$id\"\n\t\"installdir\"\t\t\"$dir\"\n}")
        manifest("1332010", "Stray"); File(apps, "common/Stray").mkdirs()
        manifest("12210", "Grand Theft Auto IV") // its folder is gone
        File(apps, "libraryfolder.vdf").writeText("x")
        assertEquals(setOf("1332010"), PcInstalls.steamIds(tmp.root))
        assertEquals(emptySet<String>(), PcInstalls.steamIds(tmp.newFolder("empty")))
        assertNull(PcInstalls.steamIds(File(tmp.root, "not there")))
    }

    @Test fun rememberedWhileTheCardIsOut() {
        val seen = PcInstalls.locate(stray, emptyMap(), mapOf(internal to emptySet(), card to setOf("1332010")))
        assertEquals(mapOf("/s/Stray.steam" to card), seen)
        assertEquals(seen, PcInstalls.locate(stray, seen, mapOf(internal to emptySet())))
    }

    @Test fun forgottenWhenTheCardIsInWithoutIt() =
        assertEquals(emptyMap<String, String>(), PcInstalls.locate(stray, mapOf("/s/Stray.steam" to card), mapOf(internal to emptySet(), card to emptySet())))

    @Test fun internalStorageWins() =
        assertEquals(mapOf("/s/Stray.steam" to internal), PcInstalls.locate(stray, emptyMap(), mapOf(card to setOf("1332010"), internal to setOf("1332010"))))

    @Test fun neverSeenIsNotOut() = assertEquals(emptyMap<String, String>(), PcInstalls.locate(stray, emptyMap(), mapOf(internal to emptySet())))
}
