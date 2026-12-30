package io.cttech.lighthouse.ui.settings

import io.cttech.lighthouse.system.TextSize
import io.cttech.lighthouse.theme.scrimColor
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.cttech.lighthouse.BuildConfig
import io.cttech.lighthouse.library.PlatformCatalog
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.system.CardSize
import io.cttech.lighthouse.system.CoverAutoMode
import io.cttech.lighthouse.system.CrashReports
import io.cttech.lighthouse.model.HomeLayout
import io.cttech.lighthouse.system.HapticStrength
import io.cttech.lighthouse.system.HomeButtonAction
import io.cttech.lighthouse.system.HomeRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import io.cttech.lighthouse.system.LocalAppSettings
import io.cttech.lighthouse.system.PlayTime
import io.cttech.lighthouse.system.Tailscale
import io.cttech.lighthouse.system.WifiNameSource
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.theme.LhTheme
import io.cttech.lighthouse.theme.Accents
import io.cttech.lighthouse.theme.DIM_STEPS
import io.cttech.lighthouse.theme.WallpaperScope
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt
import io.cttech.lighthouse.ui.components.ControllerTextField
import io.cttech.lighthouse.ui.components.PillButton
import io.cttech.lighthouse.ui.components.rememberTicks
import io.cttech.lighthouse.ui.components.tickOnFocus
import io.cttech.lighthouse.ui.home.HomeViewModel
import kotlinx.coroutines.launch

/**
 * Pop-ups opened from a settings section (folder browser, option pickers) are drawn by the screen that
 * hosts the sections, full-size and above everything, never inside the scrolling column. Closing one hands
 * focus back to the control that opened it.
 */
internal class OverlayHost {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
        private set
    var returnTo: FocusRequester? = null
        private set
    var closedCount by mutableIntStateOf(0)
        private set

    fun show(returnTo: FocusRequester?, content: @Composable () -> Unit) {
        this.returnTo = returnTo
        this.content = content
    }

    fun close() {
        content = null
        closedCount++
    }
}

internal val LocalOverlayHost = staticCompositionLocalOf<OverlayHost> { error("OverlayHost not provided") }

// --- Library ----------------------------------------------------------------------------------------

/** All files access status, with a button to grant it. */
@Composable
internal fun StorageSection(vm: HomeViewModel, hasAccess: Boolean, first: Modifier = Modifier) {
    val context = LocalContext.current
    if (!BuildConfig.ALL_FILES_ACCESS) {
        SettingRow("ROM folders", "Not in this build", first, note = "This build can't read ROM folders yet: only Android apps are listed. (The sideload build can.)") {}
        return
    }
    if (hasAccess) {
        SettingRow("All files access", "Allowed", first, note = "Lighthouse can read your ROM folders and spots new games as soon as they're copied.") {}
    } else {
        SettingRow("All files access", "Grant…", first, note = "Needed to find ROM folders (like Games/PS2 on your SD card). Lighthouse never changes your games.") {
            vm.storageAccessIntent()?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }
}

/** Usage access, which play time needs. Rechecked on return from Android's settings. */
@Composable
internal fun PlayTimeRow() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(PlayTime.hasAccess(context)) }
    LifecycleResumeEffect(Unit) { allowed = PlayTime.hasAccess(context); onPauseOrDispose { } }
    val open = {
        runCatching { context.startActivity(PlayTime.settingsIntent(context)) }.onFailure { runCatching { context.startActivity(PlayTime.listIntent()) } }
        Unit
    }
    if (allowed) {
        SettingRow("Play time", "On", note = "Lighthouse counts how long each game you start from here is actually in front, using Android's Usage access. " +
            "Sleep and other apps don't count. Turn it off in Android's Usage access settings.", onClick = open)
    } else {
        SettingRow("Play time", "Allow Usage access…", note = "To count play time, Lighthouse needs Android's Usage access. It only looks at the game's app, " +
            "between starting a game and coming back to Lighthouse, and the hours stay on this device.", onClick = open)
    }
}

/** ROM folders: found automatically or added by hand. Change a folder's platform, remove it, or add one. */
@Composable
internal fun FoldersSection(vm: HomeViewModel, info: LibraryInfo, hasAccess: Boolean, first: Modifier = Modifier) {
    val overlay = LocalOverlayHost.current
    val addButton = remember { FocusRequester() }
    val platformChoices = remember { PlatformCatalog.all.filter { it.id != PlatformCatalog.ANDROID } }
    fun label(id: String) = info.platforms.firstOrNull { it.def.id == id }?.def?.tabLabel ?: PlatformCatalog.byId(id)?.tabLabel ?: id

    fun choosePlatform(title: String, current: String?, returnTo: FocusRequester, onPick: (String) -> Unit) = overlay.show(returnTo) {
        OptionPicker(
            title = title,
            options = platformChoices.map { it.id },
            selected = current,
            label = ::label,
            onPick = { onPick(it); overlay.close() },
            onClose = overlay::close,
        )
    }

    SectionTitle("ROM folders")
    if (!hasAccess) { Note("Allow All files access above to see and add folders."); return }
    val active = info.folders.filter { !it.source.ignored }
    val removed = info.folders.filter { it.source.ignored }
    if (active.isEmpty()) Note("No ROM folders found yet. Lighthouse looks for folders named after a system (PS2, GBA, Switch…) inside Games, ROMs or Emulation on each drive.")
    active.forEachIndexed { i, row ->
        key(row.source.id) {
            val r = remember { FocusRequester() }
            SettingRow(
                label = row.source.path.prettyPath(),
                value = "${row.platformLabel} · ${row.count}",
                modifier = (if (i == 0) first else Modifier).focusRequester(r),
                note = if (row.source.autoDetected) null else "Added by you",
            ) {
                overlay.show(r) {
                    OptionPicker(
                        title = row.source.path.prettyPath(),
                        options = listOf("platform", "remove"),
                        selected = null,
                        label = { if (it == "platform") "Platform: ${row.platformLabel}" else "Remove this folder" },
                        detail = { if (it == "remove") "Its games leave Lighthouse. Nothing is deleted from storage." else null },
                        onPick = {
                            overlay.close()
                            if (it == "remove") vm.library.removeFolder(row.source)
                            else choosePlatform("Games in this folder are…", row.source.platformId, r) { p -> vm.library.setFolderPlatform(row.source, p) }
                        },
                        onClose = overlay::close,
                    )
                }
            }
        }
    }
    removed.forEach { row ->
        key(row.source.id) {
            SettingRow(row.source.path.prettyPath(), "Removed · Use again", note = "Found automatically, removed by you") { vm.library.setFolderPlatform(row.source, row.source.platformId) }
        }
    }
    SettingRow("Add a folder…", null, (if (active.isEmpty()) first else Modifier).focusRequester(addButton)) {
        overlay.show(addButton) {
            FolderBrowser(
                roots = vm.library.storageRoots(),
                onPick = { dir ->
                    overlay.close()
                    choosePlatform("Games in ${dir.name} are…", vm.library.guessPlatform(dir.absolutePath), addButton) { p -> vm.library.addFolder(dir.absolutePath, p) }
                },
                onClose = overlay::close,
            )
        }
    }
    SettingRow("Rescan library", null, note = "Lighthouse also rescans whenever you come back to it.") { vm.rescanLibrary() }
}

