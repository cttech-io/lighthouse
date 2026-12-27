package io.cttech.lighthouse.backup

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupDataTest {
    private val gta = "ps2|/storage/emulated/0/Games/PS2/GTA San Andreas.iso"
    private val chrome = "android|com.android.chrome"

    private val sample = BackupData(
        appVersion = "0.4.0",
        createdAt = 1_000,
        device = "AYN Odin2 Portal",
        settings = mapOf("theme_id" to "aurora", "swap_ab" to true, "setup_step" to 3, "last_backup_at" to 5L, "scale" to 1.5f, "hidden_tabs" to setOf("nes", "snes")),
        favourites = listOf(BackupData.Favourite(gta, 0)),
        plays = listOf(BackupData.Play(gta, 400, 7)),
        sessions = listOf(BackupData.Session(gta, "com.armsx2", 700, 800, 7_200_000), BackupData.Session(gta, "com.armsx2", 900, null, null)),
        covers = listOf(BackupData.Cover(gta, "abc.jpg", "libretro", 500), BackupData.Cover(chrome, null, "none", 600)),
        hidden = listOf(BackupData.Hidden(chrome, 600)),
        collections = listOf(BackupData.Collection(3, "Co-op", 10, listOf(BackupData.Collection.Item(gta, 11)))),
        folders = listOf(BackupData.Folder("ps2", "/storage/1234-ABCD/PS2", autoDetected = false, ignored = false)),
        typedNames = mapOf(gta to "Grand Theft Auto: San Andreas"),
        descriptions = mapOf(gta to "Two lines,\nand a \"quote\"."),
    )

    @Test
    fun survivesTheRoundTrip() {
        val back = BackupData.fromJson(JSONObject(sample.toJson().toString()))
        assertEquals(sample, back)
    }

    @Test
    fun settingsKeepTheirTypes() {
        val back = BackupData.fromJson(JSONObject(sample.toJson().toString())).settings
        assertEquals(3, back["setup_step"]) // an Int, not a Long: SharedPreferences.getInt would throw on a Long
        assertEquals(5L, back["last_backup_at"])
        assertEquals(1.5f, back["scale"])
        assertEquals(setOf("nes", "snes"), back["hidden_tabs"])
    }

    @Test
    fun summary() {
        assertEquals("1 favourite · 1 collection · 1 cover · 2 h played", sample.summary())
        assertEquals("Settings only", sample.copy(favourites = emptyList(), collections = emptyList(), covers = emptyList(), sessions = emptyList()).summary())
    }

    @Test
    fun gameKeys() = assertEquals(setOf(gta, chrome), sample.gameKeys())

    @Test
    fun missingSectionsReadAsEmpty() {
        val d = BackupData.fromJson(JSONObject("""{"format":1}"""))
        assertEquals(emptyList<BackupData.Favourite>(), d.favourites)
        assertEquals(emptyMap<String, Any>(), d.settings)
        assertNull(d.descriptions) // not "none": a restore keeps the ones here
    }

    @Test
    fun openSessionKeepsItsNulls() {
        val back = BackupData.fromJson(JSONObject(sample.toJson().toString()))
        assertNull(back.sessions[1].endedAt)
        assertNull(back.sessions[1].playedMs)
    }
}

class KeyMatcherTest {
    @Test
    fun sameKeyStays() {
        val k = "gba|/storage/emulated/0/ROMs/GBA/Minish Cap.gba"
        assertEquals(k, KeyMatcher(listOf(k)).map(k))
    }

    @Test
    fun romsFollowTheirFileToAnotherCardOrFolder() {
        val here = "ps2|/storage/9876-FEDC/Emulation/PS2/Okami (USA).iso"
        val m = KeyMatcher(listOf(here, "ps2|/storage/9876-FEDC/Emulation/PS2/Other.iso"))
        assertEquals(here, m.map("ps2|/storage/1234-ABCD/Games/PS2/Okami (USA).iso"))
        assertEquals(here, m.map("ps2|/storage/emulated/0/Games/PS2/OKAMI (USA).ISO")) // file names compared without case
    }

    @Test
    fun theClosestPathWinsWhenNamesRepeat() {
        val a = "psx|/storage/emulated/0/Games/PS1/Crash/Disc 1.cue"
        val b = "psx|/storage/emulated/0/Games/PS1/Spyro/Disc 1.cue"
        assertEquals(b, KeyMatcher(listOf(a, b)).map("psx|/storage/1234-ABCD/PS1/Spyro/Disc 1.cue"))
    }

