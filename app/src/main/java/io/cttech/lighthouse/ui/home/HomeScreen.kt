package io.cttech.lighthouse.ui.home

import io.cttech.lighthouse.ui.components.keepSideways
import io.cttech.lighthouse.ui.components.textScale
import androidx.compose.ui.graphics.lerp
import io.cttech.lighthouse.theme.scrimColor
import androidx.compose.runtime.DisposableEffect
import io.cttech.lighthouse.ui.components.gamePicture
import io.cttech.lighthouse.ui.components.rememberTicks
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.system.ButtonGlyphs
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.model.ArtStyle
import io.cttech.lighthouse.model.HomeLayout
import io.cttech.lighthouse.model.HomePageLayout
import io.cttech.lighthouse.model.HomeTab
import io.cttech.lighthouse.ui.components.CoverCard
import io.cttech.lighthouse.ui.components.fadingEdges
import io.cttech.lighthouse.ui.components.QuickSettingsButton
import io.cttech.lighthouse.ui.components.QuickSettingsPanel
import io.cttech.lighthouse.ui.components.SearchButton
import io.cttech.lighthouse.ui.components.rememberBluetoothPermissionRequest
import io.cttech.lighthouse.ui.components.rememberBtEpoch
import io.cttech.lighthouse.ui.components.HintBarHeight
import io.cttech.lighthouse.ui.components.HintHost
import io.cttech.lighthouse.ui.components.HostedHintBar
import io.cttech.lighthouse.ui.components.LocalHintHost
import io.cttech.lighthouse.ui.components.TopBar
import io.cttech.lighthouse.ui.components.refocusWhenLost
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val NeutralAccent = Color(0xFF8A93A6)