/**
 * PC-game apps (DroidDeck, GameNative) that can keep a folder of shortcut files in sync themselves:
 * set it up once in the app and installs/uninstalls show up here without exporting anything by hand.
 * A opens the app, after making sure the folder exists so it's there to pick.
 */
@Composable
internal fun LibraryAppsSection(vm: HomeViewModel, info: LibraryInfo, hasAccess: Boolean, first: Modifier = Modifier) {
    val apps = vm.library.syncApps(info)
    if (apps.isEmpty() || !hasAccess) return
    SectionTitle("PC game apps")
    apps.forEachIndexed { i, app ->
        key(app.pkg) {
            val folder = app.folder
            SettingRow(
                label = "${app.label}: keep games in sync",
                value = when {
                    app.count > 0 -> "${app.count} game${if (app.count == 1) "" else "s"} · Open"
                    else -> "Not set up · Open"
                },
                modifier = if (i == 0) first else Modifier,
                note = app.steps + " " + (folder?.let { "Folder: ${it.prettyPath()}." } ?: "Lighthouse makes a ${app.label} folder next to your other game folders.") +
                    if (app.count == 0) " Games then appear on the ${app.label} tab as you install them, and leave when you uninstall." else "",
            ) {
                vm.library.prepareSyncFolder(app)
                vm.openApp(app.pkg)
            }
        }
    }
}

/** The user's collections: rename, delete, or start a new one (games go in from their options). */
@Composable
internal fun CollectionsSection(vm: HomeViewModel, collections: List<io.cttech.lighthouse.model.GameCollection>) {
    SectionTitle("Collections")
    Note("Your own shelves, each a row on HOME (order them under Home sections above). Add games from their options: Start, or long-press. Rename one with A on its name.")
    collections.forEach { c ->
        key(c.id) {
            var name by remember(c.name) { mutableStateOf(c.name) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ControllerTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = c.name,
                    name = "Name of the collection ${c.name}",
                    modifier = Modifier.width(260.dp),
                    onSubmit = { vm.renameCollection(c.id, name) },
                )
                Text(if (c.keys.size == 1) "1 game" else "${c.keys.size} games", color = Lh.colors.textMuted, fontSize = 14.sp, modifier = Modifier.width(90.dp))
                // Only the collection goes: its games stay in the library.
                io.cttech.lighthouse.ui.components.ConfirmPillButton("Delete", "Press A again to delete") { vm.deleteCollection(c.id) }
            }
        }
    }
    var newName by remember { mutableStateOf("") }
    ControllerTextField(
        value = newName,
        onValueChange = { newName = it },
        placeholder = "New collection: type a name",
        modifier = Modifier.width(360.dp),
        onSubmit = { vm.createCollection(newName); newName = "" },
    )
}

/** Hidden games and apps: one row; A lists them to unhide (the list can be long, so it stays out of the page). */
@Composable
internal fun HiddenRow(hidden: List<Game>, onUnhide: (Game) -> Unit) {
    val overlay = LocalOverlayHost.current
    val r = remember { FocusRequester() }
    val current = androidx.compose.runtime.rememberUpdatedState(hidden)
    SettingRow(
        "Hidden", if (hidden.isEmpty()) "None" else "${hidden.size} · Show list", Modifier.focusRequester(r),
        note = "Hide apps or games from their options (Start, or long-press). A here lists them; A on one brings it back.",
    ) {
        if (hidden.isEmpty()) return@SettingRow
        overlay.show(r) {
            val list = current.value
            if (list.isEmpty()) { androidx.compose.runtime.LaunchedEffect(Unit) { overlay.close() }; return@show }
            key(list.size) { // a fresh list (and focus on its first row) after each unhide
                OptionPicker(
                    title = "Hidden · A to unhide",
                    options = list,
                    selected = null,
                    label = { it.title },
                    detail = { it.subtitle },
                    onPick = onUnhide,
                    onClose = overlay::close,
                )
            }
        }
    }
}

/** Which Android apps count as games (Continue playing). Automatic guess unless overridden; A on one switches it. */
@Composable
internal fun GameAppsRow(vm: HomeViewModel, apps: List<AppRow>) {
    val overlay = LocalOverlayHost.current
    val r = remember { FocusRequester() }
    val current = androidx.compose.runtime.rememberUpdatedState(apps)
    val games = apps.count { it.game.isGame }
    SettingRow(
        "Apps that count as games", "$games of ${apps.size} · Change", Modifier.focusRequester(r),
        note = "Games show up in Continue playing; other apps don't. Lighthouse guesses; change any app here or from its options.",
    ) {
        overlay.show(r) {
            OptionPicker(
                title = "Apps that count as games",
                options = current.value.map { it.game.key },
                selected = null,
                label = { k -> current.value.firstOrNull { it.game.key == k }?.game?.title ?: k },
                detail = { k ->
                    current.value.firstOrNull { it.game.key == k }?.let { (if (it.game.isGame) "✓ Game" else "Not a game") + if (it.automatic) " (automatic)" else "" }
                },
                onPick = { k -> current.value.firstOrNull { it.game.key == k }?.let { vm.toggleCountsAsGame(it.game) } },
                onClose = overlay::close,
            )
        }
    }
}

// --- Platforms ---------------------------------------------------------------------------------------

/** Tab names, order and visibility. HOME is always first. */
@Composable
internal fun PlatformsSection(vm: HomeViewModel, info: LibraryInfo, first: Modifier = Modifier) {
    SectionTitle("Platform tabs")
    Note("HOME always comes first. Rename a tab with A on its name; ◀ ▶ move it; hidden platforms leave the tabs and HOME.")
    info.platforms.forEachIndexed { i, row ->
        key(row.def.id) {
            var name by remember(row.def.tabLabel) { mutableStateOf(row.def.tabLabel) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ControllerTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = row.defaultLabel,
                    name = "Tab name for ${row.defaultLabel}",
                    modifier = (if (i == 0) first else Modifier).width(220.dp),
                    onSubmit = { vm.library.renamePlatform(row.def.id, name) },
                )
                Text(
                    (if (row.def.id == PlatformCatalog.ANDROID) (if (row.count == 1) "1 app" else "${row.count} apps") else (if (row.count == 1) "1 game" else "${row.count} games")) + if (row.hidden) " · hidden" else "",
                    color = Lh.colors.textMuted, fontSize = 14.sp, modifier = Modifier.width(130.dp),
                )
                PillButton(if (row.hidden) "Show" else "Hide") { vm.library.setPlatformHidden(row.def.id, !row.hidden) }
                PillButton("◀", says = "Move ${row.defaultLabel} earlier") { vm.library.movePlatform(row.def.id, -1) }
                PillButton("▶", says = "Move ${row.defaultLabel} later") { vm.library.movePlatform(row.def.id, +1) }
            }
        }
    }
}