    @Test
    fun platformMustMatch() {
        val m = KeyMatcher(listOf("gbc|/storage/emulated/0/Games/GB/Tetris.gb"))
        assertEquals("gb|/x/Tetris.gb", m.map("gb|/x/Tetris.gb"))
    }

    @Test
    fun appsStreamsAndShortcutsKeepTheirKeys() {
        val m = KeyMatcher(emptyList())
        assertEquals("android|com.android.chrome", m.map("android|com.android.chrome"))
        assertEquals("moonlight|uuid/42", m.map("moonlight|uuid/42"))
    }

    @Test
    fun unmatchedAreCounted() {
        val here = "nes|/storage/emulated/0/Games/NES/Zelda.nes"
        val m = KeyMatcher(listOf(here, "android|com.foo"))
        assertEquals(
            listOf("nes|/old/Mario.nes", "android|com.bar"),
            m.unmatched(listOf("nes|/old/Zelda.nes", "nes|/old/Mario.nes", "android|com.foo", "android|com.bar")),
        )
    }
}

class KeyMatcherMovedTest {
    @Test
    fun aGameInAnotherFolder() {
        val here = "ps2|/storage/9876-FEDC/PS2/Okami (USA).iso"
        assertEquals(here, KeyMatcher(listOf(here)).moved("ps2|/storage/1234-ABCD/Games/Sony/Okami (USA).iso"))
    }

    @Test
    fun aGameThatIsHereOrNowhereStays() {
        val here = "ps2|/storage/9876-FEDC/PS2/Okami (USA).iso"
        assertNull(KeyMatcher(listOf(here)).moved(here))
        assertNull(KeyMatcher(listOf(here)).moved("ps2|/storage/9876-FEDC/PS2/Ico.iso"))
        assertNull(KeyMatcher(listOf(here)).moved("android|com.foo"))
    }

    @Test
    fun aNameManyGamesShareNeedsItsFolderToo() {
        val m = KeyMatcher(listOf("psp|/storage/emulated/0/PSP/Patapon/EBOOT.PBP"))
        assertNull(m.moved("psp|/storage/1234-ABCD/PSP/Daxter/EBOOT.PBP"))
        assertEquals("psp|/storage/emulated/0/PSP/Patapon/EBOOT.PBP", m.moved("psp|/storage/1234-ABCD/PSP/Patapon/EBOOT.PBP"))
    }

    @Test
    fun aCollectionsSecondGameNeedsItsFolderToo() {
        val m = KeyMatcher(listOf("ps3|/storage/emulated/0/PS3/Disgaea Collection/PS3_GM01"))
        assertNull(m.moved("ps3|/storage/1234-ABCD/PS3/Sly Collection/PS3_GM01"))
    }

    @Test
    fun aFirstDiscBecomesItsPlaylist() {
        val m3u = "ps1|/storage/emulated/0/PS1/Final Fantasy VII (USA).m3u"
        assertEquals(m3u, KeyMatcher(listOf(m3u)).map("ps1|/storage/1234-ABCD/PS1/Final Fantasy VII (USA) (Disc 1).chd"))
    }
}

class RelocateFolderTest {
    private val roots = listOf("/storage/emulated/0", "/storage/9876-FEDC")

    @Test
    fun anExistingPathStays() =
        assertEquals("/storage/1234-ABCD/PS2", relocateFolder("/storage/1234-ABCD/PS2", roots) { it == "/storage/1234-ABCD/PS2" })

    @Test
    fun movesToTheVolumeWhereItExists() {
        assertEquals("/storage/9876-FEDC/Games/PS2", relocateFolder("/storage/1234-ABCD/Games/PS2", roots) { it == "/storage/9876-FEDC/Games/PS2" })
        assertEquals("/storage/emulated/0/ROMs/GBA", relocateFolder("/storage/1234-ABCD/ROMs/GBA", roots) { it == "/storage/emulated/0/ROMs/GBA" })
    }

    @Test
    fun nowhereIsNull() {
        assertNull(relocateFolder("/storage/1234-ABCD/Games/PS2", roots) { false })
        assertNull(relocateFolder("/mnt/media_rw/x", roots) { false })
    }
}
