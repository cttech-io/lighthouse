package io.cttech.lighthouse.ui.home

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.cttech.lighthouse.LighthouseApp
import io.cttech.lighthouse.data.db.GameEntity
import io.cttech.lighthouse.data.db.GameKind
import io.cttech.lighthouse.data.db.gameKey
import io.cttech.lighthouse.launch.GameLauncher
import io.cttech.lighthouse.launch.LaunchProfile
import io.cttech.lighthouse.launch.LaunchResult
import io.cttech.lighthouse.library.Disc
import io.cttech.lighthouse.library.Discs
import io.cttech.lighthouse.library.PlatformCatalog
import kotlinx.coroutines.launch
import io.cttech.lighthouse.library.ScanInfo
import io.cttech.lighthouse.ui.settings.LibrarySettingsModel
import io.cttech.lighthouse.ui.settings.orderedPlatforms
import io.cttech.lighthouse.model.HomeItem
import io.cttech.lighthouse.model.HomeRow
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.model.HomeLayout
import io.cttech.lighthouse.model.HomeTab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.map
import java.util.Locale

/** A game's emulator choice: the [installed] ones, the platform's ([platformDefault]) and the game's own ([chosen], if any). */
data class EmulatorChoices(val installed: List<LaunchProfile>, val platformDefault: LaunchProfile, val chosen: LaunchProfile?) {
    /** The one its next launch uses. */
    val active: LaunchProfile get() = chosen ?: platformDefault
}

data class HomeState(
    val tabs: List<HomeTab> = listOf(HomeTab.Home),
    val homeRows: List<HomeRow> = emptyList(),
    /** Hidden items, listed in Settings so they can be unhidden. */
    val hidden: List<Game> = emptyList(),
    /** Keys of every Android app Lighthouse has in its library (hidden or not), and of everything hidden: the app drawer's Hide / Unhide. */
    val libraryAppKeys: Set<String> = emptySet(),
    val hiddenKeys: Set<String> = emptySet(),
    /** e.g. "31 games · 14 apps · SD 87 GB free · Internal 52 GB free · scanned 14:05" */
    val statusLine: String = "",
    val selectedTab: Int = 0,
    val favourites: Set<String> = emptySet(),
    /** Keys of everything launched from Lighthouse at least once: Search's "Played" filter. */
    val played: Set<String> = emptySet(),
    /** The user's collections, for the game menu's "Collections" and Settings. */
    val collections: List<io.cttech.lighthouse.model.GameCollection> = emptyList(),
    val gamesByTab: Map<String, List<Game>> = emptyMap(),
    /** +1 / -1: direction of the last tab move, for the slide animation (survives wrap-around). */
    val tabDirection: Int = 1,
    /** Show the "grant All files access" prompt (sideload flavour, not yet granted, not dismissed). */
    val showAccessPrompt: Boolean = false,
    val loaded: Boolean = false,
) {
    val currentTab: HomeTab get() = tabs[selectedTab.coerceIn(0, tabs.lastIndex)]

    fun gamesFor(tab: HomeTab): List<Game> = gamesByTab[tab.key].orEmpty()

    /** Everything on the shelves (not hidden items or hidden platforms), for Search. */
    val library: List<Game> get() = gamesByTab.values.flatten()

    /** Index of the remembered game ([mem]); if it has gone (deleted), its old position, clamped. */
    fun focusIndexFor(tab: HomeTab, mem: FocusMemory?): Int {
        val games = gamesFor(tab)
        if (mem == null) return 0
        val byKey = games.indexOfFirst { it.key == mem.gameKey }
        return if (byKey >= 0) byKey else mem.index.coerceIn(0, (games.size - 1).coerceAtLeast(0))
    }
}

/** Remembered by game, not position, so games sorting in ahead of you don't move your selection. */
data class FocusMemory(val gameKey: String, val index: Int)