// --- Emulators -----------------------------------------------------------------------------------------

/** Which emulator runs each platform, and whether it's ready (installed, storage access, core). */
@Composable
internal fun EmulatorsSection(vm: HomeViewModel, rootAvailable: Boolean, first: Modifier = Modifier) {
    val overlay = LocalOverlayHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } } // re-check after visiting an emulator's settings
    val platforms by produceState<List<PlatformEmulators>?>(null, refresh) { value = vm.library.emulatorStatus() }
    // Placeholder rows hold focus while loading; when they go, the page's refocus safety net moves it on.
    val list = platforms ?: run { SettingRow("Checking emulators…", modifier = first) {}; return }
    if (list.isEmpty()) { SettingRow("No ROM platforms yet", note = "Add a ROM folder in Settings → Library.", modifier = first) {}; return }
    list.forEachIndexed { i, p ->
        key(p.platformId, p.extension) {
            val r = remember { FocusRequester() }
            val active = p.options.firstOrNull { it.profile.id == p.activeId }
            val installed = p.options.filter { it.pkg != null }
            val ready = active?.pkg != null && active.storageOk && active.corePresent != false
            SectionTitle(p.label)
            SettingRow(
                label = "Emulator",
                value = active?.profile?.displayName ?: "None installed",
                modifier = (if (i == 0) first else Modifier).focusRequester(r),
                note = when {
                    active == null -> "Install one of: ${p.options.joinToString { it.profile.displayName }}"
                    installed.size > 1 && p.extension == null -> (if (ready) "Ready · " else "") + "A to choose between ${installed.size} installed emulators"
                    ready -> "Ready"
                    else -> null
                },
            ) {
                // Settings stores one choice per platform; a file type's own emulators (one so far) have none.
                if (installed.size > 1 && p.extension == null) overlay.show(r) {
                    OptionPicker(
                        title = "${p.label}: emulator",
                        options = installed,
                        selected = active,
                        label = { it.profile.displayName },
                        onPick = { vm.library.chooseEmulator(p.platformId, it.profile.id); overlay.close(); refresh++ },
                        onClose = overlay::close,
                    )
                }
            }
            if (active != null && active.pkg != null) {
                if (!active.storageOk) {
                    SettingRow(
                        "Storage access", if (rootAvailable) "Grant with root" else "Open app info",
                        note = "${active.profile.label} needs \"Files and media\" access to open ROMs by path.",
                    ) {
                        if (rootAvailable) scope.launch { vm.library.grantStorage(active.pkg); refresh++ } else vm.openAppInfo(active.pkg)
                    }
                }
                when (active.corePresent) {
                    false -> SettingRow(
                        "Core missing", "Open ${active.profile.label.substringBefore(" ·")}",
                        note = "In RetroArch: Main Menu → Load Core → Download a Core → ${active.profile.label.substringAfter("· ")}.",
                    ) { vm.openApp(active.pkg) }
                    null -> Note("Core: can't check without root (it lives in the emulator's private storage).")
                    true -> Unit
                }
            }
        }
    }
}

// --- Covers ----------------------------------------------------------------------------------------------

@Composable
internal fun CoversSection(vm: HomeViewModel, first: Modifier = Modifier, full: Boolean = true) {
    val settings = LocalAppSettings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ChoiceRow(
        label = "Games without your own artwork",
        options = CoverAutoMode.entries,
        selected = settings.coverAuto,
        display = { when (it) { CoverAutoMode.Ask -> "Ask first"; CoverAutoMode.Always -> "Find online automatically"; CoverAutoMode.Never -> "Leave them" } },
        modifier = first,
        note = "Your own images are always used first: a picture named like the ROM next to it, or in Lighthouse/covers/<platform>/.",
    ) { settings.updateCoverAuto(it) }
    ToggleRow(
        "Covers for Android apps", settings.coverForApps,
        note = "Off: apps keep their icons and are never searched for or offered covers. On: they're treated like games.",
    ) { settings.updateCoverForApps(it) }
    SteamGridDbKeySection(testKey = vm.covers::testSteamGridDbKey)
    if (full) {
        SectionTitle("Fetch")
        SettingRow("Find missing covers", null, note = "Searches online for every game that has no cover yet.") { vm.covers.findMissing() }
        SettingRow("Re-download all covers", null, note = "Replaces downloaded covers. Your own images and covers you picked stay.") { vm.covers.redownloadAll() }
        GameArtRows(vm)
        GameInfoRows(vm)
    }
}

/** Backgrounds, logos and screenshots: whether they're downloaded, look again, and what they take up. */
@Composable
private fun GameArtRows(vm: HomeViewModel) {
    val settings = LocalAppSettings.current
    val scope = rememberCoroutineScope()
    val art by vm.gameArt.collectAsState()
    var bytes by remember { mutableStateOf(0L) }
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(art.size) { bytes = vm.artSize() }
    SectionTitle("Game art")
    ToggleRow(
        "Download game art", settings.artMode == io.cttech.lighthouse.system.ArtMode.Always,
        note = "Backgrounds, logos and screenshots, for Showcase, details pages and Settings → Appearance → Game art. From Steam, libretro and, with a key, SteamGridDB.",
    ) { vm.setArtMode(if (it) io.cttech.lighthouse.system.ArtMode.Always else io.cttech.lighthouse.system.ArtMode.Never) }
    SettingRow("Find missing game art", null, note = "Looks again for games that have no background or no logo.") { vm.findMissingArt() }
    if (art.isNotEmpty()) SettingRow(
        if (armed) "Press again to delete it" else "Delete downloaded game art",
        "${art.size} ${if (art.size == 1) "game" else "games"} · ${(bytes / 1_000_000).coerceAtLeast(1)} MB",
        note = "It's part of backups too, so it also makes those bigger.",
    ) { if (armed) { armed = false; scope.launch { vm.deleteArt() } } else armed = true }
}