@Composable
fun HomeScreen(vm: HomeViewModel = viewModel()) {
    if (!vm.state.collectAsStateWithLifecycle().value.loaded) return
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val tab = state.currentTab
    val accent = tab.accent()
    // Read only in the draw phase, so the colour animation never recomposes the screen.
    val themeBg = Lh.colors.background
    val flatBg = !Lh.theme.platformGradient
    val bgTop = animateColorAsState(lerp(accent, themeBg, 0.82f), tween(450), label = "bgTop")
    val platformGlow = animateColorAsState(accent, tween(450), label = "platformGlow")

    val rootFocus = remember { FocusRequester() }
    var quickOpen by remember { mutableStateOf(false) }
    val quickButton = remember { FocusRequester() }
    // Back to the button that opened the panel, like a console's quick menu. Once the panel is gone: it keeps focus to itself.
    var quickClosed by remember { mutableStateOf(false) }
    LaunchedEffect(quickClosed) {
        if (quickClosed) runCatching { quickButton.requestFocus() }
        quickClosed = false
    }
    val (btEpoch, bumpBt) = rememberBtEpoch()
    val requestBt = rememberBluetoothPermissionRequest(onResult = bumpBt)
    val launchIssue by vm.launchIssue.collectAsStateWithLifecycle()
    val coverJob by vm.covers.job.collectAsStateWithLifecycle()
    val optionsFor by vm.optionsFor.collectAsStateWithLifecycle()
    val playTime by vm.playTime.collectAsStateWithLifecycle()
    val pickerFor by vm.covers.pickerFor.collectAsStateWithLifecycle()
    var optionsStart by remember { mutableStateOf(OptionsRow.Play) }
    val collectionsFor by vm.collectionsFor.collectAsStateWithLifecycle()
    val renameFor by vm.renameFor.collectAsStateWithLifecycle()
    val discsFor by vm.discsFor.collectAsStateWithLifecycle()
    val emulatorFor by vm.emulatorFor.collectAsStateWithLifecycle()
    val detailsFor by vm.detailsFor.collectAsStateWithLifecycle()
    val movingFavourite by vm.movingFavourite.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) } // Settings page
    var settingsOnCovers by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) } // all-apps drawer
    var searchOpen by remember { mutableStateOf(false) }
    // The platform Search starts filtered to: the tab it was opened from (none from HOME).
    var searchPlatform by remember { mutableStateOf<String?>(null) }
    val searchIcon = remember { FocusRequester() }
    val settings = io.cttech.lighthouse.system.LocalAppSettings.current
    var setupOpen by remember { mutableStateOf(!settings.setupDone) } // first-run setup (or "Run setup again")
    val coverOffer by vm.covers.offer.collectAsStateWithLifecycle()
    // A crash report from the last run, asked about once (after setup, if that's open); kept in Settings → System → About.
    val scope = rememberCoroutineScope()
    var crashReport by remember { mutableStateOf<io.cttech.lighthouse.system.CrashReports.Report?>(null) }
    LaunchedEffect(setupOpen) {
        if (!setupOpen) crashReport = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            io.cttech.lighthouse.system.CrashReports.takeUnseen(context)
        }
    }
    val accessPrompt = state.showAccessPrompt && !setupOpen // setup asks for access itself
    val busy = crashReport != null || accessPrompt || quickOpen || launchIssue != null || menuOpen || optionsFor != null || pickerFor != null || collectionsFor != null || emulatorFor != null || discsFor != null || renameFor != null || detailsFor != null || drawerOpen || searchOpen || setupOpen
    val showCoverOffer = coverOffer.isNotEmpty() && !busy
    val showcaseOn = if (tab is HomeTab.Home) settings.homeLayout == HomePageLayout.Showcase && state.homeRows.isNotEmpty()
        else settings.layout == HomeLayout.Showcase && state.gamesFor(tab).isNotEmpty()
    val showcase = remember { ShowcaseState() }
    showcase.Settle()
    val gameArt by vm.gameArt.collectAsStateWithLifecycle()
    val artJob by vm.artJob.collectAsStateWithLifecycle()
    val wideCards = settings.artStyle == ArtStyle.WideCard
    // A wide card needs a row that goes sideways.
    val backdropOn = !showcaseOn && settings.artStyle != ArtStyle.Off &&
        !(wideCards && (tab is HomeTab.Home || settings.layout == HomeLayout.Carousel))
    val wideArt: ((io.cttech.lighthouse.model.Game) -> io.cttech.lighthouse.art.GameArt?)? =
        remember(wideCards, gameArt) { if (wideCards) ({ gameArt[it.key] }) else null }
    val showArtOffer = (showcaseOn || settings.artStyle != ArtStyle.Off) && settings.artMode == io.cttech.lighthouse.system.ArtMode.Ask && !busy && !showCoverOffer && state.library.isNotEmpty()
    val overlay = busy || showCoverOffer || showArtOffer

    val ticks = rememberTicks()
    val toggleFavourite = remember(vm, ticks) { { game: io.cttech.lighthouse.model.Game -> vm.toggleFavourite(game); ticks.press() } }
    var rootFocused by remember { mutableStateOf(false) }
    var refocusToken by remember { mutableIntStateOf(0) }
    // As the home app, Back must never leave Lighthouse: it only closes a panel.
    BackHandler(enabled = true) {
        when {
            setupOpen -> return@BackHandler // setup has its own Back handling
            crashReport != null -> crashReport = null
            showCoverOffer -> vm.covers.answerOffer(fetch = false)
            showArtOffer -> vm.answerArtOffer(false)
            pickerFor != null -> vm.covers.closePicker()
            collectionsFor != null -> vm.closeCollections()
            emulatorFor != null -> vm.closeEmulatorPicker()
            discsFor != null -> vm.closeDiscs()
            renameFor != null -> { vm.closeRename(); refocusToken++ }
            optionsFor != null -> vm.closeOptions()
            detailsFor != null -> vm.closeDetails()
            movingFavourite != null -> vm.finishMovingFavourite()
            drawerOpen -> drawerOpen = false
            launchIssue != null -> vm.dismissLaunchIssue()
            searchOpen -> searchOpen = false
            menuOpen -> menuOpen = false
            quickOpen -> quickOpen = false
            else -> return@BackHandler // nothing open: stay put (home app)
        }
        refocusToken++
    }
    // Home button: back to the HOME page from anywhere: Settings, the app drawer and every pop-up close.
    // First-run setup stays (it's how Lighthouse gets set up, and it has its own Skip).
    LaunchedEffect(vm) {
        vm.homePresses.collect {
            quickOpen = false
            crashReport = null
            menuOpen = false
            drawerOpen = false
            searchOpen = false
            vm.closeOptions()
            vm.covers.closePicker()
            vm.closeCollections()
            vm.closeEmulatorPicker()
            vm.closeDiscs()
            vm.closeRename()
            vm.closeDetails()
            vm.finishMovingFavourite()
            vm.dismissLaunchIssue()
            refocusToken++
        }
    }

    // Focus safety net. Controller input only reaches Compose when something is focused, so the root takes
    // focus at once; the shelf then claims it. If a D-pad press ever lands on the root itself (shelf not
    // laid out yet, or focus lost after returning from another app), bump the token so the shelf re-claims it.
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    // Whenever the background itself ends up holding focus (after a restart or an update, or returning from
    // another app), hand it straight back to a card: otherwise A/X/Start do nothing until a D-pad press.
    LaunchedEffect(rootFocused) { if (rootFocused && !overlay) { kotlinx.coroutines.delay(150); refocusToken++ } }
    fun openSearch() {
        searchPlatform = (tab as? HomeTab.PlatformTab)?.platform?.id
        searchOpen = true
    }
    val hintHost = remember { HintHost() }
    CompositionLocalProvider(LocalRefocusToken provides refocusToken, LocalHintHost provides hintHost) {
    Box(
        Modifier
            .fillMaxSize()
            // If nothing at all is focused (after a touch, or back from another app), the root takes focus so
            // the very first controller press works; otherwise Android swallows it switching out of touch mode.
            .refocusWhenLost { rootFocus }
            .focusRequester(rootFocus)
            .onFocusChanged { rootFocused = it.isFocused }
            .focusable()
            // No theme image for this view: the original platform-tinted gradient.
            .drawBehind { if (flatBg) drawRect(themeBg) else drawRect(Brush.verticalGradient(listOf(bgTop.value, themeBg))) }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || overlay) return@onPreviewKeyEvent false
                // Moving a favourite: the lifted card takes every button (◀ ▶ move it, A or B put it down).
                if (movingFavourite != null) return@onPreviewKeyEvent false
                if (event.key == Key.ButtonSelect) { vm.refreshSettingsInfo(); menuOpen = true; return@onPreviewKeyEvent true }
                // B with nothing open: the app drawer (like a console's "all software" list).
                if (event.key == Key.ButtonB) { drawerOpen = true; return@onPreviewKeyEvent true }
                // A press that lands on the background (no card focused yet) restores focus instead of being lost.
                if (rootFocused && (event.key in DPadKeys || event.key in CardKeys)) { refocusToken++; return@onPreviewKeyEvent true }
                when (event.key) {
                    Key.ButtonL1 -> { vm.moveTab(-1); if (state.tabs.size > 1) ticks.move(); true }
                    Key.ButtonR1 -> { vm.moveTab(+1); if (state.tabs.size > 1) ticks.move(); true }
                    // HOME has no layouts to switch, so Y searches there.
                    Key.ButtonY -> { if (tab is HomeTab.Home) openSearch() else vm.toggleLayout(); true }
                    else -> false
                }
            },
    ) {
        ThemeBackground(tab.key) { platformGlow.value }
        // Always here, so the art fades out when a tab without Showcase comes up.
        Backdrop(wordy = tab !is HomeTab.Home && settings.layout == HomeLayout.ListDetails) {
            if (backdropOn) showcase.gameOn(tab.key, state.library)?.let { softPicture(it, gameArt[it.key]) } else null
        }
        ShowcaseArt { if (showcaseOn) showcase.gameOn(tab.key, state.library).let { g -> showcasePicture(g, g?.let { gameArt[it.key] }) } else null }
        // Pop-ups and Settings are drawn over HOME; while one is open TalkBack shouldn't wander into HOME behind it.
        Column(Modifier.fillMaxSize().then(if (overlay) Modifier.clearAndSetSemantics {} else Modifier)) {
            TopBar(state.tabs, state.selectedTab, onSelect = vm::selectTab) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SearchButton(searchIcon, ::openSearch)
                    QuickSettingsButton(quickButton, btEpoch) { quickOpen = true }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val textScale = textScale()
            val metrics = remember(settings.cardSize, maxWidth, maxHeight, textScale) { CardMetrics.of(settings.cardSize, maxWidth, maxHeight, textScale) }
            CompositionLocalProvider(LocalCardMetrics provides metrics) {
            AnimatedContent(
                targetState = Triple(tab, settings.layout, settings.homeLayout),
                transitionSpec = {
                    val dir = state.tabDirection
                    val tabChanged = initialState.first.key != targetState.first.key
                    if (tabChanged) {
                        (slideInHorizontally(tween(260)) { it / 6 * dir } + fadeIn(tween(260)))
                            .togetherWith(slideOutHorizontally(tween(200)) { -it / 6 * dir } + fadeOut(tween(160)))
                    } else {
                        fadeIn(tween(220)).togetherWith(fadeOut(tween(160)))
                    }
                },
                contentKey = { (t, l, h) -> t.key + if (t is HomeTab.Home) h.name else l.name },
                modifier = Modifier.fillMaxSize(),
                label = "homeBody",
            ) { (shownTab, layout, homeLayout) ->
                val games = state.gamesFor(shownTab)
                // Kept while nothing in it changes, so moving along a shelf doesn't redraw every card on it.
                val actions = remember(shownTab, state.favourites) {
                    CardActions(
                        accent = shownTab.accent(),
                        favourites = state.favourites,
                        onFocused = { i, game ->
                            vm.onFocused(shownTab, i, game)
                            showcase.focused = ShowcaseState.Showing(shownTab.key, io.cttech.lighthouse.model.HomeItem.GameItem(game))
                        },
                        onLaunch = vm::launch,
                        onToggleFavourite = toggleFavourite,
                        onOptions = vm::openOptions,
                    )
                }
                // Collected here, not at the top: a D-pad press then only touches the shelf, not the whole screen.
                val focus by vm.focus.collectAsStateWithLifecycle()
                val remembered = focus[shownTab.key]
                val focusIndex = remember(state, shownTab, remembered) { state.focusIndexFor(shownTab, remembered) }
                val showcaseInfo: @Composable () -> Unit = {
                    val infos by vm.gameInfos.collectAsStateWithLifecycle()
                    ShowcaseInfo(showcase, shownTab.key, state.library, gameArt, infos, playTime)
                }
                // Re-key on size so removing the focused favourite rebuilds the shelf and restores focus.
                key(games.size) {
                    when {
                        shownTab is HomeTab.Home -> HomeDashboard(
                            rows = state.homeRows,
                            statusLine = state.statusLine, // cover progress shows in the pill instead
                            rememberedKey = remembered?.gameKey,
                            actions = actions,
                            movingFavourite = movingFavourite,
                            onMoveFavourite = vm::moveFavourite,
                            onDoneMoving = vm::finishMovingFavourite,
                            onFocusedKey = vm::onHomeFocused,
                            onOpenPlatform = vm::selectTab,
                            wideArt = wideArt,
                            showcase = showcaseInfo.takeIf { homeLayout == HomePageLayout.Showcase },
                            onFocusedItem = { showcase.focused = ShowcaseState.Showing(shownTab.key, it) },
                            refocus = accessPrompt, // quick-settings panels hand focus back to their icon instead
                        )
                        games.isEmpty() -> EmptyShelf(shownTab, refocus = accessPrompt)
                        layout == HomeLayout.Carousel -> CarouselShelf(games, focusIndex, actions, refocus = accessPrompt, wideArt = wideArt)
                        layout == HomeLayout.Showcase -> {
                            LaunchedEffect(Unit) { vm.loadGameInfo(games, games.getOrNull(focusIndex)) }
                            ShowcaseShelf(
                                games, focusIndex, actions, refocus = accessPrompt, cardSize = settings.cardSize,
                                info = showcaseInfo,
                            )
                        }
                        layout == HomeLayout.ListDetails -> ListDetailsShelf(
                            games, focusIndex, actions, refocus = accessPrompt,
                            vm = vm, playTime = playTime,
                        )
                        else -> GridShelf(games, focusIndex, actions, refocus = accessPrompt)
                    }
                }
            }
            }
            }
            Spacer(Modifier.height(HintBarHeight)) // the hint bar is drawn above the pop-ups, further down
        }
        if (quickOpen) {
            QuickSettingsPanel(btEpoch, onBtPermission = requestBt) {
                quickOpen = false
                quickClosed = true
            }
        }
        CoverJobPill(if (coverJob?.running == true) coverJob else artJob ?: coverJob,
            // Showcase has covers right down to the hints: beside those instead, on screens wide enough for both.
            if (showcaseOn && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 900) Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 2.dp)
            else Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 52.dp),
        )
        // The game menu, collections, cover picker and launch problem dialog open from a card: inside Search while it's open,
        // since Search keeps focus to itself.
        val launchIssueDialog: @Composable () -> Unit = {
            launchIssue?.let { issue ->
                LaunchIssueDialog(
                    issue = issue,
                    onDismiss = { vm.dismissLaunchIssue(); refocusToken++ },
                    onGrantWithRoot = vm::grantStorageAndRetry,
                    onOpenAppInfo = vm::openAppInfo,
                    onOpenApp = vm::openApp,
                    onPlayAnyway = vm::playPending,
                )
            }
        }
        val gameMenus: @Composable () -> Unit = {
            detailsFor?.let { shown ->
                // The library's copy, so a favourite or a new cover shows straight away.
                val g = state.library.firstOrNull { it.key == shown.key } ?: shown
                GameDetailsPage(
                    game = g,
                    vm = vm,
                    isFavourite = g.key in state.favourites,
                    playedMs = playTime[g.key],
                    onPlay = { vm.launch(g) },
                    onToggleFavourite = { toggleFavourite(g) },
                    onChangeCover = { vm.openCoverPicker(g) },
                    active = pickerFor == null && discsFor == null,
                    onClose = { vm.closeDetails(); refocusToken++ },
                )
            }
            // B on one of the menu's own panels: back to the menu, on the row that opened it.
            fun backToOptions(g: Game, row: OptionsRow) { optionsStart = row; vm.openOptions(g) }
            optionsFor?.let { g ->
                DisposableEffect(g.key) { onDispose { optionsStart = OptionsRow.Play } }
                GameOptionsSheet(
                    game = g,
                    isFavourite = g.key in state.favourites,
                    playedMs = playTime[g.key],
                    onPlay = { vm.launch(g) },
                    onDetails = { vm.openDetails(g) },
                    onToggleFavourite = { toggleFavourite(g) },
                    onMoveInFavourites = if (vm.canMoveFavourite(g)) ({ vm.startMovingFavourite(g); refocusToken++ }) else null,
                    collectionCount = state.collections.count { g.key in it.keys },
                    onCollections = { vm.openCollections(g) },
                    // Read here, so a choice made in its pop-up shows when the menu is opened again.
                    emulator = remember(g.key, settings.gameEmulators, settings.emulatorChoice) { vm.emulatorChoices(g) }?.let { c ->
                        c.active.displayName
                    },
                    startOn = optionsStart,
                    onEmulator = { vm.openEmulatorPicker(g) },
                    onToggleCountsAsGame = { vm.toggleCountsAsGame(g) },
                    onRename = { vm.openRename(g) },
                    onHide = {
                        if (g.platformId == io.cttech.lighthouse.library.PlatformCatalog.SHORTCUTS) {
                            vm.removeShortcut(g); refocusToken++
                            Toast.makeText(context, "${g.title} removed", Toast.LENGTH_SHORT).show()
                        } else {
                            vm.hide(g); refocusToken++
                            Toast.makeText(context, "${g.title} hidden. Unhide it in Settings → Library.", Toast.LENGTH_LONG).show()
                        }
                    },
                    onClose = { vm.closeOptions(); refocusToken++ },
                )
            }
            renameFor?.let { g ->
                RenamePopup(
                    game = g,
                    onRename = {
                        vm.rename(g, it)
                        scope.launch {
                            // The pop-up stays (and keeps focus) until the shelf behind it is in its new order, so focus
                            // returns to the game where it is now.
                            kotlinx.coroutines.withTimeoutOrNull(2_000) {
                                vm.state.first { s -> s.library.none { l -> l.key == g.key && l.title != settings.titleOf(l) } }
                            }
                            repeat(3) { withFrameNanos { } }
                            vm.closeRename()
                            refocusToken++
                        }
                    },
                    onBack = { vm.closeRename(); backToOptions(g, OptionsRow.Rename) },
                    onClose = { vm.closeRename(); refocusToken++ },
                )
            }
            collectionsFor?.let { g ->
                CollectionsPicker(
                    game = g,
                    collections = state.collections,
                    onToggle = { id -> vm.toggleInCollection(id, g) },
                    onCreate = { name -> vm.createCollection(name, g) },
                    onBack = { vm.closeCollections(); backToOptions(g, OptionsRow.Collections) },
                    onClose = { vm.closeCollections(); refocusToken++ },
                )
            }
            emulatorFor?.let { g ->
                val choices = remember(g.key, settings.gameEmulators) { vm.emulatorChoices(g) }
                if (choices == null) {
                    // Nothing left to choose between (an emulator was uninstalled): close instead of showing one option.
                    LaunchedEffect(Unit) { vm.closeEmulatorPicker(); refocusToken++ }
                } else {
                    // null: the platform's emulator, so the game follows Settings → Emulators again.
                    io.cttech.lighthouse.ui.settings.OptionPicker(
                        title = "Emulator",
                        lines = listOf(g.title),
                        picture = gamePicture(g, small = true),
                        options = listOf<io.cttech.lighthouse.launch.LaunchProfile?>(null) + choices.installed,
                        selected = choices.chosen,
                        label = { it?.displayName ?: "Platform's emulator (${choices.platformDefault.displayName})" },
                        detail = { if (it == null) "Follows Settings → Emulators" else null },
                        onPick = { vm.setGameEmulator(g, it?.id); vm.closeEmulatorPicker(); refocusToken++ },
                        onBack = { vm.closeEmulatorPicker(); backToOptions(g, OptionsRow.Emulator) },
                        onClose = { vm.closeEmulatorPicker(); refocusToken++ },
                    )
                }
            }
            discsFor?.let { choice ->
                // Opened from a details page: focus goes back to its Play button, not to the shelf behind.
                fun close() { vm.closeDiscs(); if (detailsFor == null) refocusToken++ }
                io.cttech.lighthouse.ui.settings.OptionPicker(
                    title = "Which disc?",
                    lines = listOf(choice.game.title),
                    picture = gamePicture(choice.game, small = true),
                    options = choice.discs,
                    selected = choice.last,
                    label = { it.label },
                    detail = { if (it == choice.last) "Played last" else null },
                    onPick = { close(); vm.playDisc(choice.game, it) },
                    onClose = ::close,
                )
            }
            pickerFor?.let { g ->
                CoverPicker(
                    g, vm,
                    // Settings draws over everything, so Search (which keeps focus to itself) closes first.
                    onSetUpKey = { vm.covers.closePicker(); vm.closeDetails(); searchOpen = false; settingsOnCovers = true; menuOpen = true },
                    // Opened from a details page: focus goes back to its cover, not to the shelf behind.
                    onClose = { vm.covers.closePicker(); if (detailsFor == null) refocusToken++ },
                )
            }
        }
        if (searchOpen) SearchScreen(
            games = remember(state.gamesByTab) { state.library },
            platforms = state.tabs.mapNotNull { (it as? HomeTab.PlatformTab)?.platform },
            favourites = state.favourites,
            played = state.played,
            initialPlatform = searchPlatform,
            actions = CardActions(
                accent = NeutralAccent,
                favourites = state.favourites,
                onFocused = { _, _ -> },
                onLaunch = vm::launch,
                onToggleFavourite = toggleFavourite,
                onOptions = vm::openOptions,
            ),
            onClose = { searchOpen = false; refocusToken++ },
            covered = optionsFor != null || detailsFor != null || renameFor != null || collectionsFor != null || emulatorFor != null || discsFor != null || pickerFor != null || launchIssue != null,
        ) { gameMenus(); launchIssueDialog() }
        else gameMenus()
        if (drawerOpen) AppDrawer(
            hiddenState = { pkg ->
                val key = io.cttech.lighthouse.data.db.gameKey(io.cttech.lighthouse.library.PlatformCatalog.ANDROID, pkg)
                if (key in state.libraryAppKeys) key in state.hiddenKeys else null
            },
            onSetHidden = vm::setAppHidden,
            onClose = { drawerOpen = false; refocusToken++ },
        )
        if (menuOpen) {
            io.cttech.lighthouse.ui.settings.SettingsScreen(
                vm = vm,
                hidden = state.hidden,
                onUnhide = vm::unhide,
                collections = state.collections,
                onRunSetup = { menuOpen = false; setupOpen = true },
                onClose = { menuOpen = false; settingsOnCovers = false; refocusToken++ },
                openOnCovers = settingsOnCovers,
            )
        }
        crashReport?.let { report ->
            CrashReportDialog(
                report, afterCrash = true,
                onDelete = {
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) { io.cttech.lighthouse.system.CrashReports.deleteAll(context) }
                    crashReport = null; refocusToken++
                },
                onClose = { crashReport = null; refocusToken++ },
            )
        }
        if (showCoverOffer) {
            CoverOfferDialog(
                count = coverOffer.size,
                hasKey = settings.steamGridDbKey.isNotBlank(),
                onFind = { vm.covers.answerOffer(fetch = true); refocusToken++ },
                onAlways = { vm.covers.answerOffer(fetch = true, always = true); refocusToken++ },
                onNotNow = { vm.covers.answerOffer(fetch = false); refocusToken++ },
            )
        }
        if (showArtOffer) {
            ArtOfferDialog(onYes = { vm.answerArtOffer(true); refocusToken++ }, onNo = { vm.answerArtOffer(false); refocusToken++ })
        }
        if (setupOpen) {
            io.cttech.lighthouse.ui.settings.SetupWizard(vm) {
                settings.updateSetupDone(true)
                setupOpen = false
                // Setup's Covers step already asked, so no "N games have no cover" straight after it.
                vm.covers.afterSetup { vm.rescanLibrary() }
                refocusToken++
            }
        }
        if (!searchOpen) launchIssueDialog()
        if (accessPrompt) {
            AccessPrompt(
                onGrant = { vm.storageAccessIntent()?.let { runCatching { context.startActivity(it) } } },
                onDismiss = vm::dismissAccessPrompt,
            )
        }
        // Background uninstalls (app drawer): over the drawer and HOME alike, without blocking anything.
        UninstallPill(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 52.dp))
        // Above the pop-ups' dimming so it stays readable; Settings and setup draw their own.
        if (!menuOpen && !setupOpen) HostedHintBar(
            hintHost,
            modifier = Modifier.align(Alignment.BottomCenter),
            onTap = { b ->
                when (b) {
                    "B" -> drawerOpen = true
                    ButtonGlyphs.SELECT -> { vm.refreshSettingsInfo(); menuOpen = true }
                    "Y" -> if (tab is HomeTab.Home) openSearch() else vm.toggleLayout()
                }
            },
            hints = buildList {
                add("B" to "Apps")
                add("Y" to if (tab is HomeTab.Home) "Search" else nextLayout(settings.layout).label)
                add(ButtonGlyphs.SELECT to "Settings")
                add(ButtonGlyphs.START to "Options")
                add("X" to "Favourite")
                add("A" to "Play")
            },
        )
    }
    }
}