private data class UiPrefs(
    /** null until the user picks a tab: then we start on Favs if it has anything, else the first tab with games. */
    val selectedKey: String? = null,
    val tabDirection: Int = 1,
    val hasAccess: Boolean = true,
    val accessDismissed: Boolean = false,
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as LighthouseApp).repository
    private val settings = (app as LighthouseApp).settings
    private val launcher = GameLauncher(app, { platformId -> settings.emulatorChoice[platformId] }, { key -> settings.gameEmulators[key] }, { repo.storageStarting.value })

    private val _launchIssue = MutableStateFlow<LaunchResult?>(null)
    /** A launch that didn't start (missing emulator, permission, core…), shown as a dialog with a fix. */
    val launchIssue: StateFlow<LaunchResult?> = _launchIssue

    fun launch(game: Game) {
        if (launching) return // A pressed again while root or the emulator is still being checked
        launching = true
        viewModelScope.launch {
            try {
                val discs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { game.path?.let { Discs.of(File(it)) }.orEmpty() }
                if (discs.isEmpty()) start(game)
                else {
                    _optionsFor.value = null
                    val last = settings.lastDiscs[game.key]
                    _discsFor.value = DiscChoice(game, discs, discs.firstOrNull { it.file.name == last })
                }
            } finally { launching = false }
        }
    }

    private var launching = false

    /** [last]: the disc played last time, which the pop-up opens on. */
    data class DiscChoice(val game: Game, val discs: List<Disc>, val last: Disc?)

    private val _renameFor = MutableStateFlow<Game?>(null)
    /** Game being given another name (from its game menu). */
    val renameFor: StateFlow<Game?> = _renameFor
    fun openRename(game: Game) { _optionsFor.value = null; _renameFor.value = game }
    fun closeRename() { _renameFor.value = null }
    /** Null: its own name again. */
    fun rename(game: Game, title: String?) { settings.renameGame(game.key, title?.takeIf { it.trim() != game.lookupTitle }) }

    private val _discsFor = MutableStateFlow<DiscChoice?>(null)
    /** A game with several discs and no playlist is about to start: which disc? */
    val discsFor: StateFlow<DiscChoice?> = _discsFor
    fun closeDiscs() { _discsFor.value = null }

    fun playDisc(game: Game, disc: Disc) {
        _discsFor.value = null
        settings.rememberDisc(game.key, disc.file.name)
        play(game.copy(path = disc.file.path)) // still the same game: its favourite, play time and emulator
    }

    /** Starts [game]'s own file, without asking which disc. */
    private fun play(game: Game) {
        if (launching) return
        launching = true
        viewModelScope.launch { try { start(game) } finally { launching = false } }
    }

    private suspend fun start(game: Game) {
        when (val r = launcher.launch(game) { id -> !settings.coreHintShown(id) }) {
            is LaunchResult.Started -> { repo.recordLaunch(game.key); r.pkg?.let { repo.startSession(game.key, it) } }
            is LaunchResult.CoreUnchecked -> { settings.markCoreHintShown(r.profile.id); _launchIssue.value = r; pendingRetry = game }
            else -> { _launchIssue.value = r; pendingRetry = game }
        }
    }

    private var pendingRetry: Game? = null

    fun dismissLaunchIssue() { _launchIssue.value = null; pendingRetry = null }

    /** Root extra from the dialog: grant the emulator storage access, then retry the same game. */
    fun grantStorageAndRetry(pkg: String) {
        viewModelScope.launch {
            val game = pendingRetry
            if (launcher.grantStorageWithRoot(pkg) && game != null) { _launchIssue.value = null; play(game) }
            else _launchIssue.value = LaunchResult.Failed("Couldn't grant storage access with root. Use the app's settings instead.")
        }
    }

    /** "Play anyway" on the one-time core notice: the notice is already marked as shown, so this starts the game. */
    fun playPending() {
        val game = pendingRetry
        _launchIssue.value = null
        if (game != null) play(game)
    }

    fun openAppInfo(pkg: String) = launcher.openAppInfo(pkg)

    // Declared before [library]: its flow starts collecting straight away and reads this.
    private val sourceLabels = HashMap<String, String?>()

    /** The label of the app that pinned a shortcut, so a look-alike tile can't hide where it came from. */
    private fun shortcutSource(pkg: String): String? = sourceLabels.getOrPut(pkg) {
        runCatching { getApplication<Application>().packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() } }.getOrNull()
    }

    // --- Covers (Start menu) ----------------------------------------------------------------------
    private val coverService = (app as LighthouseApp).covers
    val covers = CoversController(app, coverService, settings, viewModelScope)
    val library = LibrarySettingsModel(app, repo, settings, launcher, viewModelScope, ::shortcutSource)
    /** Facts shown on the Settings page. */
    data class SettingsInfo(
        val network: Boolean = true,
        val storageAccess: Boolean = true,
        val rootAvailable: Boolean = false,
        /** su exists but refused Lighthouse (Magisk remembers that and won't prompt again). */
        val rootDenied: Boolean = false,
        /** Magisk 31.1+, which never prompts: apps are allowed ahead of time in its Superuser tab. */
        val rootGrantInManager: Boolean = false,
    )
    private val _settingsInfo = MutableStateFlow(SettingsInfo())
    val settingsInfo: StateFlow<SettingsInfo> = _settingsInfo

    /** [recheckRoot] asks su again instead of trusting a cached grant (Settings, and the Root extras switch). */
    fun refreshSettingsInfo(recheckRoot: Boolean = false) {
        viewModelScope.launch {
            _settingsInfo.value = SettingsInfo(
                network = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { coverService.hasNetwork() },
                storageAccess = repo.hasStorageAccess(),
                rootAvailable = io.cttech.lighthouse.system.Root.let { if (recheckRoot) it.recheck() else it.available() },
                rootDenied = io.cttech.lighthouse.system.Root.denied,
                rootGrantInManager = magiskWithoutPrompts(),
            )
        }
    }

    /** Magisk v31.1 (versionCode 31100) removed su request prompts; it also dropped hiding, so the package name is reliable. */
    private fun magiskWithoutPrompts(): Boolean = runCatching {
        androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
            getApplication<Application>().packageManager.getPackageInfo(ROOT_MANAGERS.first(), 0),
        ) >= 31100
    }.getOrDefault(false)

    /** Opens Magisk's app (its Superuser list is where a denial is undone); false if it isn't installed under its usual name. */
    fun openRootManager(): Boolean {
        val pm = getApplication<Application>().packageManager
        val pkg = ROOT_MANAGERS.firstOrNull { pm.getLaunchIntentForPackage(it) != null } ?: return false
        openApp(pkg)
        return true
    }

    // --- Game options (Start / long-press) ---------------------------------------------------------
    private val _optionsFor = MutableStateFlow<Game?>(null)
    /** Game whose options sheet is open (Start / long-press). */
    val optionsFor: StateFlow<Game?> = _optionsFor
    fun openOptions(game: Game) { _optionsFor.value = game }
    fun closeOptions() { _optionsFor.value = null }
    fun openCoverPicker(game: Game) { _optionsFor.value = null; covers.openPicker(game) }

    fun removeCover(game: Game) { covers.removeCover(game); _optionsFor.value = null }

    // --- Details page -------------------------------------------------------------------------------
    private val gameInfo = (app as LighthouseApp).gameInfo
    private val _detailsFor = MutableStateFlow<Game?>(null)
    /** Game whose details page is open (from its game menu). */
    val detailsFor: StateFlow<Game?> = _detailsFor
    fun openDetails(game: Game) { _optionsFor.value = null; _detailsFor.value = game }
    fun closeDetails() { _detailsFor.value = null }

    fun gameInfoSource(game: Game) = gameInfo.sourceFor(game)
    suspend fun gameInfoReady(game: Game) = gameInfo.isReady(game)
    fun gameInfoSizeMb(platformId: String) = gameInfo.downloadSizeMb(platformId)
    fun gameInfoNeedsDatabase(game: Game) = gameInfo.needsDatabase(game)
    suspend fun gameInfoCanTopUp(game: Game) = gameInfo.canTopUp(game)
    suspend fun gameInfoTypedName(game: Game) = gameInfo.typedName(game)
    suspend fun ownDescription(game: Game) = gameInfo.ownDescription(game)
    suspend fun setOwnDescription(game: Game, text: String) = gameInfo.setOwnDescription(game, text)
    suspend fun lookUpGameAs(game: Game, name: String) = gameInfo.lookUpAs(game, name)
    suspend fun findGameInfo(game: Game) = gameInfo.find(game)
    suspend fun fetchGameInfo(game: Game, onProgress: (Float) -> Unit) = gameInfo.fetch(game, onProgress)
    val gameInfoAutomatic get() = settings.gameInfoMode == io.cttech.lighthouse.system.GameInfoMode.Automatic

    /** Turning automatic game info on fetches what the library lacks straight away. */
    fun setGameInfoMode(mode: io.cttech.lighthouse.system.GameInfoMode) {
        settings.updateGameInfoMode(mode)
        if (mode == io.cttech.lighthouse.system.GameInfoMode.Automatic) {
            viewModelScope.launch { getApplication<LighthouseApp>().fetchAllGameInfo() }
        }
    }

    // --- Backgrounds, logos and screenshots -----------------------------------------------------------
    private val artStore = (app as LighthouseApp).artStore
    private val artService = (app as LighthouseApp).art
    val gameArt: StateFlow<Map<String, io.cttech.lighthouse.art.GameArt>> = artStore.art
    val artJob = artService.job
    init { viewModelScope.launch { artStore.load() } }

    fun answerArtOffer(yes: Boolean) = setArtMode(if (yes) io.cttech.lighthouse.system.ArtMode.Always else io.cttech.lighthouse.system.ArtMode.Never)

    /** Turning it on fetches what the library lacks straight away. */
    fun setArtMode(mode: io.cttech.lighthouse.system.ArtMode) {
        settings.updateArtMode(mode)
        if (mode == io.cttech.lighthouse.system.ArtMode.Always) findMissingArt(retry = false)
    }

    /** On the app's own time: leaving Settings or HOME doesn't stop it. */
    fun findMissingArt(retry: Boolean = true) { viewModelScope.launch { artService.findMissing(retry) } }
    suspend fun artSize(): Long = artStore.size()
    suspend fun deleteArt() = artStore.deleteAll()

    /** Downloaded game info, for Settings → Covers. */
    fun gameInfoDownloads() = gameInfo.downloaded()
    suspend fun deleteGameInfo() = gameInfo.deleteAll()

    /** The emulator the game opens in now (its own choice, else the platform's); null for apps and PC games. */
    fun emulatorName(game: Game): String? = game.path?.takeIf { game.packageName == null }?.let { path ->
        launcher.activeProfile(game.platformId, game.key, File(path).extension)?.first?.displayName
    }

    suspend fun lastPlayed(key: String): Long? = repo.plays.first().firstOrNull { it.gameKey == key }?.lastPlayedAt

    /** When each game was last started from Lighthouse, kept up to date (the list layout reads it on every move). */
    val lastPlayedAt: StateFlow<Map<String, Long>> = repo.plays.map { list -> list.associate { it.gameKey to it.lastPlayedAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val gameInfoChanges = gameInfo.changes

    // --- Game info for the list layout: read once per session and shared by every tab ---------------------------
    private val _gameInfos = MutableStateFlow<Map<String, io.cttech.lighthouse.metadata.GameInfo?>>(emptyMap())
    /**
     * Game key -> its stored game info (null: none), for games read so far. Reading a platform's info means
     * unpacking its whole database, so it's done once per session and kept, not again on every tab visit.
     */
    val gameInfos: StateFlow<Map<String, io.cttech.lighthouse.metadata.GameInfo?>> = _gameInfos
    /** Game key -> the store's change count when it was read; older ones are read again (still shown meanwhile). */
    private val infoReadAt = HashMap<String, Int>()
    private val infoLock = kotlinx.coroutines.sync.Mutex()

    /** Reads, in the background, the info for [games] not read yet or out of date, [first] first. */
    fun loadGameInfo(games: List<Game>, first: Game? = null) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val version = gameInfo.changes.value
            val batch = HashMap<String, io.cttech.lighthouse.metadata.GameInfo?>()
            var read = 0
            for (g in (listOfNotNull(first) + games).distinctBy { it.key }) {
                // One game per turn of the lock (it's first come, first served): a tab opened while the whole
                // library is being read waits for one game at most, not for the rest of the library.
                infoLock.withLock {
                    if (infoReadAt[g.key] == version) return@withLock
                    batch[g.key] = gameInfo.find(g)
                    infoReadAt[g.key] = version
                    read++
                }
                // The first (focused) game at once, then every hundred: big libraries fill in as they go.
                if (batch.isNotEmpty() && (read == 1 || batch.size >= 100)) { val done = HashMap(batch); _gameInfos.update { it + done }; batch.clear() }
            }
            if (batch.isNotEmpty()) _gameInfos.update { it + batch }
        }
    }

    // --- Per-game emulator ----------------------------------------------------------------------------
    private val _emulatorFor = MutableStateFlow<Game?>(null)
    /** Game whose "Emulator" pop-up is open (from its game menu). */
    val emulatorFor: StateFlow<Game?> = _emulatorFor
    fun openEmulatorPicker(game: Game) { _optionsFor.value = null; _emulatorFor.value = game }
    fun closeEmulatorPicker() { _emulatorFor.value = null }

    /** What the game's Emulator row and pop-up show; null when there's nothing to choose (fewer than two installed). */
    fun emulatorChoices(game: Game): EmulatorChoices? {
        if (game.path == null) return null // apps, Moonlight and shortcuts start themselves
        val extension = File(game.path).extension // a .nup only ever opens in Peanuts Native, so it has no choice
        val installed = launcher.installedProfiles(game.platformId, extension).map { it.first }.takeIf { it.size > 1 } ?: return null
        val platformDefault = launcher.activeProfile(game.platformId, extension = extension)?.first ?: return null
        val chosen = settings.gameEmulators[game.key]?.let { id -> installed.firstOrNull { it.id == id } }
        return EmulatorChoices(installed, platformDefault, chosen)
    }

    /** [profileId] null: back to the platform's emulator (Settings → Emulators). */
    fun setGameEmulator(game: Game, profileId: String?) = settings.updateGameEmulator(game.key, profileId)

    // --- Reordering favourites -----------------------------------------------------------------------
    private val _movingFavourite = MutableStateFlow<String?>(null)
    /** Key of the favourite being moved along HOME's Favourites row (◀ ▶ move it, A or B puts it down), if any. */
    val movingFavourite: StateFlow<String?> = _movingFavourite

    private fun favouritesRow(): List<String> =
        state.value.homeRows.firstOrNull { it.id == FAVOURITES_ROW }?.items?.map { it.key }.orEmpty()

    /** Whether the game menu offers "Move in Favourites": the game is on HOME's Favourites row, with another to pass. */
    fun canMoveFavourite(game: Game): Boolean = favouritesRow().let { game.key in it && it.size > 1 }

    /** Closes the game menu and picks the card up on HOME's Favourites row (from any tab). */
    fun startMovingFavourite(game: Game) {
        _optionsFor.value = null
        rememberFocus(HomeTab.Home, FocusMemory("$FAVOURITES_ROW|${game.key}", 0))
        prefs.update { it.copy(selectedKey = HomeTab.Home.key, tabDirection = -1) }
        _movingFavourite.value = game.key
    }

    fun moveFavourite(delta: Int) {
        val key = _movingFavourite.value ?: return
        repo.moveFavourite(key, delta, favouritesRow())
    }

    fun finishMovingFavourite() { _movingFavourite.value = null }

    // --- Collections ---------------------------------------------------------------------------------
    private val _collectionsFor = MutableStateFlow<Game?>(null)
    /** Game whose "Collections" pop-up is open (from its game menu). */
    val collectionsFor: StateFlow<Game?> = _collectionsFor
    fun openCollections(game: Game) { _optionsFor.value = null; _collectionsFor.value = game }
    fun closeCollections() { _collectionsFor.value = null }
    fun toggleInCollection(collectionId: Long, game: Game) = repo.toggleInCollection(collectionId, game.key)
    /** A new collection (or the existing one with that name), with [game] in it when given. */
    fun createCollection(name: String, game: Game? = null) = repo.addToNewCollection(name, game?.key)
    fun renameCollection(id: Long, name: String) = repo.renameCollection(id, name)

    /** Deletes the collection (its games stay in the library) and forgets its HOME row's place. */
    fun deleteCollection(id: Long) {
        val section = io.cttech.lighthouse.model.collectionSectionId(id)
        repo.deleteCollection(id)
        settings.updateHomeSectionOrder(settings.homeSectionOrder - section)
        if (section in settings.hiddenHomeSections) settings.setHomeSectionHidden(section, false)
    }

    // --- Themes ------------------------------------------------------------------------------------
    private val themeRepo = io.cttech.lighthouse.theme.ThemeRepository(app)
    private val _themes = MutableStateFlow<List<io.cttech.lighthouse.theme.LhTheme>>(emptyList())
    /** Bundled + user themes (Lighthouse/themes/<id>/theme.json), reloaded on every resume. */
    val themes: StateFlow<List<io.cttech.lighthouse.theme.LhTheme>> = _themes

    fun reloadThemes() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { _themes.value = themeRepo.loadAll(repo.storageRoots()) }
    }

    // --- Your touches (own wallpaper, dim, accent) --------------------------------------------------
    val wallpapers = io.cttech.lighthouse.theme.Wallpapers(app)

    /** Images in Lighthouse/wallpapers/ on the device's storage. */
    suspend fun wallpapersFound(): List<java.io.File> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { wallpapers.found(repo.storageRoots()) }

    /** Copies the picked image in and uses it. False if it couldn't be read as an image. */
    suspend fun useWallpaper(uri: android.net.Uri): Boolean = wallpapers.import(uri)?.also { settings.updateWallpaperFile(it) } != null

    suspend fun useWallpaper(file: java.io.File): Boolean = wallpapers.import(file)?.also { settings.updateWallpaperFile(it) } != null

    fun clearWallpaper() {
        settings.updateWallpaperFile(null)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { wallpapers.keepOnly(null) }
    }

    fun resetThemeCustom() {
        clearWallpaper()
        settings.resetThemeCustom()
    }

    /**
     * Saves [theme] (the current theme with the user's touches) as their own theme in Lighthouse/themes/ and switches
     * to it, with the touches cleared since the theme now holds them. Returns its name, or null if it couldn't be saved.
     */
    suspend fun saveCustomTheme(theme: io.cttech.lighthouse.theme.LhTheme): String? {
        if (!repo.hasStorageAccess()) return null
        val name = if (theme.userTheme && theme.name.startsWith("My ")) theme.name else "My ${theme.name}"
        val taken = _themes.value.map { it.id }.toSet()
        val root = android.os.Environment.getExternalStorageDirectory()
        val id = wallpapers.saveAsTheme(theme, name, root, taken) ?: return null
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { themeRepo.loadAll(repo.storageRoots()) }
        _themes.value = loaded
        val saved = loaded.firstOrNull { it.id == id } ?: return null
        settings.updateTheme(saved.id)
        resetThemeCustom()
        return saved.name
    }

    fun rescanLibrary() = repo.refreshAll(force = true)

    fun openApp(pkg: String) {
        getApplication<Application>().packageManager.getLaunchIntentForPackage(pkg)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let {
                repo.closeSessions(pkg) // an emulator opened by itself may play anything: not the last game's time
                runCatching { getApplication<Application>().startActivity(it) }
                    .onFailure { e -> _launchIssue.value = LaunchResult.Failed("Couldn't open this app: ${e.message}") }
            }
    }
    private val prefs = MutableStateFlow(UiPrefs(hasAccess = repo.hasStorageAccess()))

    private val _focus = MutableStateFlow<Map<String, FocusMemory>>(emptyMap())
    /**
     * Last focused game per tab, so switching tabs (or a rescan) returns you to the same game. Not part of [state]:
     * it changes on every D-pad press, and only the shelf on screen needs it.
     */
    val focus: StateFlow<Map<String, FocusMemory>> = _focus

    private fun rememberFocus(tab: HomeTab, mem: FocusMemory) = _focus.update { if (it[tab.key] == mem) it else it + (tab.key to mem) }

    private data class LibrarySnapshot(
        val games: List<GameEntity>,
        val covers: Map<String, String>,
        val hidden: Set<String>,
        val collections: List<io.cttech.lighthouse.model.GameCollection>,
        val offline: Set<String>,
    )

    /** Games with covers, hidden keys and collections; re-emits when tab/emulator/"counts as game" settings change. */
    private val gamesAndCovers = combine(repo.library, repo.coverPaths, repo.hidden, repo.collections, settings.changes) { g, c, h, cs, _ ->
        LibrarySnapshot(g.games, c, h.toSet(), cs, g.offline)
    }

    /** The shelves and rows: goes through every game, so only when the library itself changes. [state] adds the tab. */
    private val shelves = combine(gamesAndCovers, repo.favourites, repo.plays, repo.scanInfo) { (allGames, covers, hiddenKeys, collections, offline), favKeys, plays, scan ->
        val hiddenTabs = settings.hiddenTabs
        // Hidden items, and everything on a hidden platform, stay out of the shelves (the app drawer still has apps).
        val games = allGames.filter { it.key !in hiddenKeys && it.platformId !in hiddenTabs }
        val titles = settings.gameTitles
        val hiddenUi = allGames.filter { it.key in hiddenKeys }.map { it.toUi(settings.gameOverrides, ::shortcutSource).named(titles) }
        val ui = games.map { it.toUi(settings.gameOverrides, ::shortcutSource).copy(coverPath = covers[it.key], offline = it.key in offline).named(titles) }
            // The database sorts by the games' own names; renamed ones go where their new name belongs.
            .let { list ->
                if (list.none { it.originalTitle != null }) return@let list
                val sortTitles = games.associate { it.key to it.sortTitle }
                list.sortedBy { if (it.originalTitle != null) io.cttech.lighthouse.library.TitleCleaner.sortKey(it.title) else sortTitles.getValue(it.key) }
            }
        val byPlatform = ui.groupBy { it.platformId }
        val byKey = ui.associateBy { it.key }
        val platformTabs = orderedPlatforms(settings)
            .filter { it.id !in hiddenTabs && (it.id == PlatformCatalog.ANDROID || byPlatform[it.id].orEmpty().isNotEmpty()) }
            .map { HomeTab.PlatformTab(it) }
        val tabs = listOf(HomeTab.Home) + platformTabs
        val gamesByTab = buildMap {
            platformTabs.forEach { put(it.key, byPlatform[it.platform.id].orEmpty()) }
        }
        val homeRows = buildHomeRows(
            tabs = tabs,
            byKey = byKey,
            byPlatform = byPlatform,
            favKeys = favKeys,
            // Only things you play: ROMs and game-like apps (not Bitwarden & co.).
            recentlyPlayed = plays.map { it.gameKey }.filter { key -> byKey[key]?.isGame == true },
            // Games only, as Continue playing: an app counts if it's game-like or you marked it as a game.
            recentlyAdded = games.filter { System.currentTimeMillis() - it.addedAt < RECENT_WINDOW_MS }
                .sortedByDescending { it.addedAt }.map { it.key }.filter { key -> byKey[key]?.isGame == true },
            order = io.cttech.lighthouse.system.withCollections(settings.homeSectionOrder, collections.map { it.sectionId }),
            hidden = settings.hiddenHomeSections,
            collections = collections,
        )
        HomeState(
            tabs = tabs,
            homeRows = homeRows,
            hidden = hiddenUi,
            libraryAppKeys = allGames.filter { it.platformId == PlatformCatalog.ANDROID }.mapTo(HashSet()) { it.key },
            hiddenKeys = hiddenKeys,
            statusLine = statusLine(games, scan),
            favourites = favKeys.toSet(),
            played = plays.mapTo(HashSet()) { it.gameKey },
            collections = collections,
            gamesByTab = gamesByTab,
            loaded = true,
        )
    }

    val state: StateFlow<HomeState> = combine(shelves, prefs) { lib, p ->
        lib.copy(
            // Home always has something (at least the Platforms row), so it is the natural starting tab.
            selectedTab = lib.tabs.indexOfFirst { it.key == (p.selectedKey ?: HomeTab.Home.key) }.coerceAtLeast(0),
            tabDirection = p.tabDirection,
            showAccessPrompt = !p.hasAccess && !p.accessDismissed && repo.storageAccessIntent() != null,
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default) // build state off the main thread
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeState())

    // --- Backup and restore (Settings → System) ----------------------------------------------------

    private val backups = (app as LighthouseApp).backups

    /** What the Backup rows show: work in progress, the last result, and the backups found on the device. */
    data class BackupState(
        val busy: String? = null,
        val message: String? = null,
        val found: List<io.cttech.lighthouse.backup.Backups.Found> = emptyList(),
        val listed: Boolean = false,
    )

    private val _backup = MutableStateFlow(BackupState())
    val backup: StateFlow<BackupState> = _backup

    fun refreshBackups() {
        viewModelScope.launch {
            val found = runCatching { backups.list() }.getOrDefault(emptyList())
            _backup.update { it.copy(found = found, listed = true) }
        }
    }

    fun backUpNow() {
        if (_backup.value.busy != null) return
        _backup.update { it.copy(busy = "Saving…", message = null) }
        viewModelScope.launch {
            val result = runCatching { backups.backUp() }
            val message = result.fold(
                { "Saved: ${it.name} in ${it.parentFile?.path.orEmpty().removePrefix("/storage/emulated/0/").removePrefix("/storage/emulated/0")}" },
                { "Couldn't save the backup: ${it.message ?: it.javaClass.simpleName}" },
            )
            _backup.update { it.copy(busy = null, message = message) }
            refreshBackups()
        }
    }

    /** Restores [found], then restarts Lighthouse so everything is read again; [beforeRestart] runs once it has worked. */
    fun restoreBackup(found: io.cttech.lighthouse.backup.Backups.Found, beforeRestart: () -> Unit = {}) {
        if (_backup.value.busy != null || found.newer) return
        _backup.update { it.copy(busy = "Restoring…", message = null) }
        viewModelScope.launch {
            runCatching { backups.restore(found.file) }
                .onSuccess { r ->
                    val missing = if (r.missing == 0) "" else " ${r.missing} of its ${r.games} games aren't on this device; they'll pick up their data if they're added with the same file name."
                    _backup.update { it.copy(busy = "Restored. Restarting…") }
                    beforeRestart()
                    // Straight away: until the restart, the screens still show the old setup. What the restore did is
                    // said once Lighthouse is back.
                    val failed = if (r.failed.isEmpty()) "" else " Couldn't restore: ${r.failed.joinToString(", ")}."
                    settings.setStartMessage("Backup restored.$failed$missing")
                    io.cttech.lighthouse.RestartActivity.restart(getApplication())
                }
                .onFailure { e -> _backup.update { it.copy(busy = null, message = "Couldn't restore it: ${e.message ?: e.javaClass.simpleName}. Nothing was changed.") } }
        }
    }

    /** Called from Activity.onResume: re-check permission (it may have just been granted) and rescan. */
    fun onResume() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { backups.backUpIfDue() }
        repo.updateSessions()
        reloadThemes()
        prefs.update { it.copy(hasAccess = repo.hasStorageAccess()) }
        repo.refreshAll()
    }

    fun storageAccessIntent(): Intent? = repo.storageAccessIntent()

    fun dismissAccessPrompt() = prefs.update { it.copy(accessDismissed = true) }

    private val _homePresses = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Fires when the Home button is pressed while Lighthouse is already the foreground home app. */
    val homePresses: kotlinx.coroutines.flow.SharedFlow<Unit> = _homePresses

    /** Home button: back to the HOME tab, top-left item (or where you were, per Settings → Controls). */
    fun onHomePressed() {
        val keepPlace = settings.homeButton == io.cttech.lighthouse.system.HomeButtonAction.LastPosition
        if (!keepPlace) _focus.update { it - HomeTab.Home.key }
        prefs.update { it.copy(selectedKey = HomeTab.Home.key, tabDirection = -1) }
        _homePresses.tryEmit(Unit)
    }

    /** Moves one tab left/right, wrapping around like a console shelf. */
    fun moveTab(delta: Int) {
        val tabs = state.value.tabs
        val next = tabs[(state.value.selectedTab + delta).mod(tabs.size)]
        // (selectedKey may still be null: the move is relative to whatever tab is currently shown)
        prefs.update { it.copy(selectedKey = next.key, tabDirection = delta.coerceIn(-1, 1)) }
    }

    fun selectTab(index: Int) {
        val tabs = state.value.tabs
        val target = tabs.getOrNull(index) ?: return
        val dir = if (index >= state.value.selectedTab) 1 else -1
        prefs.update { it.copy(selectedKey = target.key, tabDirection = dir) }
    }

    /** Y on a platform tab: Carousel → Grid → List → Showcase → Carousel. */
    fun toggleLayout() = settings.updateLayout(nextLayout(settings.layout))

    /** [game] comes from the shelf: looked up by [index], a library that has just changed would name another one. */
    fun onFocused(tab: HomeTab, index: Int, game: Game) {
        rememberFocus(tab, FocusMemory(game.key, index))
    }

    fun toggleFavourite(game: Game) = repo.toggleFavourite(game.key)

    fun setAppHidden(packageName: String, hidden: Boolean) = repo.setHidden(gameKey(PlatformCatalog.ANDROID, packageName), hidden)

    fun hide(game: Game) { repo.setHidden(game.key, true); _optionsFor.value = null }

    /** Unpins a shortcut another app added (Shortcuts tab); Android forgets it, so it's gone, not hidden. */
    fun removeShortcut(game: Game) {
        val (pkg, id) = game.key.substringAfter('|').split('/', limit = 2).takeIf { it.size == 2 } ?: return
        io.cttech.lighthouse.library.PinnedShortcuts.remove(getApplication(), pkg, id)
        _optionsFor.value = null
        repo.refreshAll(force = true)
    }
    fun unhide(game: Game) = repo.setHidden(game.key, false)

    fun recordLaunch(game: Game) = repo.recordLaunch(game.key)

    /** gameKey -> measured play time in ms, for the game menu. */
    val playTime: StateFlow<Map<String, Long>> = repo.playTime.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Flips whether [game] counts as a game; back to automatic when it matches the guess. */
    fun toggleCountsAsGame(game: Game) {
        val entity = repo.gameEntity(game.key)
        val next = !game.isGame
        settings.updateGameOverride(game.key, if (entity != null && entity.isGame == next) null else next)
        _optionsFor.value = _optionsFor.value?.takeIf { it.key == game.key }?.copy(isGame = next)
    }

    /** Home remembers the focused item by key, across all its rows. */
    fun onHomeFocused(itemKey: String) = rememberFocus(HomeTab.Home, FocusMemory(itemKey, 0))

    // Last in the class, so everything above exists: read the library's stored game info once, in the background,
    // as soon as the library is loaded, and again (quietly, keeping what's shown) when stored info changes.
    init {
        viewModelScope.launch {
            val library = state.first { it.loaded }.library
            if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { gameInfo.downloaded().isNotEmpty() }) loadGameInfo(library)
        }
        viewModelScope.launch {
            // A download, a lookup or a typed name: re-read once things settle (automatic game info changes a lot).
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            gameInfo.changes.drop(1).debounce(1_500).collect { loadGameInfo(state.value.library) }
        }
    }
}

