package io.cttech.lighthouse.library

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.cttech.lighthouse.data.db.FavouriteEntity
import io.cttech.lighthouse.data.db.GameEntity
import io.cttech.lighthouse.data.db.GameKind
import io.cttech.lighthouse.data.db.LighthouseDatabase
import io.cttech.lighthouse.storage.LibraryWatcher
import io.cttech.lighthouse.storage.StorageAccess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** What the library does when storage or the database isn't as expected: a card taken out, moved files, errors. */
@RunWith(AndroidJUnit4::class)
class LibraryRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val root = File(app.cacheDir, "library-test")
    private lateinit var db: LighthouseDatabase
    private val dao get() = db.library()
    /** Folders whose card is "out". */
    private val out = java.util.concurrent.CopyOnWriteArraySet<String>()

    private val access = object : StorageAccess {
        override fun hasAccess(context: Context) = true
        override fun accessIntent(context: Context) = null
        override fun createWatcher(onChange: (String) -> Unit) = object : LibraryWatcher {
            override fun watch(dirsByPlatform: Map<String, List<File>>) {}
            override fun stop() {}
        }
    }

    @Before fun open() {
        app.getSharedPreferences("pc_installs", Context.MODE_PRIVATE).edit().clear().commit()
        root.deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(app, LighthouseDatabase::class.java).build()
    }

    @After fun close() { db.close(); root.deleteRecursively() }

    private fun file(path: String, modified: Long = OLD) =
        File(root, path).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(modified) }

    private var mounted = emptyList<File>()

    private fun repo(online: suspend () -> Unit = {}, onError: (Throwable) -> Unit = {}, justBooted: Boolean = false, startUpMs: Long = 60_000) =
        LibraryRepository(app, dao, access, afterScanOnline = online, onError = onError, isOffline = { it in out }, roots = { mounted }, justBooted = justBooted, startUpMs = startUpMs)

    private suspend fun roms() = dao.allGames().filter { it.kind == GameKind.ROM }
    private suspend fun LibraryRepository.shelves() = games.first().filter { it.kind == GameKind.ROM }.map { File(it.locator).name }
    private suspend fun until(condition: suspend () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(25) }

    @Test fun aCardThatIsOutKeepsItsGamesDatesAndFavourites() = runBlocking {
        val card = file("card/ps2/Okami.iso").parentFile!!
        file("internal/gba/Tetris.gba")
        val repo = repo()
        repo.addFolder(card.path, "ps2")
        until { roms().size == 1 }
        repo.addFolder(File(root, "internal/gba").path, "gba")
        until { roms().size == 2 }
        val before = roms().single { it.platformId == "ps2" }
        dao.addFavourite(FavouriteEntity(before.key, 1))

        val away = File(root, "away").also { card.renameTo(it) }
        out += card.path
        repo.refreshAll()
        until { repo.library.first().offline == setOf(before.key) }
        assertEquals(setOf("Okami.iso", "Tetris.gba"), repo.shelves().toSet()) // still in its place, greyed out
        assertTrue(before in roms())

        away.renameTo(card)
        out.clear()
        repo.refreshAll()
        until { repo.library.first().offline.isEmpty() }
        assertEquals(before, roms().single { it.platformId == "ps2" }) // same row, same date: not "recently added"
        assertEquals(listOf(before.key), dao.favourites().map { it.gameKey })
    }

    @Test fun gameNativeGamesOnACardThatIsOutAreOffline() = runBlocking {
        val shortcuts = file("internal/GameNative/Stray.steam").apply { writeText("1332010") }.parentFile!!
        file("internal/GameNative/Portal.steam").writeText("400") // installed where Lighthouse can't see it
        val internal = File(root, "internal")
        val card = File(root, "card")
        file("card/GameNative/Steam/steamapps/appmanifest_1332010.acf").writeText("\"installdir\" \"Stray\"")
        file("card/GameNative/Steam/steamapps/common/Stray/Stray.exe")
        mounted = listOf(internal, card)
        val repo = repo()
        repo.addFolder(shortcuts.path, "gamenative")
        until { roms().size == 2 }
        until { app.getSharedPreferences("pc_installs", Context.MODE_PRIVATE).all.size == 1 }
        assertTrue(repo.library.first().offline.isEmpty())

        val stray = roms().single { it.title == "Stray" }.key
        mounted = listOf(internal)
        val restarted = repo() // before any scan
        until { restarted.library.first().offline == setOf(stray) }
        repo.refreshAll()
        until { repo.library.first().offline == setOf(stray) }
        assertEquals(2, repo.shelves().size)

        mounted = listOf(internal, card)
        repo.refreshAll()
        until { repo.library.first().offline.isEmpty() }
    }

    @Test fun aStartWithoutTheCardKnowsBeforeTheFirstScan() = runBlocking {
        val card = file("card/ps2/Okami.iso").parentFile!!
        repo().addFolder(card.path, "ps2")
        until { roms().size == 1 }
        out += card.path
        val restarted = repo() // no scan yet
        until { restarted.library.first().offline == roms().map { it.key }.toSet() }
    }

    @Test fun gamesAreNotGreyedOutWhileStorageStarts() = runBlocking {
        val folder = file("ps2/Okami.iso").parentFile!!
        repo().addFolder(folder.path, "ps2")
        until { roms().size == 1 }
        val before = roms().single()
        out += folder.path // not mounted yet
        val booted = repo(justBooted = true)
        val seen = java.util.concurrent.CopyOnWriteArrayList<Set<String>>()
        val watching = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { booted.library.collect { seen += it.offline } }
        booted.refreshAll()
        delay(1_500)
        assertEquals(listOf("Okami.iso"), booted.shelves())
        out.clear()
        until { !booted.storageStarting.value }
        delay(500)
        watching.cancel()
        assertTrue(seen.isNotEmpty() && seen.all { it.isEmpty() })
        assertEquals(before, roms().single())
    }

    @Test fun aCardThatNeverComesIsGreyedOutInTheEnd() = runBlocking {
        val card = file("card/ps2/Okami.iso").parentFile!!
        repo().addFolder(card.path, "ps2")
        until { roms().size == 1 }
        out += card.path
        val booted = repo(justBooted = true, startUpMs = 1_500)
        assertTrue(booted.library.first().offline.isEmpty())
        until { booted.library.first().offline == roms().map { it.key }.toSet() }
    }

    @Test fun aCopyThatCanBePlayedStandsInForTheOneOnTheCard() = runBlocking {
        val card = file("card/ps2/Okami.iso").parentFile!!
        val internal = file("internal/ps2/Okami (USA).iso").parentFile!!
        val repo = repo()
        repo.addFolder(card.path, "ps2")
        until { roms().size == 1 }
        repo.addFolder(internal.path, "ps2")
        until { dao.sources().size == 2 }
        card.renameTo(File(root, "away"))
        out += card.path
        repo.refreshAll()
        until { repo.shelves() == listOf("Okami (USA).iso") }
        assertTrue(repo.library.first().offline.isEmpty())
    }

    @Test fun removingTheFolderOfALostCardRemovesItsGames() = runBlocking {
        val card = file("card/ps2/Okami.iso").parentFile!!
        val repo = repo()
        repo.addFolder(card.path, "ps2")
        until { roms().size == 1 }
        out += card.path
        repo.refreshAll()
        until { repo.library.first().offline.size == 1 }
        repo.removeFolder(dao.sources().single())
        until { roms().isEmpty() }
    }

    @Test fun aDeletedFolderStillEmptiesItsShelf() = runBlocking {
        val folder = file("ps2/Okami.iso").parentFile!!
        val repo = repo()
        repo.addFolder(folder.path, "ps2")
        until { roms().size == 1 }
        folder.deleteRecursively()
        repo.refreshAll()
        until { roms().isEmpty() }
    }

    @Test fun dataFollowsAMovedFileAndAPlaylist() = runBlocking {
        val a = file("a/ps1/Okami.chd")
        val disc = file("a/ps1/Final Fantasy VII (Disc 1).chd")
        val repo = repo()
        repo.addFolder(File(root, "a").path, "ps1")
        until { roms().size == 2 }
        roms().forEach { dao.addFavourite(FavouriteEntity(it.key, 1)) }
        val dates = roms().associate { it.sortTitle to it.addedAt }

        val moved = File(root, "a/ps1/rpg/Okami.chd").also { it.parentFile!!.mkdirs(); a.renameTo(it) }
        val playlist = file("a/ps1/Final Fantasy VII.m3u").apply { writeText(disc.name) }
        repo.refreshAll()
        until { dao.favourites().map { it.gameKey }.toSet() == setOf("ps1|${moved.path}", "ps1|${playlist.path}") }
        assertEquals(dates, roms().associate { it.sortTitle to it.addedAt })
    }

    @Test fun aGameAddedAfterARestoreGetsItsData() = runBlocking {
        dao.addFavourite(FavouriteEntity("ps2|/storage/1234-ABCD/Games/PS2/Okami (USA).iso", 1)) // from the backup
        val game = file("ps2/Okami (USA).iso")
        repo().addFolder(game.parent!!, "ps2")
        until { dao.favourites().map { it.gameKey } == listOf("ps2|${game.path}") }
    }

    @Test fun addingAFolderDoesNotWaitForDownloads() = runBlocking {
        val downloading = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        val repo = repo(online = { downloading.complete(Unit); never.await() })
        repo.refreshAll()
        withTimeout(20_000) { downloading.await() }
        repo.addFolder(file("ps2/Okami.iso").parent!!, "ps2")
        withTimeout(5_000) { while (roms().isEmpty()) delay(25) }
        never.complete(Unit)
        Unit
    }

    @Test fun aDatabaseErrorIsReportedNotACrash() = runBlocking {
        val failed = CompletableDeferred<Throwable>()
        val repo = repo(onError = { failed.complete(it) })
        db.openHelper.writableDatabase.execSQL("DROP TABLE favourites")
        assertFalse(failed.isCompleted)
        repo.toggleFavourite("ps2|x")
        withTimeout(10_000) { failed.await() }
        Unit
    }

    @Test fun aSessionStaysOpenUntilItsAppPlaysSomethingElse() = runBlocking {
        val repo = repo()
        repo.startSession("psp|a", "org.ppsspp.ppsspp")
        until { dao.sessions().size == 1 }
        repo.updateSessions() // back in Lighthouse
        repo.startSession("gba|b", "com.retroarch")
        until { dao.sessions().size == 2 }
        assertEquals(setOf("psp|a", "gba|b"), dao.openSessions().map { it.gameKey }.toSet())

        repo.startSession("psp|c", "org.ppsspp.ppsspp")
        until { dao.sessions().size == 3 }
        assertEquals(setOf("gba|b", "psp|c"), dao.openSessions().map { it.gameKey }.toSet())

        repo.closeSessions("com.retroarch") // opened from the app drawer
        until { dao.openSessions().map { it.gameKey } == listOf("psp|c") }
    }

    @Test fun aGameStartedWhileSessionsAreMeasuredStaysOpen() = runBlocking {
        val repo = repo()
        repeat(40) {
            repo.updateSessions()
            repo.startSession("psp|$it", "app$it")
        }
        until { dao.sessions().size == 40 }
        delay(500) // the measuring may still be going on
        assertEquals(40, dao.openSessions().size)
    }

    @Test fun aSessionFromDaysAgoEndsAndKeepsItsTime() = runBlocking {
        dao.insertSession(io.cttech.lighthouse.data.db.SessionEntity(gameKey = "psp|a", packageName = "p", startedAt = OLD, playedMs = 60_000))
        repo().updateSessions()
        until { dao.openSessions().isEmpty() }
        assertEquals(60_000L, dao.sessions().single().playedMs)
    }

    private companion object { const val OLD = 1_000_000_000_000L }
}