/** Game info downloaded from a details page (libretro database, one file per platform): what's there, and Delete. */
@Composable
private fun GameInfoRows(vm: HomeViewModel) {
    val scope = rememberCoroutineScope()
    var downloads by remember { mutableStateOf(vm.gameInfoDownloads()) }
    var armed by remember { mutableStateOf(false) }
    val ticks = rememberTicks()
    androidx.compose.runtime.LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(4000); armed = false } }
    SectionTitle("Game info")
    val settings = LocalAppSettings.current
    ChoiceRow(
        label = "Get game info",
        options = io.cttech.lighthouse.system.GameInfoMode.entries,
        selected = settings.gameInfoMode,
        display = { if (it == io.cttech.lighthouse.system.GameInfoMode.Automatic) "Automatically" else "When I ask" },
        note = "For each game's details page (Start → Details). ROMs: the libretro database, downloaded once per platform " +
            "(1–8 MB). Android, Moonlight and DroidDeck / GameNative games: the game's Steam store page, looked up by name. " +
            "Games neither knows (some big PS2 games, Xbox 360, mobile-only games): Wikipedia and Wikidata. " +
            "Automatically: fetched for your whole library now and after each scan. When I ask: only when you press Get game info.",
    ) { vm.setGameInfoMode(it) }
    val names = downloads.joinToString {
        if (it.platformId == io.cttech.lighthouse.metadata.GameInfoStore.ONLINE) "Steam and Wikipedia"
        else io.cttech.lighthouse.library.PlatformCatalog.byId(it.platformId)?.tabLabel ?: it.platformId
    }
    val mb = downloads.sumOf { it.bytes } / (1024f * 1024f)
    SettingRow(
        if (armed) "Press A again to delete game info" else "Downloaded game info",
        if (downloads.isEmpty()) "None" else "$names · ${"%.1f".format(mb)} MB",
        enabled = downloads.isNotEmpty() || armed,
        note = "Press A twice to delete it all; it can be fetched again.",
    ) {
        if (!armed) { armed = true; ticks.press() } else scope.launch { armed = false; vm.deleteGameInfo(); downloads = vm.gameInfoDownloads() }
    }
}

// --- Appearance ----------------------------------------------------------------------------------------

@Composable
internal fun ThemeSection(themes: List<LhTheme>, first: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    // The page focuses the current theme's card on open, but a LazyRow only composes the cards on screen: with the
    // current theme off to the right (Synthwave, of nine), there was nothing to focus and the controller did nothing.
    // Start the row at the current card (one card of context before it), and follow it if themes load later.
    val currentIndex = themes.indexOfFirst { it.id == settings.themeId }.coerceAtLeast(0)
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 1).coerceAtLeast(0))
    androidx.compose.runtime.LaunchedEffect(currentIndex, themes.size) {
        if (rowState.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }) rowState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
    }
    LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(themes.size, key = { themes[it].id }) { i ->
            val t = themes[i]
            val current = i == currentIndex
            ThemeCard(t, selected = t.id == settings.themeId, modifier = if (current) first else Modifier) { settings.updateTheme(t.id) }
        }
    }
    Note("Your touches below put your own wallpaper and colour on any theme. Or make a theme from scratch: put a folder with a theme.json (and background images) in Lighthouse/themes/ on your storage. See docs/THEMES.md in the Lighthouse repo.")
}

/** Interface font. "Theme's font" follows the theme; anything else sticks across themes. Changes apply at once. */
@Composable
internal fun FontRow(modifier: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    val theme = io.cttech.lighthouse.theme.Lh.theme
    val fonts = io.cttech.lighthouse.theme.LhFonts
    val current = fonts.resolve(settings.fontId, theme)
    ChoiceRow(
        label = "Font",
        options = listOf(fonts.THEME) + fonts.all.map { it.id },
        selected = settings.fontId.takeIf { it == fonts.THEME || fonts.byId(it) != null } ?: fonts.THEME,
        display = { id -> if (id == fonts.THEME) "Theme's font: ${current.name}" else fonts.byId(id)?.name ?: id },
        modifier = modifier,
        note = current.note + " ◀ ▶ to try each one: the whole interface switches as you go.",
    ) { settings.updateFont(it) }
}

/** On top of Android's own font size, which not every handheld's settings offer. */
@Composable
internal fun TextSizeRow(modifier: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    ChoiceRow(
        label = "Text size",
        options = TextSize.entries,
        selected = settings.textSize,
        display = { it.label },
        modifier = modifier,
        note = "For all of Lighthouse, on top of the font size in Android's settings.",
    ) { settings.updateTextSize(it) }
}

/**
 * The user's touches on top of the theme: their own wallpaper (from Lighthouse/wallpapers/ or the photo picker), how
 * much backgrounds are dimmed and an accent colour. They stay when the theme changes; Save as a theme makes them one.
 */