private const val RECENT_WINDOW_MS = 30L * 24 * 60 * 60 * 1000
private const val FAVOURITES_ROW = "favourites"

/**
 * Game-streaming clients grouped into the Streaming row (Sunshine host apps join this in v0.3).
 * Not PC emulators: DroidDeck, GameNative and GameHub run games locally and have their own tabs.
 */
private val STREAMING_PACKAGES = listOf(
    "com.limelight", "com.valvesoftware.steamlink",
    // Cloud: GeForce NOW, and the Xbox app (Xbox Cloud Gaming and Xbox remote play)
    "com.nvidia.geforcenow", "com.microsoft.xboxone.smartglass",
    // PlayStation remote play: Sony's own app and PXPlay (the same package from Play and from GitHub)
    "com.playstation.remoteplay", "psplay.grill.com",
)

internal fun buildHomeRows(
    tabs: List<HomeTab>,
    byKey: Map<String, Game>,
    byPlatform: Map<String, List<Game>>,
    favKeys: List<String>,
    recentlyPlayed: List<String>,
    recentlyAdded: List<String>,
    order: List<String>,
    hidden: Set<String>,
    collections: List<io.cttech.lighthouse.model.GameCollection> = emptyList(),
): List<HomeRow> {
    fun games(keys: List<String>, limit: Int) = keys.mapNotNull { byKey[it] }.take(limit).map { HomeItem.GameItem(it) }
    val streaming = STREAMING_PACKAGES.mapNotNull { pkg -> byKey["${PlatformCatalog.ANDROID}|$pkg"] }.map { HomeItem.GameItem(it) }
    val platforms = tabs.mapIndexedNotNull { i, t ->
        // The Android tab stays even when empty (its shelf explains why); its HOME tile ("0 apps") doesn't.
        (t as? HomeTab.PlatformTab)?.let { HomeItem.PlatformItem(i, it.platform, byPlatform[it.platform.id].orEmpty().size) }?.takeIf { it.count > 0 }
    }
    val rows = mapOf(
        "favourites" to HomeRow("favourites", HOME_SECTION_TITLES.getValue("favourites"), games(favKeys, 30)),
        "continue" to HomeRow("continue", HOME_SECTION_TITLES.getValue("continue"), games(recentlyPlayed, 10)),
        "recent" to HomeRow("recent", HOME_SECTION_TITLES.getValue("recent"), games(recentlyAdded, 15)),
        "streaming" to HomeRow("streaming", HOME_SECTION_TITLES.getValue("streaming"), streaming),
        "platforms" to HomeRow("platforms", HOME_SECTION_TITLES.getValue("platforms"), platforms),
        "moonlight" to HomeRow(
            "moonlight", HOME_SECTION_TITLES.getValue("moonlight"),
            byPlatform[PlatformCatalog.MOONLIGHT].orEmpty().sortedBy { it.title.lowercase() }.take(30).map { HomeItem.GameItem(it) },
        ),
    ) + collections.associate { c ->
        // All of it (the row is lazy), alphabetical like the shelves; hidden games (not in [byKey]) are left out.
        val items = c.keys.mapNotNull { byKey[it] }.sortedBy { io.cttech.lighthouse.library.TitleCleaner.sortKey(it.title) }
        c.sectionId to HomeRow(c.sectionId, c.name, items.map { HomeItem.GameItem(it) })
    }
    // The user's order (Settings → Home → Home sections); the first one shown gets the large covers.
    return order.filter { it !in hidden }.mapNotNull { rows[it] }.filter { it.items.isNotEmpty() }
        .mapIndexed { i, row -> if (i == 0 && row.id != "platforms") row.copy(hero = true) else row }
}

