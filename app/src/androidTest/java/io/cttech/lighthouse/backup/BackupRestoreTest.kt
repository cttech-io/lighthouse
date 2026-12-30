package io.cttech.lighthouse.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.cttech.lighthouse.data.db.CollectionEntity
import io.cttech.lighthouse.data.db.CollectionItemEntity
import io.cttech.lighthouse.data.db.CoverEntity
import io.cttech.lighthouse.data.db.FavouriteEntity
import io.cttech.lighthouse.data.db.GameEntity
import io.cttech.lighthouse.data.db.GameKind
import io.cttech.lighthouse.data.db.HiddenEntity
import io.cttech.lighthouse.data.db.LighthouseDatabase
import io.cttech.lighthouse.data.db.SessionEntity
import io.cttech.lighthouse.metadata.GameInfoStore
import io.cttech.lighthouse.system.AppSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * A whole backup and restore, as when moving to a new device: the games are on a different card there, the
 * library has been changed since, and everything the user set up comes back attached to the right games.
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: LighthouseDatabase
    private lateinit var backups: Backups
    private lateinit var settings: AppSettings
    private val roots = File(context.cacheDir, "backup-test-roots")

    private val oldGta = "ps2|/storage/1234-ABCD/Games/PS2/GTA San Andreas.iso"
    private val newGta = "ps2|/storage/9876-FEDC/PS2/GTA San Andreas.iso"
    private val chrome = "android|com.android.chrome"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, LighthouseDatabase::class.java).build()
        settings = AppSettings(context)
        backups = Backups(context, db.library(), settings, GameInfoStore(context), { listOf(roots) }, { false })
        backups.folder().deleteRecursively()
        File(context.filesDir, "covers").deleteRecursively()
        File(context.filesDir, "gameinfo").deleteRecursively()
        File(context.filesDir, "art").deleteRecursively()
    }

    @After
    fun tearDown() {
        db.close()
        backups.folder().deleteRecursively()
        roots.deleteRecursively()
        context.getSharedPreferences("lighthouse_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun game(key: String) = GameEntity(
        platformId = key.substringBefore('|'), kind = if (key.startsWith("android")) GameKind.APP else GameKind.ROM, locator = key.substringAfter('|'),
        title = "x", sortTitle = "x", sizeBytes = 1, modifiedAt = 1, addedAt = 1,
    )

    @Test
    fun movesTheWholeSetupToANewDevice() = runBlocking {
        val dao = db.library()
        // The old device.
        dao.insertGames(listOf(game(oldGta), game(chrome)))
        dao.addFavourite(FavouriteEntity(oldGta, 300))
        dao.recordLaunch(oldGta, 400)
        dao.insertSession(SessionEntity(gameKey = oldGta, packageName = "com.armsx2", startedAt = 700, endedAt = 800, playedMs = 90_000))
        val image = File(context.filesDir, "covers").apply { mkdirs() }.resolve("gta-1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        dao.putCover(CoverEntity(oldGta, image.absolutePath, "libretro", 500))
        dao.hide(HiddenEntity(chrome, 600))
        dao.insertCollections(listOf(CollectionEntity(7, "Open world", 10)))
        dao.addToCollection(CollectionItemEntity(7, oldGta, 11))
        settings.updateTheme("midnight")
        settings.updateGameEmulator(oldGta, "aethersx2")
        settings.updateSetupDone(true)
        // Downloaded game info: a platform database and a Wikipedia answer.
        val info = File(context.filesDir, "gameinfo").apply { mkdirs() }
        java.util.zip.GZIPOutputStream(info.resolve("ps2.tsv.gz").outputStream()).bufferedWriter().use { it.write("GTA\tdetails\n") }
        info.resolve("online.tsv").writeText("$oldGta\tGrand Theft Auto: San Andreas\n")

        info.resolve("descriptions.tsv").writeText("$oldGta\tMy own words\n")

        val art = File(context.filesDir, "art/0123456789abcdef0123").apply { mkdirs() }
        art.resolve("logo-90.webp").writeBytes(byteArrayOf(4, 5))
        art.resolveSibling("index.tsv").writeText("$oldGta\t${art.name}\n")

        val file = backups.backUp()
        assertTrue(file.isFile)
        assertEquals(listOf(file.name), backups.list().map { it.file.name })

        // The new device: the game is on another card, nothing is set up yet, and setup has just run.
        dao.restore(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        dao.deleteGames(dao.allGames().map { it.id })
        dao.insertGames(listOf(game(newGta), game(chrome)))
        image.delete()
        art.parentFile!!.deleteRecursively()
        info.deleteRecursively()
        context.getSharedPreferences("lighthouse_settings", Context.MODE_PRIVATE).edit().clear().putBoolean("setup_done", true).commit()

        val restored = backups.restore(file)
        assertEquals(Backups.Restored(games = 2, missing = 0), restored)

        assertEquals(listOf(newGta), dao.favourites().map { it.gameKey })
        assertEquals(listOf(newGta to 1), dao.plays().map { it.gameKey to it.launchCount })
        assertEquals(listOf(newGta to 90_000L), dao.observePlayTime().first().map { it.gameKey to it.playedMs })
        assertEquals(listOf(chrome), dao.observeHidden().first())
        assertEquals(listOf("Open world"), dao.collections().map { it.name })
        assertEquals(listOf(7L to newGta), dao.collectionItems().map { it.collectionId to it.gameKey })
        val cover = dao.covers().single()
        assertEquals(newGta, cover.gameKey)
        assertTrue(File(cover.path).readBytes().contentEquals(byteArrayOf(1, 2, 3)))

        val restoredArt = io.cttech.lighthouse.art.ArtStore(context).also { it.load() }.art.value
        assertEquals(setOf(newGta), restoredArt.keys)
        assertTrue(File(restoredArt.getValue(newGta).logo!!).readBytes().contentEquals(byteArrayOf(4, 5)))

        // Game details come back without going online, attached to the game on the new card.
        assertEquals("GTA\tdetails", java.util.zip.GZIPInputStream(info.resolve("ps2.tsv.gz").inputStream()).bufferedReader().readText().trim())
        assertEquals("$newGta\tGrand Theft Auto: San Andreas", info.resolve("online.tsv").readText().trim())

        assertEquals("$newGta\tMy own words", info.resolve("descriptions.tsv").readText().trim())

        // Settings are read again after the restart Lighthouse does after a restore.
        val after = AppSettings(context)
        assertEquals("midnight", after.themeId)
        assertEquals(mapOf(newGta to "aethersx2"), after.gameEmulators)
        assertTrue(after.setupDone)

        // Nothing had been set up on the new device, so there was nothing to save before restoring.
        assertTrue(backups.list().none { it.beforeRestore })
    }

    @Test
    fun restoringOverASetupSavesItFirst() = runBlocking {
        val dao = db.library()
        dao.insertGames(listOf(game(oldGta)))
        val file = backups.backUp()
        dao.addFavourite(FavouriteEntity(oldGta, 300)) // set up since that backup

        backups.restore(file)

        assertTrue(dao.favourites().isEmpty())
        val saved = backups.list().single { it.beforeRestore }
        assertEquals("1 favourite", saved.summary) // so the restore can be undone
    }

    @Test
    fun noRestoreWhenTheSetupCannotBeSavedFirst() = runBlocking {
        val dao = db.library()
        dao.insertGames(listOf(game(oldGta)))
        val made = backups.backUp()
        val file = File(roots, "Lighthouse/backups/${made.name}").apply { parentFile!!.mkdirs() }
        made.copyTo(file)
        dao.addFavourite(FavouriteEntity(oldGta, 300))
        // A file where the backups folder should be: nothing can be written there.
        backups.folder().deleteRecursively()
        backups.folder().writeText("in the way")

        val result = runCatching { backups.restore(file) }

        backups.folder().delete()
        assertTrue(result.exceptionOrNull() is Backups.SafetyBackupFailed)
        assertEquals(listOf(oldGta), dao.favourites().map { it.gameKey })
    }

    @Test
    fun aFailedBackupLeavesNothingBehind() = runBlocking {
        val folder = backups.folder().apply { mkdirs() }
        File(folder, "Lighthouse-backup-2026-01-01-0000.zip.part").writeText("cut off earlier")
        // A cover that can't be read makes writing the zip fail halfway.
        val cover = File(context.filesDir, "covers").apply { mkdirs() }.resolve("locked.jpg").apply { writeText("x"); setReadable(false) }
        db.library().putCover(CoverEntity(oldGta, cover.absolutePath, "libretro", 1))

        assertTrue(runCatching { backups.backUp() }.isFailure)
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        cover.setReadable(true)
        Unit
    }

    @Test
    fun aSettingOfTheWrongTypeIsLeftOut() {
        settings.importFromBackup(mapOf("swap_ab" to "yes", "theme_id" to "midnight", "hidden_tabs" to true)) { it }
        val after = AppSettings(context) // used to throw here, on every start
        assertEquals(false, after.swapAB)
        assertEquals("midnight", after.themeId)
    }
}
