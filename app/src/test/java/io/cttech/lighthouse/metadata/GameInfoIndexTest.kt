package io.cttech.lighthouse.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameInfoIndexTest {
    private val index = GameInfoIndex(
        listOf(
            GameInfo("Advance Wars (USA)", romName = "Advance Wars (USA).gba", region = "USA", genre = "Strategy", year = 2001, publisher = "Nintendo"),
            GameInfo("Advance Wars (Europe) (En,Fr,De,Es)", region = "Europe", genre = "Strategy", year = 2002, developer = "Intelligent Systems"),
            GameInfo("Simpsons, The - Hit & Run (Europe) (En,Fr,De,Es)", region = "Europe", genre = "Action", description = "Springfield."),
            GameInfo("Simpsons, The - Hit & Run (USA)", region = "USA", genre = "Action", serial = "SLUS-20624"),
            GameInfo("Dr. Mario (World)", genre = "Puzzle"),
            GameInfo("Pokemon - Emerald Version (USA, Europe)", genre = "Role-playing (RPG)"),
            GameInfo("Ratchet & Clank (USA)", genre = "Action"),
        ),
    )

    @Test fun exactFileNameWinsAndBorrowsFromOtherRegions() {
        val info = index.find("Advance Wars (USA).gba", "Advance Wars")!!
        assertEquals("Advance Wars (USA)", info.name)
        assertEquals(2001, info.year)
        assertEquals("Intelligent Systems", info.developer) // only the European entry has it
    }

    @Test fun renamedFileFallsBackToTitleAndPrefersItsRegion() {
        assertEquals("Advance Wars (Europe) (En,Fr,De,Es)", index.find("Advance Wars (Europe).gba", "Advance Wars")!!.name)
        assertEquals("Advance Wars (USA)", index.find("advance wars.gba", "Advance Wars")!!.name)
    }

    @Test fun trailingArticleAndSubtitleSeparatorMatch() {
        val info = index.find("The Simpsons - Hit & Run (USA).iso", "The Simpsons: Hit & Run")!!
        assertEquals("Simpsons, The - Hit & Run (USA)", info.name)
        assertEquals("Springfield.", info.description)
    }

    @Test fun serialInFileName() {
        assertEquals("Simpsons, The - Hit & Run (USA)", index.find("SLUS_206.24.iso", "SLUS_206.24")!!.name)
    }

    @Test fun dotsInNamesSurvive() {
        assertEquals("Puzzle", index.find("Dr. Mario (World).nes", "Dr. Mario")!!.genre)
    }

    @Test fun titleOnlyWhenNoFile() {
        assertEquals("Puzzle", index.find(null, "Dr. Mario")!!.genre)
    }

    @Test fun unknownGame() {
        assertNull(index.find("Totally Unknown (USA).gba", "Totally Unknown"))
    }

    @Test fun regionsFromTags() {
        assertEquals(listOf("USA", "Europe"), GameInfoIndex.regionsOf("Game (USA, Europe) (En,Fr)"))
    }

    @Test fun looseTitles() {
        assertEquals("Role-playing (RPG)", index.find("Pokemon Emerald.gba", "Pokemon Emerald")!!.genre)
        assertEquals("Action", index.find("Ratchet and Clank.iso", "Ratchet and Clank")!!.genre)
    }
}