val HOME_SECTION_TITLES = mapOf(
    "favourites" to "Favourites",
    "continue" to "Continue playing",
    "recent" to "Recently added",
    "streaming" to "Streaming",
    "moonlight" to "On your PC",
    "platforms" to "Platforms",
)

private fun statusLine(games: List<GameEntity>, scan: ScanInfo): String {
    val roms = games.count { it.kind == GameKind.ROM }
    val apps = games.count { it.kind == GameKind.APP }
    val parts = mutableListOf("$roms ${if (roms == 1) "game" else "games"}", "$apps apps")
    scan.volumes.forEach { parts += "${it.label} ${formatSize(it.freeBytes)} free" }
    if (scan.lastScanAt > 0) {
        parts += "scanned " + java.time.Instant.ofEpochMilli(scan.lastScanAt).atZone(java.time.ZoneId.systemDefault())
            .toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    }
    return parts.joinToString("  ·  ")
}

internal fun GameEntity.toUi(overrides: Map<String, Boolean> = emptyMap(), sourceLabel: (String) -> String? = { null }): Game = when (kind) {
    GameKind.APP -> Game(key = key, platformId = platformId, title = title, subtitle = "Android app", packageName = locator, isGame = overrides[key] ?: isGame)
    GameKind.ROM -> Game(
        key = key,
        platformId = platformId,
        title = title,
        subtitle = File(locator).extension.takeIf { it.lowercase() in PlatformCatalog.byId(platformId)?.extensions.orEmpty() }
            ?.let { "${it.uppercase(Locale.ROOT)} · ${formatSize(sizeBytes)}" } ?: "Folder",
        path = locator,
    )
    GameKind.STREAM -> Game(
        key = key,
        platformId = platformId,
        title = title,
        subtitle = io.cttech.lighthouse.library.MoonlightSource.app(locator)?.hostName?.takeIf { it.isNotEmpty() }?.let { "On $it" } ?: "Moonlight",
    )
    GameKind.SHORTCUT -> Game(key = key, platformId = platformId, title = title, subtitle = sourceLabel(locator.substringBefore('/'))?.let { "Shortcut · $it" } ?: "Shortcut", isGame = overrides[key] ?: isGame)
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.UK, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.UK, "%.0f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(Locale.UK, "%.0f KB", bytes / 1024.0)
}

/** Root manager apps whose Superuser list can undo a denial: Magisk, KernelSU, APatch. A hidden (renamed) Magisk won't match. */
private val ROOT_MANAGERS = listOf("com.topjohnwu.magisk", "me.weishu.kernelsu", "me.bmax.apatch")

internal fun nextLayout(l: HomeLayout) = HomeLayout.entries[(l.ordinal + 1) % HomeLayout.entries.size]