internal class CardActions(
    val accent: Color,
    val favourites: Set<String>,
    /** The card's place on the shelf, and its game. */
    val onFocused: (Int, Game) -> Unit,
    val onLaunch: (Game) -> Unit,
    val onToggleFavourite: (Game) -> Unit,
    val onOptions: (Game) -> Unit,
)

@Composable
internal fun CarouselShelf(
    games: List<Game>, initialFocus: Int, actions: CardActions, refocus: Boolean,
    /** Game art as wide cards: a game's art, for the focused card to open into. */
    wideArt: ((Game) -> io.cttech.lighthouse.art.GameArt?)? = null,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialFocus)
    val scope = rememberCoroutineScope()
    val requester = remember { FocusRequester() }
    var focused by remember { mutableIntStateOf(initialFocus) }
    val current = games.getOrNull(focused) ?: games.first()
    FollowMovedGame(games, initialFocus, { focused }) { focused = it; listState.scrollToItem(it) }
    val m = LocalCardMetrics.current

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        Column(Modifier.padding(horizontal = 40.dp).height(m.carouselTitle)) {
            Text(current.title, color = Lh.colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(current.detailLine(), color = Lh.colors.textMuted, fontSize = 15.sp)
        }
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(start = 40.dp, end = 600.dp, top = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.keepSideways().fillMaxWidth().height(m.carouselRowHeight),
        ) {
            itemsIndexed(games, key = { _, g -> g.key }) { i, game ->
                // Growth is drawn, not laid out: the focused card scales from its top-left corner and the
                // cards after it slide right by the extra width. No re-measuring while the row scrolls.
                val grow by animateFloatAsState(if (i == focused) 1f else 0f, tween(200), label = "grow")
                val shift by animateFloatAsState(if (i > focused) 1f else 0f, tween(200), label = "shift")
                CoverCard(
                    game = game,
                    accent = actions.accent,
                    isFavourite = game.key in actions.favourites,
                    focusedScale = 1f,
                    drawnScale = 1f + m.carouselGrowth,
                    width = m.carouselSlot,
                    wide = wideArt?.invoke(game),
                    modifier = Modifier
                        .graphicsLayer {
                            val s = 1f + m.carouselGrowth * grow
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = m.carouselExtra.toPx() * shift
                        }
                        .then(if (i == initialFocus) Modifier.focusRequester(requester) else Modifier),
                    onFocused = {
                        focused = i
                        actions.onFocused(i, game)
                        scope.launch { listState.animateScrollToItem(i) }
                    },
                    onLaunch = { actions.onLaunch(game) },
                    onToggleFavourite = { actions.onToggleFavourite(game) },
                    onOptions = { actions.onOptions(game) },
                )
            }
        }
    }
    RestoreFocus(requester, refocus)
}