@Composable
internal fun CustomiseSection(vm: HomeViewModel, storageAccess: Boolean) {
    val settings = LocalAppSettings.current
    val overlay = LocalOverlayHost.current
    val scope = rememberCoroutineScope()
    val theme = Lh.theme
    var status by remember { mutableStateOf<String?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { status = if (vm.useWallpaper(uri)) null else "Couldn't read that image" }
    }
    val hasWallpaper = settings.wallpaperFile.isNotEmpty()
    val custom = hasWallpaper || settings.backgroundDim >= 0f || settings.accentArgb != 0
    SectionTitle("Your touches")
    val wallpaperRow = remember { FocusRequester() }
    SettingRow(
        "Wallpaper", if (hasWallpaper) "Your picture" else "Theme's", Modifier.focusRequester(wallpaperRow),
        note = status ?: "Your own picture behind HOME, or behind everything. Choose one from your photos, or put " +
            "images in Lighthouse/wallpapers/ on your storage to pick them here with the controller. 16:9 suits best.",
    ) {
        scope.launch {
            val found = vm.wallpapersFound()
            overlay.show(wallpaperRow) {
                OptionPicker(
                    title = "Wallpaper",
                    options = listOf(WALLPAPER_THEME) + found.map { it.absolutePath } + WALLPAPER_PICK,
                    selected = WALLPAPER_THEME.takeIf { !hasWallpaper },
                    label = {
                        when (it) {
                            WALLPAPER_THEME -> "The theme's own"
                            WALLPAPER_PICK -> "Choose from your photos…"
                            else -> java.io.File(it).nameWithoutExtension
                        }
                    },
                    detail = { if (it.startsWith("/")) "Lighthouse/wallpapers" else null },
                    onPick = {
                        overlay.close()
                        status = null
                        when (it) {
                            WALLPAPER_THEME -> vm.clearWallpaper()
                            WALLPAPER_PICK -> pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            else -> scope.launch { if (!vm.useWallpaper(java.io.File(it))) status = "Couldn't read ${java.io.File(it).name}" }
                        }
                    },
                    onClose = overlay::close,
                )
            }
        }
    }
    if (hasWallpaper) ChoiceRow(
        label = "Wallpaper shows on",
        options = WallpaperScope.entries,
        selected = settings.wallpaperScope,
        display = { if (it == WallpaperScope.Home) "HOME only" else "HOME and every tab" },
        note = "HOME only: platform tabs keep the theme's backgrounds.",
    ) { settings.updateWallpaperScope(it) }
    ChoiceRow(
        label = "Dim backgrounds",
        options = listOf<Float?>(null) + DIM_STEPS,
        selected = settings.backgroundDim.takeIf { it >= 0f },
        display = { d -> if (d == null) "Theme's" else if (d == 0f) "Off" else "${(d * 100).roundToInt()}%" },
        note = "Darkens the background images so text stays easy to read over a busy picture.",
    ) { settings.updateBackgroundDim(it) }
    ChoiceRow(
        label = "Accent colour",
        options = listOf<Int?>(null) + Accents.all.map { it.second.toArgb() },
        selected = settings.accentArgb.takeIf { it != 0 },
        display = { c -> if (c == null) "Theme's" else Accents.name(Color(c)) },
        note = "Progress bars, sliders and the current-choice marks. ◀ ▶ to try each one: the interface changes as you go.",
    ) { settings.updateAccent(it) }
    var saveStatus by remember { mutableStateOf<String?>(null) }
    SettingRow(
        "Save as a theme", null,
        enabled = custom && storageAccess,
        note = saveStatus ?: if (!storageAccess) "Needs storage access (Settings → Library)."
        else "Makes the theme with your touches (and your font) a theme of its own in Lighthouse/themes/, to keep or share.",
    ) {
        scope.launch {
            val font = settings.fontId.takeIf { it != io.cttech.lighthouse.theme.LhFonts.THEME } ?: theme.font
            saveStatus = vm.saveCustomTheme(theme.copy(font = font))?.let { "Saved as \"$it\", and now in use." } ?: "Couldn't save the theme."
        }
    }
    SettingRow("Back to the theme's look", null, enabled = custom, note = "Removes your wallpaper, dim and accent colour.") {
        status = null
        vm.resetThemeCustom()
    }
}

private const val WALLPAPER_THEME = "theme"
private const val WALLPAPER_PICK = "pick"

/** Layout and card size for the game shelves. */
@Composable
internal fun ShelfSection() {
    val settings = LocalAppSettings.current
    SectionTitle("Shelves")
    ChoiceRow(
        label = "Layout",
        options = HomeLayout.entries,
        selected = settings.layout,
        display = { if (it == HomeLayout.ListDetails) "List + Details" else it.label },
        note = "How platform tabs show their games. List + Details: names down the left, the game's cover and info on the right. Showcase: the game's art, logo and info on top, covers below. Y on a shelf switches too.",
    ) { settings.updateLayout(it) }
    ChoiceRow(
        label = "Card size",
        options = CardSize.entries,
        selected = settings.cardSize,
        display = { it.name },
        note = "Sizes follow your screen, so Medium suits most devices.",
    ) { settings.updateCardSize(it) }
    ChoiceRow(
        label = "Game art",
        options = io.cttech.lighthouse.model.ArtStyle.entries,
        selected = settings.artStyle,
        display = { it.label },
        note = "For every layout but Showcase, HOME included. Backdrop: the highlighted game's art behind everything. Wide card: its cover opens into its art, on HOME and in Carousel; Grid and List show the backdrop.",
    ) { settings.updateArtStyle(it) }
}

/** The HOME page's sections: their order and which are shown. A on one: move up/down, hide/show. */
@Composable
internal fun HomeSectionsSection(collections: List<io.cttech.lighthouse.model.GameCollection>, first: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    val overlay = LocalOverlayHost.current
    ChoiceRow(
        label = "Home layout",
        options = io.cttech.lighthouse.model.HomePageLayout.entries,
        selected = settings.homeLayout,
        display = { it.label },
        modifier = first,
        note = "Rows: as many sections as fit. Showcase: the highlighted game's art, logo and info on top, and one section at a time below.",
    ) { settings.updateHomeLayout(it) }
    SectionTitle("Home sections")
    Note("The first section shown gets the large covers. Empty sections are skipped.")
    ToggleRow(
        "Library stats", settings.showHomeStats,
        note = "A line at the top of HOME: games, apps, free space and when the library was last scanned. Not in Showcase.",
    ) { settings.updateShowHomeStats(it) }
    val order = io.cttech.lighthouse.system.withCollections(settings.homeSectionOrder, collections.map { it.sectionId })
    val names = collections.associate { it.sectionId to it.name }
    order.forEachIndexed { i, id ->
        key(id) {
            val r = remember { FocusRequester() }
            val hidden = id in settings.hiddenHomeSections
            val title = io.cttech.lighthouse.ui.home.HOME_SECTION_TITLES[id] ?: names[id]?.let { "$it (collection)" } ?: id
            fun move(delta: Int) {
                val j = (i + delta).coerceIn(0, order.lastIndex)
                if (j != i) settings.updateHomeSectionOrder(order.toMutableList().apply { add(j, removeAt(i)) })
            }
            SettingRow("${i + 1}. $title", if (hidden) "Hidden" else "Shown", Modifier.focusRequester(r)) {
                overlay.show(r) {
                    OptionPicker(
                        title = title,
                        options = listOfNotNull("up".takeIf { i > 0 }, "down".takeIf { i < order.lastIndex }, "toggle"),
                        selected = null,
                        label = { when (it) { "up" -> "Move up"; "down" -> "Move down"; else -> if (hidden) "Show on HOME" else "Hide from HOME" } },
                        onPick = {
                            overlay.close()
                            when (it) { "up" -> move(-1); "down" -> move(+1); else -> settings.setHomeSectionHidden(id, !hidden) }
                        },
                        onClose = overlay::close,
                    )
                }
            }
        }
    }
}

/**
 * Theme preview: a miniature HOME in the theme's own background, colours, cover shape and font, so themes can be
 * compared without applying each one. A ring when focused; "Current" under the one in use.
 */
