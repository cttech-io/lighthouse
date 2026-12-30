package io.cttech.lighthouse.library

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.storage.StorageManager
import android.util.Log
import io.cttech.lighthouse.backup.KeyMatcher
import io.cttech.lighthouse.data.db.CollectionEntity
import io.cttech.lighthouse.data.db.CollectionItemEntity
import io.cttech.lighthouse.data.db.FavouriteEntity
import io.cttech.lighthouse.data.db.GameEntity
import io.cttech.lighthouse.data.db.GameKind
import io.cttech.lighthouse.data.db.LibraryDao
import io.cttech.lighthouse.data.db.PlayEntity
import io.cttech.lighthouse.data.db.SessionEntity
import io.cttech.lighthouse.data.db.SourceEntity
import io.cttech.lighthouse.data.db.gameKey
import io.cttech.lighthouse.model.GameCollection
import io.cttech.lighthouse.storage.StorageAccess
import io.cttech.lighthouse.system.PlayTime
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import io.cttech.lighthouse.system.readIdText
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Owns the library: detects folders, scans ROMs and apps, watches for changes, stores favourites. */
class LibraryRepository(
    private val app: Application,
    private val dao: LibraryDao,
    private val storage: StorageAccess,
    /** Quick, offline work after every scan (the user's own cover images). */
    private val afterScan: suspend (roots: List<File>) -> Unit = {},
    /** Work after a scan that may take minutes (downloading covers and game info). */
    private val afterScanOnline: suspend () -> Unit = {},
    /** What's stored per game outside the database; moved along when a game's file moves. */
    private val otherGameData: OtherGameData? = null,
    /** Library work failed unexpectedly (the storage is full, say). Lighthouse carries on. */
    private val onError: (Throwable) -> Unit = {},
    /** Whether a ROM folder can't be read right now although it hasn't been deleted: its SD card is out. */
    private val isOffline: ((path: String) -> Boolean)? = null,
    /** Storage to look for games on, instead of the device's own (tests). */
    private val roots: (() -> List<File>)? = null,
    /** The device is only just starting, so storage may still be on its way. */
    justBooted: Boolean = deviceJustBooted(app),
    /** How long after that a card that isn't there counts as out. */
    private val startUpMs: Long = 60_000,
) {
    // Lighthouse is the Home app: a full disk or a database error here must never take it down.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            Log.e(TAG, "library work failed", e)
            onError(e)
        },
    )
    private val lock = Mutex()
    private val pendingRescans = ConcurrentHashMap<String, Job>()
    private val watcher = storage.createWatcher { platformId -> scheduleRescan(platformId) }

    /**
     * What's on a card that's out. In one piece, so nobody ever sees one part of it new and another still old.
     * [folders]: ROM folders. Their games stay in the database and on the shelves (greyed out), so dates, covers and
     * favourites are as they were when the card is back. [installs]: GameNative shortcuts whose game is installed on such
     * a card (see [PcInstalls]). [starting]: see [storageStarting].
     */
    private data class Away(val folders: List<String> = emptyList(), val installs: Set<String> = emptySet(), val starting: Boolean)
    private val away = MutableStateFlow(Away(starting = justBooted))

    /** GameNative shortcut -> the storage its game was last seen on. */
    private val installs by lazy { app.getSharedPreferences("pc_installs", android.content.Context.MODE_PRIVATE) }

    /**
     * After a boot, storage (internal storage too) is only mounted once Lighthouse is already on screen. Until it's all
     * there, or [startUpMs] have passed, nothing is said to be on a card that's out.
     */
    val storageStarting: StateFlow<Boolean> = away.map { it.starting }.stateIn(scope, SharingStarted.Eagerly, justBooted)

    // Known before the first scan, so a start without the card shows its games greyed out from the beginning.
    init {
        scope.launch {
            lock.withLock {
                val folders = activeSources().map { it.path }.filter(::offlineNow)
                away.update { it.copy(folders = folders) }
                locatePcGamesLocked()
            }
        }
        if (justBooted) scope.launch {
            try {
                kotlinx.coroutines.withTimeoutOrNull(startUpMs) {
                    while (activeSources().any { offlineNow(it.path) } || installsNotIn(storageRoots()).isNotEmpty()) delay(1_000)
                }
                // What was missing a moment ago is there now: forgotten first, or its games would flash grey.
                // After any scan that's running, which may have looked before it was.
                lock.withLock { away.value = Away(activeSources().map { it.path }.filter(::offlineNow), installsNotIn(storageRoots()), starting = false) }
            } finally { away.update { it.copy(starting = false) } }
            refreshAll() // with everything there, or to say what isn't
        }
    }

    /** The library's games, and the keys of those whose card is out. */
    data class Library(val games: List<GameEntity>, val offline: Set<String>)

    val library: Flow<Library> = combine(dao.observeGames(), away) { list, (folders, installs, starting) ->
        fun GameEntity.isOut() = isIn(folders) || (kind == GameKind.ROM && locator in installs)
        val (offline, here) = list.partition { it.isOut() }
        if (offline.isEmpty()) return@combine Library(list, emptySet())
        // Another copy that can be played now (on internal storage, say) stands in for the one on the card.
        val playable = here.mapTo(HashSet()) { it.platformId to it.sortTitle }
        val out = offline.filter { (it.platformId to it.sortTitle) !in playable }.mapTo(HashSet()) { it.key }
        val shown = list.filter { !it.isOut() || it.key in out }
        // Internal storage can't be taken out: it's only ever late.
        val greyed = if (starting) emptySet() else shown.filter { it.key in out && (it.locator in installs || !onInternalStorage(it.locator)) }.mapTo(HashSet()) { it.key }
        Library(shown, greyed)
    }.onEach { l -> lastGames = l.games.associateBy { it.key } }

    val games: Flow<List<GameEntity>> = library.map { it.games }
    /** gameKey -> cover file path. */
    val coverPaths: Flow<Map<String, String>> =
        dao.observeCovers().map { list -> list.filter { it.path.isNotEmpty() }.associate { it.gameKey to it.path } } // "none" = removed
    val favourites: Flow<List<String>> = dao.observeFavourites().map { list -> list.map { it.gameKey } }
    val plays: Flow<List<PlayEntity>> = dao.observePlays()
    /** gameKey -> measured play time in ms (only games with some). */
    val playTime: Flow<Map<String, Long>> = dao.observePlayTime().map { list -> list.associate { it.gameKey to it.playedMs } }
    val hidden: Flow<List<String>> = dao.observeHidden()
    /** The user's collections, oldest first, each with its games in the order they were added. */
    val collections: Flow<List<GameCollection>> = combine(dao.observeCollections(), dao.observeCollectionItems()) { cs, items ->
        val byCollection = items.groupBy({ it.collectionId }, { it.gameKey })
        cs.map { GameCollection(it.id, it.name, byCollection[it.id].orEmpty()) }
    }
    /** Every known ROM folder, including ones the user switched off ([SourceEntity.ignored]). */
    val sources: Flow<List<SourceEntity>> = dao.observeSources()

    /** Adds a folder by hand (Settings → Library or setup). Re-adding a removed folder switches it back on. */
    fun addFolder(path: String, platformId: String) = editSources {
        val existing = dao.sourceByPath(path)
        if (existing != null) dao.updateSource(existing.copy(platformId = platformId, ignored = false))
        else dao.insertSources(listOf(SourceEntity(platformId = platformId, path = path, autoDetected = false)))
    }

    /** Auto-detected folders are only switched off (so detection doesn't bring them back); added ones are deleted. */
    fun removeFolder(source: SourceEntity) = editSources {
        if (source.autoDetected) dao.updateSource(source.copy(ignored = true)) else dao.deleteSource(source.id)
    }

    fun setFolderPlatform(source: SourceEntity, platformId: String) = editSources {
        dao.updateSource(source.copy(platformId = platformId, ignored = false))
    }

    private fun editSources(edit: suspend () -> Unit) {
        scope.launch {
            lock.withLock {
                edit()
                if (storage.hasAccess(app)) scanAllRomsLocked()
            }
        }
    }

    @Volatile private var lastGames: Map<String, GameEntity> = emptyMap()

    /** Latest stored entity for [key] (from the last emission the UI saw). */
    fun gameEntity(key: String): GameEntity? = lastGames[key]

    fun setHidden(key: String, hidden: Boolean) {
        scope.launch { if (hidden) dao.hide(io.cttech.lighthouse.data.db.HiddenEntity(key, System.currentTimeMillis())) else dao.unhide(key) }
    }

    private val _scanInfo = MutableStateFlow(ScanInfo())
    /** Free space per volume and when the library was last refreshed, for Home's status strip. */
    val scanInfo: StateFlow<ScanInfo> = _scanInfo

    fun hasStorageAccess(): Boolean = storage.hasAccess(app)
    fun storageAccessIntent(): Intent? = storage.accessIntent(app)

    private val refreshWaiting = AtomicBoolean(false)
    @Volatile private var lastMoonlightRead = 0L

    /**
     * Full refresh: apps, then (if allowed) folder detection and every ROM platform. Safe to call on every resume:
     * a call while another is still waiting to run is dropped (the waiting one sees the same state), and
     * Moonlight's list (two root calls) is reread at most every few minutes unless [force]d.
     */
    fun refreshAll(force: Boolean = false) {
        if (force) lastMoonlightRead = 0
        if (!refreshWaiting.compareAndSet(false, true)) return
        scope.launch {
            lock.withLock {
                refreshWaiting.set(false) // changes from here on need another pass
                val started = System.currentTimeMillis()
                refreshAppsLocked()
                refreshMoonlightLocked()
                if (storage.hasAccess(app)) {
                    detectSourcesLocked()
                    scanAllRomsLocked()
                }
                _scanInfo.value = ScanInfo(volumes = volumeSpace(), lastScanAt = System.currentTimeMillis())
                Log.i(TAG, "refreshAll in ${System.currentTimeMillis() - started} ms")
            }
            runAfterScan()
        }
    }

    private val afterScanWork = Conflated { afterScan(storageRoots()) }
    private val onlineWork = Conflated { afterScanOnline() }

    /** Outside [lock], so a new game or folder never waits for downloads. */
    private fun runAfterScan() {
        scope.launch {
            afterScanWork.run()
            onlineWork.run()
        }
    }

    /** Runs [work] one at a time; a call while another is already waiting is dropped (the waiting one sees the same state). */
    private class Conflated(private val work: suspend () -> Unit) {
        private val running = Mutex()
        private val waiting = AtomicBoolean(false)

        suspend fun run() {
            if (!waiting.compareAndSet(false, true)) return
            running.withLock {
                waiting.set(false)
                runCatching { work() }.onFailure { Log.w(TAG, "work after a scan failed", it) }
            }
        }
    }

    fun refreshApps() {
        scope.launch { lock.withLock { refreshAppsLocked() } }
    }

    fun recordLaunch(key: String) {
        scope.launch { dao.recordLaunch(key, System.currentTimeMillis()) }
    }

    private val sessionLock = Mutex()

    /**
     * Opens a play session for [key]; [pkg] is the app that was started. It stays open when you come back to Lighthouse,
     * so a game returned to from recents keeps counting. Another game in the same app ends it: from then on that app's
     * time belongs to the new game.
     */
    fun startSession(key: String, pkg: String) {
        val now = System.currentTimeMillis()
        scope.launch {
            sessionLock.withLock {
                measureSessions(now) { it.packageName == pkg }
                dao.insertSession(SessionEntity(gameKey = key, packageName = pkg, startedAt = now))
            }
        }
    }

    /** [pkg] was opened by itself, not with a game: what it does from now on isn't the last game's play time. */
    fun closeSessions(pkg: String) {
        val now = System.currentTimeMillis()
        scope.launch { sessionLock.withLock { measureSessions(now) { it.packageName == pkg } } }
    }

    /** Lighthouse is back in front: measures every open session so far. Ones started over a day ago end. */
    fun updateSessions() {
        scope.launch {
            sessionLock.withLock {
                // Read in here: a game started while this waited would look like one from the future, and be ended.
                val now = System.currentTimeMillis()
                measureSessions(now) { PlayTime.isOver(it.startedAt, now) }
            }
        }
    }

    private suspend fun measureSessions(now: Long, ends: (SessionEntity) -> Boolean) {
        for (s in dao.openSessions()) {
            val played = PlayTime.measure(app, s.packageName, s.startedAt, minOf(now, s.startedAt + PlayTime.MAX_SESSION_MS))
            dao.updateSession(s.id, now.takeIf { ends(s) }, played)
            Log.i(TAG, "session ${s.gameKey}: ${played?.let { "${it / 1000} s" } ?: "not measured"}")
        }
    }

    fun toggleFavourite(key: String) {
        scope.launch {
            if (dao.isFavourite(key) > 0) dao.removeFavourite(key)
            else dao.addFavourite(FavouriteEntity(key, System.currentTimeMillis()))
        }
    }

    private val favouriteMoves = Mutex()

    /**
     * Moves the favourite [key] [delta] places along [shown] (HOME's Favourites row). Presses are applied one after the
     * other against the stored order, so a quick run of presses all count.
     */
    fun moveFavourite(key: String, delta: Int, shown: List<String>) {
        scope.launch {
            favouriteMoves.withLock {
                FavouriteOrder.move(dao.favouriteKeys(), shown, key, delta)?.let { dao.setFavouriteOrder(it) }
            }
        }
    }

    /** Adds [key] to the collection called [name], creating it if there's none by that name (any case). */
    fun addToNewCollection(name: String, key: String?) {
        val clean = name.trim().takeIf { it.isNotEmpty() } ?: return
        scope.launch {
            val id = dao.collectionNamed(clean) ?: dao.insertCollection(CollectionEntity(name = clean, createdAt = System.currentTimeMillis()))
            if (key != null) dao.addToCollection(CollectionItemEntity(id, key, System.currentTimeMillis()))
        }
    }

    fun toggleInCollection(id: Long, key: String) {
        scope.launch {
            if (dao.inCollection(id, key) > 0) dao.removeFromCollection(id, key)
            else dao.addToCollection(CollectionItemEntity(id, key, System.currentTimeMillis()))
        }
    }

    fun renameCollection(id: Long, name: String) {
        val clean = name.trim().takeIf { it.isNotEmpty() } ?: return
        scope.launch { dao.renameCollection(id, clean) }
    }

    fun deleteCollection(id: Long) {
        scope.launch { dao.deleteCollection(id) }
    }

    // --- internals (call with [lock] held) -------------------------------------------------------

    private suspend fun refreshAppsLocked() {
        val pm = app.packageManager
        val now = System.currentTimeMillis()
        val apps = launcherActivities(pm)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName.isUserFacingApp(it) }
            .map { info ->
                val title = pm.getApplicationLabel(info).toString()
                val pkg = runCatching { pm.getPackageInfo(info.packageName, 0) }.getOrNull()
                GameEntity(
                    platformId = PlatformCatalog.ANDROID,
                    kind = GameKind.APP,
                    locator = info.packageName,
                    title = title,
                    sortTitle = TitleCleaner.sortKey(title),
                    sizeBytes = 0,
                    modifiedAt = pkg?.lastUpdateTime ?: 0,
                    addedAt = pkg?.firstInstallTime ?: now,
                    isGame = AppClassifier.isGameLike(info),
                )
            }
        dao.replaceGames(PlatformCatalog.ANDROID, GameKind.APP, apps)
    }

    /**
     * PC games from Moonlight (root read) plus games pinned from Moonlight with "Create shortcut", merged so none is
     * listed twice; other apps' pinned shortcuts go to the Shortcuts tab. Unreadable (no root, not home app): keep
     * what was there; Moonlight uninstalled: clear its games.
     */
    private suspend fun refreshMoonlightLocked() {
        val pinned = PinnedShortcuts.all(app)
        val pinnedMoonlight = pinned.orEmpty().mapNotNull(PinnedShortcuts::asMoonlightApp)
        MoonlightSource.register(pinnedMoonlight)
        val streams = if (!MoonlightSource.installed(app)) emptyList() else {
            val now = System.currentTimeMillis()
            // Counted per attempt, not per success: without root every attempt fails, and each one costs su calls.
            val fresh = if (now - lastMoonlightRead < MOONLIGHT_REREAD_MS) null
                else { lastMoonlightRead = now; MoonlightSource.read(app) }
            val read = fresh?.map { it.locator to it.title }
                ?: dao.games(PlatformCatalog.MOONLIGHT, GameKind.STREAM).map { it.locator to it.title }
            (read + pinnedMoonlight.map { it.locator to it.title }).distinctBy { it.first }
        }
        dao.replaceGames(
            PlatformCatalog.MOONLIGHT, GameKind.STREAM,
            streams.map { (locator, title) ->
                GameEntity(
                    platformId = PlatformCatalog.MOONLIGHT, kind = GameKind.STREAM, locator = locator, title = title,
                    // addedAt 0: Moonlight rewrites its cache on every refresh, so it isn't an arrival date.
                    sortTitle = TitleCleaner.sortKey(title), sizeBytes = 0, modifiedAt = 0, addedAt = 0,
                )
            },
        )
        if (pinned == null) return
        val now = System.currentTimeMillis()
        val old = dao.games(PlatformCatalog.SHORTCUTS, GameKind.SHORTCUT).associateBy { it.locator }
        dao.replaceGames(
            PlatformCatalog.SHORTCUTS, GameKind.SHORTCUT,
            pinned.filter { PinnedShortcuts.asMoonlightApp(it) == null }.map {
                GameEntity(
                    platformId = PlatformCatalog.SHORTCUTS, kind = GameKind.SHORTCUT, locator = it.locator, title = it.label,
                    sortTitle = TitleCleaner.sortKey(it.label), sizeBytes = 0, modifiedAt = 0,
                    addedAt = old[it.locator]?.addedAt ?: now,
                )
            },
        )
    }

    /** User-installed (or updated system) apps, minus Lighthouse's own builds. */
    private fun String.isUserFacingApp(info: ApplicationInfo): Boolean {
        if (startsWith("io.cttech.lighthouse")) return false
        val system = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
        val updatedSystem = info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
        return !system || updatedSystem
    }

    private suspend fun detectSourcesLocked() {
        // 0.2.0-rc10 gave Peanuts Native's .nup games a tab of their own; their folders are Switch folders now.
        dao.sources().filter { it.platformId == "peanuts" }.forEach { dao.updateSource(it.copy(platformId = "switch")) }
        val found = FolderDetector.detect(storageRoots())
        dao.insertSources(found.map { SourceEntity(platformId = it.platformId, path = it.dir.absolutePath, autoDetected = true) })
        // Earlier versions auto-detected app install folders (GameNative's own game folder) as shortcut folders.
        dao.sources().filter { it.autoDetected && FolderDetector.isAppInstallDir(File(it.path)) }.forEach { dao.deleteSource(it.id) }
    }

    private suspend fun scanAllRomsLocked() {
        val byPlatform = activeSources().groupBy { it.platformId }
        // A fresh library's games all arrive at once: date them by their files, or Recently added is all of them.
        val firstScan = dao.allGames().none { it.kind == GameKind.ROM }
        // ROMs of a platform Lighthouse no longer has (0.2.0-rc10's Peanuts tab) would otherwise stay on HOME.
        dao.allGames().filter { it.kind == GameKind.ROM && PlatformCatalog.byId(it.platformId) == null }.map { it.id }
            .takeIf { it.isNotEmpty() }?.let { dao.deleteGames(it) }
        // Every ROM platform, even without folders: a platform whose last folder was removed must empty out.
        val moved = HashMap<String, String>()
        for (def in PlatformCatalog.all) {
            if (def.id != PlatformCatalog.ANDROID) moved += scanPlatformLocked(def.id, byPlatform[def.id].orEmpty(), datedByFile = firstScan)
        }
        moveDataLocked(moved)
        watcher.watch(byPlatform.mapValues { (_, s) -> s.map { File(it.path) } })
    }

    private suspend fun activeSources() = dao.sources().filter { !it.ignored }

    /**
     * A game found for the first time is added now, not when its file was last changed: copying keeps a file's old date,
     * so a game copied over today could count as months old and never be in Recently added. [datedByFile]: the first
     * scan of a new library, whose games are dated by their files instead.
     *
     * Games in a folder that's offline are kept as they are. Returns old -> new keys of games now listed by another file
     * (moved to another folder, or a playlist in place of its first disc): the same game, so it isn't new either.
     */
    private suspend fun scanPlatformLocked(platformId: String, sources: List<SourceEntity>, datedByFile: Boolean = false): Map<String, String> {
        val def = PlatformCatalog.byId(platformId) ?: return emptyMap()
        val paths = sources.map { it.path }
        val roms = RomScanner.scan(def, paths.map(::File).filter { it.isDirectory })
        // Checked after the scan: a card pulled out during it would otherwise read as its games being deleted.
        val offline = paths.filter(::offlineNow)
        away.update { a -> a.copy(folders = (a.folders.filterNot { it in paths } + offline).distinct()) }
        val existing = dao.games(platformId, GameKind.ROM)
        val known = existing.mapTo(HashSet()) { it.locator }
        val found = roms.mapTo(HashSet()) { it.path }
        val kept = existing.filter { it.locator !in found && it.isIn(offline) }
        val gone = existing.filter { it.locator !in found && !it.isIn(offline) && it.sortTitle.isNotBlank() }.associateBy { it.sortTitle }
        val replaces = roms.filter { it.path !in known }.mapNotNull { rom -> gone[rom.sortKey]?.let { rom.path to it } }.toMap()
        val now = System.currentTimeMillis()
        dao.replaceGames(
            platformId, GameKind.ROM,
            roms.map {
                GameEntity(
                    platformId = platformId, kind = GameKind.ROM, locator = it.path, title = it.title,
                    sortTitle = it.sortKey, sizeBytes = it.sizeBytes, modifiedAt = it.modifiedAt,
                    addedAt = replaces[it.path]?.addedAt ?: if (datedByFile) it.modifiedAt.coerceAtMost(now) else now,
                )
            } + kept,
        )
        if (platformId == PlatformCatalog.GAMENATIVE) locatePcGamesLocked()
        return replaces.entries.associate { (path, old) -> old.key to gameKey(platformId, path) }
    }

    /** GameNative shortcuts whose game was last seen on storage that isn't one of [mounted]. */
    private fun installsNotIn(mounted: List<File>): Set<String> {
        val paths = mounted.mapTo(HashSet<Any?>()) { it.absolutePath }
        return installs.all.filterValues { it !in paths }.keys
    }

    /** Notes which storage GameNative's Steam games are on, and which of them are on a card that's out. */
    private suspend fun locatePcGamesLocked() {
        val ids = dao.games(PlatformCatalog.GAMENATIVE, GameKind.ROM).filter { it.locator.endsWith(".steam", ignoreCase = true) }
            .mapNotNull { g -> runCatching { File(g.locator).readIdText() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { g.locator to it } }.toMap()
        val read = storageRoots().mapNotNull { root -> PcInstalls.steamIds(root)?.let { root.absolutePath to it } }.toMap()
        // Asked again after reading: a card pulled out meanwhile would otherwise read as its games being uninstalled.
        val mounted = storageRoots().mapTo(HashSet()) { it.absolutePath }
        val before = installs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        val now = PcInstalls.locate(ids, before, read.filterKeys { it in mounted })
        if (now != before) installs.edit().clear().apply { now.forEach { (file, root) -> putString(file, root) } }.apply()
        away.update { a -> a.copy(installs = now.filterValues { it !in mounted }.keys) }
    }

    /**
     * Favourites, play time, covers and so on follow their game to its new file: the games in [replaced], and any whose
     * file isn't here but is under the same name in another folder (moved, on a new card, or added after a restore).
     */
    private suspend fun moveDataLocked(replaced: Map<String, String>) {
        val offline = away.value.folders
        val here = dao.allGames().filterNot { it.isIn(offline) }.mapTo(HashSet()) { it.key }
        val matcher = KeyMatcher(here)
        val moves = HashMap(replaced)
        for (key in dao.userDataKeys() + otherGameData?.keys().orEmpty()) {
            if (key !in here && key !in moves) matcher.moved(key)?.let { moves[key] = it }
        }
        if (moves.isEmpty()) return
        // The database last: if this stops halfway, the next scan finds the same moves again.
        otherGameData?.move(moves)
        dao.moveKeys(moves)
        Log.i(TAG, "moved the data of ${moves.size} games to their new files")
    }

    private fun GameEntity.isIn(folders: List<String>) = kind == GameKind.ROM && folders.any { locator == it || locator.startsWith("$it/") }

    private fun offlineNow(path: String): Boolean = isOffline?.invoke(path) ?: folderOffline(path)

    /** A deleted folder on storage that's there isn't offline: its games are gone. While storage starts, it may just not be there yet. */
    private fun folderOffline(path: String): Boolean = folderIsOffline(path, storageRoots().map { it.absolutePath }) { p ->
        File(p).let { if (it.exists()) it.list() != null else !away.value.starting }
    }

    /** File events arrive in bursts (a copy fires many); wait for quiet, then rescan that platform only. */
    private fun scheduleRescan(platformId: String) {
        pendingRescans[platformId]?.cancel()
        pendingRescans[platformId] = scope.launch {
            delay(1_500)
            lock.withLock {
                val sources = activeSources()
                moveDataLocked(scanPlatformLocked(platformId, sources.filter { it.platformId == platformId }))
                watcher.watch(sources.groupBy { it.platformId }.mapValues { (_, s) -> s.map { File(it.path) } })
                Log.i(TAG, "rescanned $platformId after file change")
            }
            // A game added while HOME is open gets its own cover image, or the cover offer, straight away.
            runAfterScan()
        }
    }

    private fun volumeSpace(): List<VolumeSpace> =
        app.getSystemService(StorageManager::class.java).storageVolumes
            .filter { it.state == android.os.Environment.MEDIA_MOUNTED }
            .mapNotNull { v ->
                val dir = v.directory ?: return@mapNotNull null
                VolumeSpace(if (v.isPrimary) "Internal" else if (v.isRemovable) "SD" else v.getDescription(app), dir.freeSpace)
            }

    /** Mounted storage volumes (internal, SD…); also where user themes and covers are looked up. */
    fun storageRoots(): List<File> = roots?.invoke() ?: mountedVolumes()

    private fun mountedVolumes(): List<File> =
        app.getSystemService(StorageManager::class.java).storageVolumes
            .filter { it.state == android.os.Environment.MEDIA_MOUNTED }
            .mapNotNull { it.directory }

    private fun launcherActivities(pm: PackageManager): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
        }
    }

    private companion object {
        const val TAG = "LighthouseLibrary"
        /** Moonlight's game lists change rarely; rereading them costs two root calls. */
        const val MOONLIGHT_REREAD_MS = 5 * 60_000L
    }
}