@Composable
internal fun GridShelf(games: List<Game>, initialFocus: Int, actions: CardActions, refocus: Boolean) {
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = initialFocus)
    val requester = remember { FocusRequester() }
    var focused by remember { mutableIntStateOf(initialFocus) }
    val current = games.getOrNull(focused) ?: games.first()
    FollowMovedGame(games, initialFocus, { focused }) { focused = it; gridState.scrollToItem(it) }
    // The focused row goes to the top (the grid scrolls to an item's row), so it's never under the bottom fade;
    // the last rows simply scroll to the end.
    LaunchedEffect(focused) { gridState.animateScrollToItem(focused) }

    Column(Modifier.fillMaxSize()) {
        Text(
            current.title,
            color = Lh.colors.text,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(LocalCardMetrics.current.gridMin),
            state = gridState,
            modifier = Modifier.keepSideways().fadingEdges(gridState, 40.dp, vertical = true),
            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(games, key = { _, g -> g.key }) { i, game ->
                CoverCard(
                    game = game,
                    accent = actions.accent,
                    isFavourite = game.key in actions.favourites,
                    modifier = if (i == initialFocus) Modifier.focusRequester(requester) else Modifier,
                    onFocused = { focused = i; actions.onFocused(i, game) },
                    onLaunch = { actions.onLaunch(game) },
                    onToggleFavourite = { actions.onToggleFavourite(game) },
                    onOptions = { actions.onOptions(game) },
                )
            }
        }
    }
    RestoreFocus(requester, refocus)
}