@Composable
private fun ThemeCard(theme: LhTheme, selected: Boolean, modifier: Modifier = Modifier, onSelect: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val font = io.cttech.lighthouse.theme.LhFonts.byId(theme.font)
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .width(196.dp)
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { onSelect(); true } else false }
            .semantics { this.selected = selected } // TalkBack says "selected" rather than reading out "Current"
            .clickable(indication = null, interactionSource = null, onClick = onSelect),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(shape)
                .background(
                    if (theme.platformGradient) Brush.verticalGradient(listOf(lerp(theme.colors.accent, theme.colors.background, 0.6f), theme.colors.background))
                    else Brush.verticalGradient(listOf(theme.colors.background, theme.colors.background)),
                ),
        ) {
            theme.backgroundFor("home")?.let { bg ->
                coil3.compose.AsyncImage(model = bg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (theme.scrim > 0f) Box(Modifier.fillMaxSize().background(theme.scrimColor))
            // Mini HOME: a title in the theme's font and text colour, one focused cover and two more, a progress bar.
            Column(Modifier.padding(10.dp).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    "Aa  Continue", color = theme.colors.text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    fontFamily = font?.family ?: androidx.compose.ui.text.font.FontFamily.Default,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                    val corner = RoundedCornerShape((theme.coverCorner.value * 0.35f).dp)
                    Box(Modifier.width(34.dp).height(46.dp).background(theme.colors.surface, corner).border(2.dp, theme.colors.focus, corner))
                    repeat(2) { Box(Modifier.width(28.dp).height(38.dp).background(theme.colors.surface.copy(alpha = 0.85f), corner)) }
                }
                Box(Modifier.width(80.dp).height(3.dp).background(theme.colors.textMuted.copy(alpha = 0.3f), RoundedCornerShape(50))) {
                    Box(Modifier.fillMaxWidth(0.6f).height(3.dp).background(theme.colors.accent, RoundedCornerShape(50)))
                }
            }
            if (focused || selected) Box(Modifier.fillMaxSize().border(3.dp, if (focused) Lh.colors.focus else theme.colors.accent, shape))
        }
        Text(theme.name + if (theme.userTheme) " (yours)" else "", color = Lh.colors.text, fontSize = 14.sp, maxLines = 1)
        Text(
            if (selected) "Current" else font?.name ?: "System font",
            color = if (selected) Lh.colors.text else Lh.colors.textMuted, fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

// --- Controls ----------------------------------------------------------------------------------------------

@Composable
internal fun ButtonLayoutRow(modifier: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    ChoiceRow(
        label = "Button layout",
        options = listOf(false, true),
        selected = settings.swapAB,
        display = { if (it) "Nintendo (right button confirms)" else "Standard (bottom button confirms)" },
        modifier = modifier,
        note = "Swaps A and B everywhere in Lighthouse. Takes effect straight away.",
    ) { settings.updateSwapAB(it) }
}

@Composable
internal fun ControlsSection(first: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    ChoiceRow(
        label = "Haptics",
        options = HapticStrength.entries,
        selected = settings.haptics,
        display = { it.name },
        modifier = first,
        note = "The small tick when moving between items, and a firmer one for switches. Changing it lets you feel the new strength.",
    ) { settings.updateHaptics(it) }
    ButtonLayoutRow()
    ChoiceRow(
        label = "Button glyphs",
        options = io.cttech.lighthouse.system.GlyphStyle.entries,
        selected = settings.glyphStyle,
        display = {
            if (it == io.cttech.lighthouse.system.GlyphStyle.Auto) "Automatic: ${io.cttech.lighthouse.system.ButtonGlyphs.detected.label}"
            else it.label
        },
        note = "How the buttons at the bottom of the screen are drawn. Automatic matches the controller you last pressed.",
    ) { settings.updateGlyphStyle(it) }
    ChoiceRow(
        label = "Home button",
        options = HomeButtonAction.entries,
        selected = settings.homeButton,
        display = { if (it == HomeButtonAction.TopLeft) "Top of HOME" else "Where you left off on HOME" },
    ) { settings.updateHomeButton(it) }
}

// --- System -----------------------------------------------------------------------------------------------

/** Whether Lighthouse is Android's Home app, with the system's own "set as default" prompt. */
@Composable
internal fun HomeAppSection(first: Modifier = Modifier) {
    val context = LocalContext.current
    var isDefault by remember { mutableStateOf(HomeRole.isDefault(context)) }
    LifecycleResumeEffect(Unit) { isDefault = HomeRole.isDefault(context); onPauseOrDispose { } }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { isDefault = HomeRole.isDefault(context) }
    if (isDefault) {
        SettingRow("Home app", "Lighthouse ✓", first, note = "The Home button always brings you back here. Change it in Android's Default apps.") {
            runCatching { context.startActivity(HomeRole.settingsIntent()) }
        }
    } else {
        SettingRow("Home app", "Set Lighthouse…", first, note = "Make Lighthouse open when you press Home or turn the device on. Your old launcher stays installed.") {
            val intent = HomeRole.requestIntent(context)
            if (intent != null) runCatching { request.launch(intent) }.onFailure { runCatching { context.startActivity(HomeRole.settingsIntent()) } }
            else runCatching { context.startActivity(HomeRole.settingsIntent()) }
        }
    }
}

/** Magisk 31.1 dropped su request prompts, so nothing Lighthouse does can make it ask. */
internal const val MAGISK_NO_PROMPT_NOTE =
    "This Magisk (31.1 or later) no longer asks apps for root: open it, go to Superuser, switch Lighthouse on, then come back."

/** Setup's nudge to allow root ahead of time on Magisk 31.1+, where no prompt will ever appear. */
@Composable
internal fun MagiskGrantRow(vm: HomeViewModel, info: HomeViewModel.SettingsInfo) {
    if (!LocalAppSettings.current.rootExtrasEnabled || info.rootAvailable || !info.rootGrantInManager) return
    SettingRow("Root extras", "Allow in Magisk", note = MAGISK_NO_PROMPT_NOTE) { vm.openRootManager() }
}

@Composable
internal fun SystemSection(vm: HomeViewModel, info: HomeViewModel.SettingsInfo, onRunSetup: () -> Unit, first: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    val context = LocalContext.current
    HomeAppSection(first)
    val rootOn = settings.rootExtrasEnabled
    val ticks = rememberTicks()
    val toggleRoot = {
        settings.setRootExtras(!rootOn)
        ticks.press()
        // Turning it on asks straight away, so Magisk's prompt appears while the user is looking at it.
        vm.refreshSettingsInfo(recheckRoot = true)
    }
    SettingRow(
        "Root extras",
        when {
            !rootOn -> "Off"
            info.rootAvailable -> "On"
            info.rootGrantInManager -> "On · allow in Magisk"
            info.rootDenied -> "On · denied · Open Magisk"
            else -> "On · no root · Ask again"
        },
        note = "Uses root, when the device has it, to switch Wi-Fi, Bluetooth and battery saver silently, read the Wi-Fi name, " +
            "check emulator cores and fix emulator permissions. Off behaves exactly like a non-rooted device." +
            if (rootOn && !info.rootAvailable && info.rootGrantInManager) " $MAGISK_NO_PROMPT_NOTE"
            else if (rootOn && info.rootDenied) " Magisk is remembering a refusal (or a prompt that timed out), so it won't ask again: " +
                "allow Lighthouse in Magisk's Superuser list, then come back." else "",
        onLeft = toggleRoot,
        onRight = toggleRoot,
    ) {
        when {
            !rootOn || info.rootAvailable -> toggleRoot()
            info.rootGrantInManager || info.rootDenied -> if (!vm.openRootManager()) vm.refreshSettingsInfo(recheckRoot = true)
            else -> vm.refreshSettingsInfo(recheckRoot = true) // Not granted yet: asking again brings up the prompt.
        }
    }
    ChoiceRow(
        label = "Wi-Fi network name",
        options = WifiNameSource.entries,
        selected = settings.wifiNameSource,
        display = { when (it) { WifiNameSource.Auto -> "Automatic"; WifiNameSource.Location -> "Location permission"; WifiNameSource.Root -> "Root"; WifiNameSource.Off -> "Don't show" } },
        note = "Android only tells apps the network name if they're allowed to use location (with Location on), or through root. " +
            "Automatic tries location first, then root. Shown in the Wi-Fi panel only; Lighthouse doesn't use your location for anything else.",
    ) { settings.updateWifiNameSource(it) }
    TailscaleSettings()
    if (!info.network) {
        SettingRow("Network access", "Blocked · App info", note = "Lighthouse has no network access, so covers can't be downloaded. On LineageOS, allow it under App info → Mobile data & Wi-Fi.") {
            vm.openAppInfo(context.packageName)
        }
    }
    SettingRow("Run setup again", null, note = "The first-run walkthrough: folders, emulators, covers, look, Home app.", onClick = onRunSetup)
}

/**
 * Backup and restore: one file with the whole setup (settings, favourites, collections, hidden items, play time,
 * emulator choices, covers, game info), for a new device, a reset or an SD card swap.
 */
@Composable
internal fun BackupSection(vm: HomeViewModel, hasAccess: Boolean) {
    val settings = LocalAppSettings.current
    val overlay = LocalOverlayHost.current
    val state by vm.backup.collectAsState()
    val restoreRow = remember { FocusRequester() }
    LaunchedEffect(Unit) { vm.refreshBackups() }
    fun date(t: Long) = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(t))
    SectionTitle("Backup")
    SettingRow(
        "Back up now",
        state.busy ?: if (settings.lastBackupAt == 0L) "Never" else date(settings.lastBackupAt),
        note = "Saves your settings, favourites, collections, hidden items, play time, emulator choices, covers and game info " +
            "in one file in " + (if (hasAccess) "Lighthouse/backups/ on internal storage" else "Lighthouse's own folder (Android/data), which is deleted with the app") +
            ". Copy it to your SD card or another device to take your setup with you. It includes your SteamGridDB key, if you added one.",
    ) { vm.backUpNow() }
    state.message?.let { Note(it) }
    ToggleRow(
        "Back up every week",
        settings.autoBackup,
        note = "Saves a backup once a week, in the same folder. The newest 4 weekly backups are kept; ones you make yourself are never deleted.",
    ) { settings.updateAutoBackup(it) }
    SettingRow(
        "Restore a backup",
        when { !state.listed -> "…"; state.found.isEmpty() -> "None found"; else -> "${state.found.size} found" },
        Modifier.focusRequester(restoreRow),
        enabled = state.busy == null,
        note = "Backups in Lighthouse/backups/ on any storage, or in Download/. Restoring replaces this device's setup with the backup's, " +
            "after saving a backup of the current one. Games are matched by platform and file name, so they can be in different folders or on a different card.",
    ) {
        if (state.found.isEmpty()) return@SettingRow
        overlay.show(restoreRow) {
            var armed by remember { mutableStateOf<io.cttech.lighthouse.backup.Backups.Found?>(null) }
            val ticks = rememberTicks()
            OptionPicker(
                title = "Restore a backup",
                options = state.found,
                selected = null,
                label = { f ->
                    when {
                        f.newer -> "${date(f.createdAt)} · needs a newer Lighthouse"
                        armed == f -> "Press A again to restore"
                        else -> date(f.createdAt) + f.kindLabel
                    }
                },
                detail = { f -> listOf(f.device, f.appVersion.takeIf { it.isNotEmpty() }?.let { "Lighthouse $it" }, f.summary).filterNot { it.isNullOrEmpty() }.joinToString(" · ") },
                onPick = { f ->
                    when {
                        f.newer -> Unit
                        armed == f -> { overlay.close(); vm.restoreBackup(f) }
                        else -> { armed = f; ticks.press() }
                    }
                },
                onClose = overlay::close,
            )
        }
    }
}

/**
 * Setup's Backup step: restore a backup found on the device (a new device, or Lighthouse installed again), and the
 * weekly backup. [onRestored] runs before Lighthouse restarts.
 */
@Composable
internal fun SetupBackupSection(vm: HomeViewModel, first: FocusRequester, onRestored: () -> Unit) {
    val settings = LocalAppSettings.current
    val state by vm.backup.collectAsState()
    LaunchedEffect(Unit) { vm.refreshBackups() }
    var armed by remember { mutableStateOf<java.io.File?>(null) }
    val ticks = rememberTicks()
    val restorable = state.found.filterNot { it.newer }.take(5)
    // The list can arrive after the step has taken focus (on the weekly toggle): the newest backup is the likelier pick.
    LaunchedEffect(restorable.isNotEmpty()) {
        if (restorable.isNotEmpty()) { androidx.compose.runtime.withFrameNanos { }; runCatching { first.requestFocus() } }
    }
    when {
        !state.listed -> Note("Looking for backups…")
        restorable.isEmpty() -> Note(
            "No backups found. If you have one from another device or an earlier install, copy it to Lighthouse/backups/ or Download/ " +
                "and it shows up here (B, then Next again).",
        )
        else -> Note(
            "Restore a backup to bring back your settings, favourites, collections, hidden items, play time, emulator choices, covers and game info. " +
                "Games are matched by platform and file name, so they can be in different folders or on another card. " +
                "Lighthouse restarts and setup goes to its last step.",
        )
    }
    state.busy?.let { Note(it) }
    state.message?.let { Note(it) }
    restorable.forEachIndexed { i, f ->
        val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(f.createdAt))
        SettingRow(
            if (armed == f.file) "Press A again to restore" else date + f.kindLabel,
            "Restore",
            if (i == 0) Modifier.focusRequester(first) else Modifier,
            note = listOf(f.device, f.appVersion.takeIf { it.isNotEmpty() }?.let { "Lighthouse $it" }, f.summary).filterNot { it.isNullOrEmpty() }.joinToString(" · "),
            enabled = state.busy == null,
        ) {
            if (armed == f.file) { armed = null; vm.restoreBackup(f, onRestored) } else { armed = f.file; ticks.press() }
        }
    }
    ToggleRow(
        "Back up every week",
        settings.autoBackup,
        if (restorable.isEmpty()) Modifier.focusRequester(first) else Modifier,
        note = "Saves your setup in Lighthouse/backups/ once a week, so a reset or a new device doesn't start from scratch. " +
            "Copy the file somewhere safe now and then. You can also back up any time in Settings → System.",
    ) { settings.updateAutoBackup(it) }
}