/** Per-game data kept outside the database: per-game emulators, typed names, downloaded game info. */
interface OtherGameData {
    suspend fun keys(): Set<String>
    /** [moves]: old key -> new key. */
    suspend fun move(moves: Map<String, String>)
}

/**
 * Whether the folder [path] is out of reach rather than gone: on a volume that isn't in [mounted], or there but not
 * readable ([readable] is false; a failing card).
 */
internal fun folderIsOffline(path: String, mounted: List<String>, readable: (String) -> Boolean): Boolean {
    val volume = VOLUME.find(path)?.value
    return (volume != null && mounted.none { it.trimEnd('/') == volume }) || !readable(path)
}

private val VOLUME = Regex("^/storage/(emulated/\\d+|[^/]+)")

internal fun onInternalStorage(path: String): Boolean = path.startsWith("/storage/emulated/")

/** Within minutes of a boot, or internal storage isn't mounted yet (it waits for the screen lock's PIN, however long that takes). */
private fun deviceJustBooted(app: Application): Boolean =
    android.os.SystemClock.elapsedRealtime() < 3 * 60_000 ||
        app.getSystemService(StorageManager::class.java).primaryStorageVolume.state != android.os.Environment.MEDIA_MOUNTED

data class VolumeSpace(val label: String, val freeBytes: Long)
data class ScanInfo(val volumes: List<VolumeSpace> = emptyList(), val lastScanAt: Long = 0)