/**
 * Puts focus on the remembered item once the shelf is laid out, and again whenever an overlay
 * (e.g. the access prompt) goes away — otherwise focus is left nowhere and the controller does nothing.
 */
@Composable
internal fun RestoreFocus(requester: FocusRequester, overlayShowing: Boolean) {
    val token = LocalRefocusToken.current
    val missed = remember { booleanArrayOf(false) }
    LaunchedEffect(requester, overlayShowing, token) {
        missed[0] = false
        if (overlayShowing) return@LaunchedEffect
        // The target item may not be composed on the first frame (rows still loading, lazy lists measuring):
        // keep trying for a few frames instead of failing silently once.
        // requestFocus() throws until the requester's item is attached.
        repeat(30) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
        missed[0] = true
    }
    // Android 11 / 12 in touch mode (a cold start): the first controller press ends it, then the shelf takes focus.
    io.cttech.lighthouse.ui.components.RetryWhenTouchModeEnds(requester, missed, requester)
}

/**
 * The order of the shelf changed (a game was renamed or added): the focused game may be in another place, which is
 * [index] now. [follow] goes there; a lazy list has to scroll to it before it can have focus.
 */
@Composable
internal fun FollowMovedGame(games: List<Game>, index: Int, focused: () -> Int, follow: suspend (Int) -> Unit) {
    LaunchedEffect(games) { if (index != focused() && index in games.indices) follow(index) }
}