/** The exit node the Tailscale page of Quick Settings offers (Tailscale can't be asked for its list). Only when Tailscale is installed. */
@Composable
private fun TailscaleSettings() {
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    if (!remember(context) { Tailscale.installed(context) }) return
    SectionTitle("Tailscale")
    Note("Quick Settings has a tile that turns Tailscale on and off. To switch an exit node there too (X on the tile), enter its name as Tailscale shows it (e.g. \"home-server\").")
    Text("Exit node", color = Lh.colors.text, fontSize = 16.sp)
    ControllerTextField(
        value = settings.tailscaleExitNode,
        onValueChange = settings::updateTailscaleExitNode,
        placeholder = "Not set: press A to enter",
        name = "Tailscale exit node",
    )
    ToggleRow(
        "Allow local network access",
        settings.tailscaleExitNodeLan,
        note = "While using the exit node, still reach devices on the network you're connected to, like a printer or a PC.",
    ) { settings.updateTailscaleExitNodeLan(it) }
}

@Composable
internal fun AboutSection(first: Modifier = Modifier) {
    val overlay = LocalOverlayHost.current
    val context = LocalContext.current
    val licences = remember { FocusRequester() }
    SectionTitle("About")
    SettingRow("Lighthouse", "${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR})", first, note = "GPL-3.0 · github.com/cttech-io/lighthouse") {}
    SettingRow("Open-source licences", "${OpenSourceLibraries.size} libraries", Modifier.focusRequester(licences)) {
        overlay.show(licences) {
            OptionPicker(
                title = "Open-source licences",
                options = OpenSourceLibraries,
                selected = null,
                label = { it.name },
                detail = { "${it.licence} · ${it.url.removePrefix("https://")}" },
                onPick = { lib ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lib.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
                onClose = overlay::close,
            )
        }
    }
    CrashReportRow()
    SectionTitle("Privacy")
    Note(
        "No analytics, no tracking, no accounts. Lighthouse only goes online for covers and game info:\n" +
            "• libretro box art, fetched by ROM file name (libretro's servers and GitHub).\n" +
            "• SteamGridDB (with your own key): game names are searched to find covers.\n" +
            "• Game info: platform databases from libretro on GitHub; for Android and PC games the Steam store, and Wikipedia " +
            "and Wikidata for games neither knows (they're sent the game's name).\n" +
            "This happens only when you ask, or when you turn on the automatic options in Settings → Covers. Everything else stays on the device.\n" +
            "• \"Send from phone\" (Settings → Covers) opens a one-time HTTPS page on your own Wi-Fi while its QR code is showing, and closes once the key arrives.\n" +
            "• Crash reports are saved on the device and never sent automatically. After a crash Lighthouse asks; you can send one yourself " +
            "(GitHub, email or the share sheet), and you see it first.\n" +
            "• Play time (with Usage access, Settings → Library) is worked out from when the game's app was in front. Only games " +
            "started from Lighthouse are counted, and the hours stay on the device.\n" +
            "• Backups (Settings → System) are files on your own storage. Nothing is uploaded.",
    )
}

/** The newest crash report (view, send, delete); in debug builds, a way to make one. */
@Composable
private fun CrashReportRow() {
    val overlay = LocalOverlayHost.current
    val context = LocalContext.current
    val r = remember { FocusRequester() }
    var refresh by remember { mutableIntStateOf(0) }
    val report by produceState<CrashReports.Report?>(null, refresh) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { CrashReports.latest(context) }
    }
    val saved = report?.let { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(it.time)) }
    SettingRow(
        "Last crash report", saved ?: "None", Modifier.focusRequester(r),
        note = if (report != null) "Saved on this device only. A to read it, send it yourself, or delete it." else null,
    ) {
        val shown = report ?: return@SettingRow
        overlay.show(r) {
            io.cttech.lighthouse.ui.home.CrashReportDialog(
                shown, afterCrash = false,
                onDelete = { CrashReports.deleteAll(context); refresh++; overlay.close() },
                onClose = overlay::close,
            )
        }
    }
    if (BuildConfig.DEBUG) SettingRow("Crash now", "Debug build", note = "Throws on purpose, to try the crash report.") {
        throw IllegalStateException("Crash now (Settings → System → About, debug build)")
    }
}

