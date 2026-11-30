package io.cttech.lighthouse.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SteamStoreTest {
    private val silksong = listOf(
        SteamStore.Hit(1030300, "Hollow Knight: Silksong"),
        SteamStore.Hit(3928720, "Hollow Knight: Silksong - Official Soundtrack"),
    )

    @Test fun portWordsAreDropped() {
        assertEquals("Silksong", SteamStore.searchTerm("Silksong Recomp"))
        assertEquals("Hollow Knight Silksong", SteamStore.searchTerm("Hollow Knight Silksong (Android Port)"))
    }

    @Test fun picksTheGameNotItsSoundtrack() {
        assertEquals(1030300, SteamStore.pick("Hollow Knight Silksong", silksong)?.appId)
        assertEquals(1030300, SteamStore.pick("Silksong", silksong)?.appId)
        assertEquals(1030300, SteamStore.pick("Hollow Knight: Silksong", silksong.reversed())?.appId)
    }

    @Test fun rejectsNamesakes() {
        assertNull(SteamStore.pick("Knight", silksong)) // too short to trust
        assertNull(SteamStore.pick("Celeste", listOf(SteamStore.Hit(1, "Celestial Breach"))))
        assertNull(SteamStore.pick("Minecraft", listOf(SteamStore.Hit(2, "Minecraft Dungeons II"))))
        assertNull(SteamStore.pick("Call of Duty: Mobile", listOf(SteamStore.Hit(3, "Call of Duty®"))))
        assertEquals(4, SteamStore.pick("Dead Cells: Netflix Edition", listOf(SteamStore.Hit(4, "Dead Cells")))?.appId)
    }

    @Test fun parsesAppDetails() {
        val json = """{"1030300":{"success":true,"data":{"name":"Hollow Knight: Silksong",
            "short_description":"Discover a vast, haunted kingdom &amp; more.","developers":["Team Cherry"],"publishers":["Team Cherry"],
            "genres":[{"id":"1","description":"Action"},{"id":"25","description":"Adventure"}],
            "categories":[{"id":2,"description":"Single-player"}],"release_date":{"coming_soon":false,"date":"Sep 4, 2025"}}}}"""
        val info = SteamStore.parseDetails(json, 1030300)!!
        assertEquals("Action / Adventure", info.genre)
        assertEquals(2025, info.year)
        assertEquals(9, info.month)
        assertEquals("Team Cherry", info.developer)
        assertEquals(1, info.players)
        assertEquals("Discover a vast, haunted kingdom & more.", info.description)
    }

    @Test fun unknownApp() {
        assertNull(SteamStore.parseDetails("""{"5":{"success":false}}""", 5))
    }
}

class AbbreviationsTest {
    @Test fun spellsOutShortNames() {
        assertEquals("Red Dead Redemption", Abbreviations.expand("RDR"))
        assertEquals("Red Dead Redemption 2", Abbreviations.expand("RDR 2"))
        assertEquals("Grand Theft Auto: San Andreas", Abbreviations.expand("GTA SA"))
        assertEquals("Grand Theft Auto San Andreas", Abbreviations.expand("GTA San Andreas"))
        assertEquals("The Legend of Zelda: Breath of the Wild", Abbreviations.expand("BotW"))
        assertEquals("Celeste", Abbreviations.expand("Celeste"))
        assertEquals("Codename Panzers", Abbreviations.expand("Codename Panzers")) // only whole words
    }
}