/** Bumped when focus must be re-claimed by the visible shelf (see the root's D-pad safety net). */
internal val LocalRefocusToken = androidx.compose.runtime.compositionLocalOf { 0 }

private val DPadKeys = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
/** Buttons a focused card handles (Play, Favourite, Options): lost if no card has focus yet. */
private val CardKeys = setOf(Key.ButtonA, Key.ButtonX, Key.ButtonStart)

@Composable
private fun EmptyShelf(tab: HomeTab, refocus: Boolean) {
    // Focusable so the controller always has somewhere to be (L1/R1 only reach focused content).
    val requester = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().focusRequester(requester).focusable(), contentAlignment = Alignment.Center) {
        Text(
            if (tab is HomeTab.Home) "No favourites yet. Press X on a game to add it." else "Nothing here yet.",
            color = Lh.colors.textMuted,
            fontSize = 18.sp,
        )
    }
    RestoreFocus(requester, refocus)
}

private fun Game.detailLine(): String = listOfNotNull(subtitle, year?.toString()).joinToString(" · ").ifEmpty { " " }

private fun HomeTab.accent(): Color = when (this) {
    HomeTab.Home -> NeutralAccent
    is HomeTab.PlatformTab -> platform.accent
}

/** "  ·  Finding covers 12/31" while a cover job runs; a short summary once it has finished. */
private fun io.cttech.lighthouse.covers.CoverJob?.statusSuffix(): String = when {
    this == null -> ""
    running -> "  ·  $label $done/$total"
    else -> "  ·  $label: $found new"
}

