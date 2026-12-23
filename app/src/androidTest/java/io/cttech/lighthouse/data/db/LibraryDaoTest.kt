package io.cttech.lighthouse.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDaoTest {
    private lateinit var db: LighthouseDatabase
    private val dao get() = db.library()

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LighthouseDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    private fun rom(locator: String, title: String = locator, addedAt: Long = 1, size: Long = 10) = GameEntity(
        platformId = "ps2", kind = GameKind.ROM, locator = locator, title = title,
        sortTitle = title.lowercase(), sizeBytes = size, modifiedAt = addedAt, addedAt = addedAt,
    )

    @Test
    fun replaceGames_addsRemovesAndKeepsSurvivorIds() = runBlocking {
        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("a.iso"), rom("b.iso")))
        val first = dao.allGames().associateBy { it.locator }

        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("b.iso"), rom("c.iso")))
        val second = dao.allGames().associateBy { it.locator }

        assertEquals(setOf("b.iso", "c.iso"), second.keys)
        assertEquals(first.getValue("b.iso").id, second.getValue("b.iso").id)
    }

    @Test
    fun replaceGames_updatesChangedRowInPlace() = runBlocking {
        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("a.iso", size = 10)))
        val id = dao.allGames().single().id

        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("a.iso", size = 99)))

        val game = dao.allGames().single()
        assertEquals(id, game.id)
        assertEquals(99L, game.sizeBytes)
    }

    @Test
    fun replaceGames_keepsWhenAGameWasAdded() = runBlocking {
        // A rescan's "now" mustn't make a game new again (Recently added).
        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("a.iso", addedAt = 100)))
        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("a.iso", addedAt = 999, size = 20)))
        assertEquals(100L, dao.allGames().single().addedAt)
    }

    @Test
    fun favouriteOrder_isKeptAndLaterOnesGoAfter() = runBlocking {
        listOf("a", "b", "c").forEachIndexed { i, k -> dao.addFavourite(FavouriteEntity(k, 1_000L + i)) }
        dao.setFavouriteOrder(listOf("c", "a", "b"))
        dao.addFavourite(FavouriteEntity("d", System.currentTimeMillis()))
        assertEquals(listOf("c", "a", "b", "d"), dao.favouriteKeys())
    }

    @Test
    fun replaceGames_leavesOtherPlatformsAndKindsAlone() = runBlocking {
        dao.insertGames(listOf(rom("keep.iso").copy(platformId = "psp"), rom("app").copy(kind = GameKind.APP)))

        dao.replaceGames("ps2", GameKind.ROM, emptyList())

        assertEquals(2, dao.allGames().size)
    }

    @Test
    fun replaceGames_withNoChangesDoesNotReEmit() = runBlocking {
        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("a.iso")))
        val before = dao.observeGames().first()

        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("a.iso")))

        assertEquals(before, dao.observeGames().first())
    }

    @Test
    fun recordLaunch_countsAndKeepsLatestTime() = runBlocking {
        dao.recordLaunch("ps2|a.iso", 100)
        dao.recordLaunch("ps2|a.iso", 200)

        val play = dao.observePlays().first().single()
        assertEquals(2, play.launchCount)
        assertEquals(200L, play.lastPlayedAt)
    }

    @Test
    fun observePlays_mostRecentFirst() = runBlocking {
        dao.recordLaunch("ps2|old", 100)
        dao.recordLaunch("ps2|new", 300)

        assertEquals(listOf("ps2|new", "ps2|old"), dao.observePlays().first().map { it.gameKey })
    }

    @Test
    fun putCover_replacesAndDeleteRemoves() = runBlocking {
        dao.putCover(CoverEntity("ps2|a.iso", "/one.png", "test", 1))
        dao.putCover(CoverEntity("ps2|a.iso", "/two.png", "test", 2))
        assertEquals(1, dao.covers().size)

        dao.deleteCover("ps2|a.iso")
        assertTrue(dao.covers().isEmpty())
    }

    /** Android 11's SQLite takes at most 999 values in a statement: this used to throw, and take HOME down with it. */
    @Test
    fun replaceGames_removesMoreThan999() = runBlocking {
        dao.replaceGames("ps2", GameKind.ROM, List(2_100) { rom("$it.iso") })
        dao.replaceGames("ps2", GameKind.ROM, listOf(rom("7.iso")))
        assertEquals(listOf("7.iso"), dao.allGames().map { it.locator })
    }

    @Test
    fun moveKeys_takesEverythingAlongAndMergesLaunches() = runBlocking {
        dao.addFavourite(FavouriteEntity("ps2|old", 5))
        dao.hide(HiddenEntity("ps2|old", 6))
        dao.putCover(CoverEntity("ps2|old", "old.jpg", "libretro", 7))
        dao.putCover(CoverEntity("ps2|new", "new.jpg", "picked", 8))
        dao.insertCollections(listOf(CollectionEntity(1, "Co-op", 1)))
        dao.addToCollection(CollectionItemEntity(1, "ps2|old", 9))
        dao.insertSession(SessionEntity(gameKey = "ps2|old", packageName = "p", startedAt = 1, endedAt = 2, playedMs = 60_000))
        dao.recordLaunch("ps2|old", 100); dao.recordLaunch("ps2|old", 200); dao.recordLaunch("ps2|new", 150)

        dao.moveKeys(mapOf("ps2|old" to "ps2|new"))

        assertEquals(listOf("ps2|new"), dao.userDataKeys())
        assertEquals(5L, dao.favourites().single().addedAt)
        assertEquals("new.jpg", dao.covers().single().path) // the new file's own cover stays
        assertEquals(listOf(3 to 200L), dao.plays().map { it.launchCount to it.lastPlayedAt })
        assertEquals(60_000L, dao.observePlayTime().first().single().playedMs)
    }
}
