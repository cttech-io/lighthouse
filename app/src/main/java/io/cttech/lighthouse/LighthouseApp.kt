package io.cttech.lighthouse

import io.cttech.lighthouse.ui.home.toUi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import io.cttech.lighthouse.covers.CoverService
import io.cttech.lighthouse.covers.CoverStore
import io.cttech.lighthouse.data.db.LighthouseDatabase
import io.cttech.lighthouse.library.LibraryRepository
import io.cttech.lighthouse.library.OtherGameData
import io.cttech.lighthouse.storage.FlavorStorage
import io.cttech.lighthouse.system.AppSettings

class LighthouseApp : Application() {
    val settings: AppSettings by lazy { AppSettings(this) }

    private val db by lazy { LighthouseDatabase.create(this) }

    /** Game info for the details page (libretro database, downloaded per platform on request). */
    val gameInfo by lazy { io.cttech.lighthouse.metadata.GameInfoStore(this) }

    val artStore by lazy { io.cttech.lighthouse.art.ArtStore(this) }

    /** Backgrounds, logos and screenshots. */
    val art by lazy {
        io.cttech.lighthouse.art.ArtService(artStore, settings, gameInfo, ::gamesByInterest, { covers.hasNetwork() })
    }

    /** The library without hidden games: favourites and what was played lately first. */
    private suspend fun gamesByInterest(): List<io.cttech.lighthouse.model.Game> {
        val dao = db.library()
        val hidden = dao.observeHidden().first().toSet()
        val favourites = dao.favourites().map { it.gameKey }.toSet()
        val played = dao.plays().associate { it.gameKey to it.lastPlayedAt }
        val overrides = settings.gameOverrides
        return dao.allGames().filter { it.key !in hidden }.map { it.toUi(overrides) }
            .sortedWith(compareBy({ it.key !in favourites }, { -(played[it.key] ?: 0L) }))
    }

    val covers: CoverService by lazy { CoverService(this, db.library(), CoverStore(this), settings, cacheDir) }

    val repository: LibraryRepository by lazy {
        // After every scan, pick up the user's own cover images (offline, cheap), then offer to fetch the rest.
        LibraryRepository(this, db.library(), FlavorStorage, afterScan = { roots ->
            covers.applyManual(roots)
            covers.applyMoonlight()
            covers.applyShortcuts()
        }, afterScanOnline = {
            if (settings.setupDone) covers.checkNewGames() // setup has its own covers step
            // Side by side: game info is slow (a few seconds a game), and art is what Showcase is waiting for.
            kotlinx.coroutines.coroutineScope {
                launch { art.checkNewGames() }
                if (settings.gameInfoMode == io.cttech.lighthouse.system.GameInfoMode.Automatic) fetchAllGameInfo()
            }
        }, otherGameData = object : OtherGameData {
            override suspend fun keys() = settings.gameEmulators.keys + settings.gameOverrides.keys + settings.lastDiscs.keys + settings.gameTitles.keys + gameInfo.gameKeys() + artStore.keys()
            override suspend fun move(moves: Map<String, String>) { settings.moveGames(moves); gameInfo.moveKeys(moves); artStore.moveKeys(moves) }
        }, onError = ::sayLibraryFailed)
    }

    private val saidLibraryFailed = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Said once per run: a full disk would otherwise repeat it on every scan. */
    private fun sayLibraryFailed(e: Throwable) {
        if (!saidLibraryFailed.compareAndSet(false, true)) return
        val why = if (e is android.database.sqlite.SQLiteFullException) "the storage is full" else e.message ?: e.javaClass.simpleName
        android.os.Handler(mainLooper).post {
            android.widget.Toast.makeText(this, "Lighthouse couldn't update the library: $why", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** Backup and restore (Settings → System). */
    val backups by lazy {
        io.cttech.lighthouse.backup.Backups(this, db.library(), settings, gameInfo, { repository.storageRoots() }, { FlavorStorage.hasAccess(this) }, artStore)
    }

    /** Automatic game info: whatever the library still lacks (platform databases, Steam lookups). */
    suspend fun fetchAllGameInfo() {
        val dao = db.library()
        val overrides = settings.gameOverrides
        val hidden = dao.observeHidden().first().toSet()
        gameInfo.fetchLibrary(dao.allGames().filter { it.key !in hidden }.map { it.toUi(overrides) })
    }

    override fun onCreate() {
        super.onCreate()
        // RestartActivity's and RecoveryActivity's processes need none of this (and recovery must not run what may be crashing).
        if (getProcessName() != packageName) return
        io.cttech.lighthouse.system.CrashReports.install(this) // saved on the device only; see CrashReports
        // Keep the Android tab in sync as apps are installed, updated or removed.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = repository.refreshApps()
            },
            filter,
            ContextCompat.RECEIVER_EXPORTED, // system package broadcasts
        )
        // A card put in or taken out (or only mounted after Lighthouse started, as at boot).
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = repository.refreshAll()
            },
            IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
                addDataScheme("file")
            },
            ContextCompat.RECEIVER_EXPORTED, // system storage broadcasts
        )
    }
}