/** Small non-blocking progress pill (bottom-left) while covers download; fades out a few seconds after. */
@Composable
private fun CoverJobPill(job: io.cttech.lighthouse.covers.CoverJob?, modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(job) {
        visible = job != null
        if (job != null && !job.running) { kotlinx.coroutines.delay(4_000); visible = false }
    }
    androidx.compose.animation.AnimatedVisibility(visible && job != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        val j = job ?: return@AnimatedVisibility
        Column(
            Modifier
                .background(Lh.colors.surface.copy(alpha = 0.92f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .width(260.dp),
        ) {
            Text(
                if (j.running) "${j.label} · ${j.done}/${j.total}" else "${j.label}: ${j.found} new",
                color = Lh.colors.text, fontSize = 14.sp,
            )
            if (j.running && j.total > 0) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).background(Lh.colors.text.copy(alpha = 0.15f), androidx.compose.foundation.shape.RoundedCornerShape(50))) {
                    Box(Modifier.fillMaxWidth(j.done / j.total.toFloat()).height(4.dp).background(Lh.colors.accent, androidx.compose.foundation.shape.RoundedCornerShape(50)))
                }
            }
        }
    }
}

/**
 * The theme's background for this view (HOME, a platform tab…), cross-faded on tab changes, with the
 * theme's scrim on top. Draws nothing when the theme has no image, leaving the tinted gradient.
 */