internal data class OpenSourceLibrary(val name: String, val licence: String, val url: String)

// Everything bundled in the APK. Keep in step with gradle/libs.versions.toml, res/font and NOTICE.
internal val OpenSourceLibraries = listOf(
    OpenSourceLibrary("AndroidX (Jetpack Compose, Activity, Lifecycle, Core, Room)", "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
    OpenSourceLibrary("Kotlin standard library", "Apache-2.0", "https://github.com/JetBrains/kotlin"),
    OpenSourceLibrary("kotlinx.coroutines", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    OpenSourceLibrary("Compose Multiplatform", "Apache-2.0", "https://github.com/JetBrains/compose-multiplatform"),
    OpenSourceLibrary("Coil", "Apache-2.0", "https://github.com/coil-kt/coil"),
    OpenSourceLibrary("Accompanist Drawable Painter", "Apache-2.0", "https://github.com/google/accompanist"),
    OpenSourceLibrary("OkHttp and Okio", "Apache-2.0", "https://github.com/square/okhttp"),
    OpenSourceLibrary("ZXing", "Apache-2.0", "https://github.com/zxing/zxing"),
    OpenSourceLibrary("Lumen (the crash-loop recovery screen's design)", "MIT", "https://github.com/mattxslv/Lumen"),
    OpenSourceLibrary("Fonts: Inter, Nunito, Lexend, Space Grotesk, Exo 2, Rajdhani, Pixelify Sans", "OFL-1.1", "https://fonts.google.com"),
)

private fun String.prettyPath(): String = this
    .replace("/storage/emulated/0", "Internal")
    .replace(Regex("^/storage/([0-9A-F]{4}-[0-9A-F]{4})"), "SD")