@Composable
private fun ThemeBackground(viewKey: String, tint: () -> Color) {
    val theme = Lh.theme
    val model = theme.backgroundFor(viewKey) ?: return
    androidx.compose.animation.Crossfade(model, animationSpec = tween(350), label = "themeBackground") { m ->
        coil3.compose.AsyncImage(
            model = m,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
    if (theme.platformTint > 0f) {
        // Top right, where the art's interest is meant to be; read in the draw phase like the gradient behind.
        Box(Modifier.fillMaxSize().drawBehind {
            val c = tint()
            drawRect(Brush.radialGradient(
                listOf(c.copy(alpha = theme.platformTint), c.copy(alpha = theme.platformTint * 0.3f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.2f),
                radius = size.maxDimension * 0.6f,
            ))
        })
    }
    if (theme.scrim > 0f) Box(Modifier.fillMaxSize().background(theme.scrimColor))
}

/** "Uninstalling Big Game…" while an uninstall started from the app drawer runs in the background. */
@Composable
private fun UninstallPill(modifier: Modifier) {
    val running by io.cttech.lighthouse.system.Uninstaller.running.collectAsStateWithLifecycle()
    val job = running.lastOrNull() ?: return
    Row(
        modifier
            .background(Lh.colors.surface.copy(alpha = 0.95f), androidx.compose.foundation.shape.RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .then(Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), color = Lh.colors.text, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        val more = running.size - 1
        Text(
            "Uninstalling ${job.label}…" + if (more > 0) " (+$more)" else "",
            color = Lh.colors.text, fontSize = 14.sp,
        )
    }
}
