package io.cttech.lighthouse.ui.home

import io.cttech.lighthouse.ui.components.onTap
import io.cttech.lighthouse.ui.components.tickOnFocus
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import io.cttech.lighthouse.library.PlatformCatalog
import io.cttech.lighthouse.metadata.GameInfo
import io.cttech.lighthouse.metadata.InfoSource
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.system.PlayTime
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.ui.components.CoverCard
import io.cttech.lighthouse.ui.components.FocusOnAppear
import io.cttech.lighthouse.ui.components.HintBarHeight
import io.cttech.lighthouse.ui.components.PillButton
import io.cttech.lighthouse.ui.components.ProvideHints
import io.cttech.lighthouse.ui.components.silentWhen
import io.cttech.lighthouse.ui.components.trapFocus
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Where the details page is with the game's libretro entry. */
private sealed interface InfoState {
    data object Loading : InfoState
    /** Not fetched yet: the platform's database (ROMs), or the game's Steam / Wikipedia entry. */
    data object NotDownloaded : InfoState
    data class Downloading(val progress: Float) : InfoState
    data object DownloadFailed : InfoState
    data object NotFound : InfoState
    data class Found(val info: GameInfo) : InfoState
}

/**
 * A game's details: cover, what the libretro database knows about it (genre, year, developer, players,
 * description), play time and the emulator it opens in. A plays, X favourites, B goes back; ▼ reaches the
 * description, which ▲ ▼ then scroll, and below it the screenshots. The game's art fills the page behind. Game info is downloaded per platform, only when the user presses Download.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun GameDetailsPage(
    game: Game,
    vm: HomeViewModel,
    isFavourite: Boolean,
    playedMs: Long?,
    onPlay: () -> Unit,
    onToggleFavourite: () -> Unit,
    /** A (or a tap) on the cover: the cover picker, which also removes a cover. */
    onChangeCover: () -> Unit,
    /** False while a pop-up (the cover picker, which disc) is open over the page: it must be able to take focus. */
    active: Boolean = true,
    onClose: () -> Unit,
) {
    val platform = PlatformCatalog.byId(game.platformId)
    val accent = platform?.accent ?: Lh.colors.accent
    val play = remember { FocusRequester() }
    val cover = remember { FocusRequester() }
    var coverFocused by remember { mutableStateOf(false) }
    // Back from a pop-up: focus returns to what opened it, the cover (cover picker) or Play (which disc).
    var openedBy by remember { mutableStateOf(cover) }
    var pickerWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (!active) { pickerWasOpen = true; return@LaunchedEffect }
        if (!pickerWasOpen) return@LaunchedEffect
        pickerWasOpen = false
        repeat(30) { androidx.compose.runtime.withFrameNanos { }; if (runCatching { openedBy.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
    }
    // A button can go away while it's focused (Get game info, once pressed): without this the D-pad had nowhere to start from.
    var pageFocused by remember { mutableStateOf(true) }
    LaunchedEffect(pageFocused, active) {
        if (pageFocused || !active) return@LaunchedEffect
        repeat(3) { androidx.compose.runtime.withFrameNanos { } } // focus on its way from one button to another
        repeat(30) { if (runCatching { play.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; androidx.compose.runtime.withFrameNanos { } }
    }
    fun changeCover() { openedBy = cover; onChangeCover() }
    val scope = rememberCoroutineScope()
    val gameArt by vm.gameArt.collectAsStateWithLifecycle()
    val art = gameArt[game.key]
    val shots = art?.screenshots.orEmpty()
    val gallery = remember(game.key) { ScreenshotsState() }
    val descriptionFocus = remember { FocusRequester() }
    var info by remember(game.key) { mutableStateOf<InfoState>(InfoState.Loading) }
    var lastPlayed by remember(game.key) { mutableStateOf<Long?>(null) }
    val emulator = remember(game.key) { vm.emulatorName(game) }

    val source = remember(game.key, game.isGame) { vm.gameInfoSource(game) }
    var needsDatabase by remember(game.key) { mutableStateOf(vm.gameInfoNeedsDatabase(game)) }
    var canTopUp by remember(game.key) { mutableStateOf(false) }
    var renaming by remember(game.key) { mutableStateOf(false) }
    var typedName by remember(game.key) { mutableStateOf("") }
    /** The user's own description of the game, and whether it's being written. */
    var own by remember(game.key) { mutableStateOf<String?>(null) }
    var describing by remember(game.key) { mutableStateOf(false) }
    val describe = remember { FocusRequester() }
    suspend fun load() {
        own = vm.ownDescription(game)
        needsDatabase = vm.gameInfoNeedsDatabase(game)
        canTopUp = vm.gameInfoCanTopUp(game)
        typedName = vm.gameInfoTypedName(game) ?: game.title
        info = when {
            !vm.gameInfoReady(game) -> InfoState.NotDownloaded
            else -> vm.findGameInfo(game)?.takeIf { it.source != GameInfo.SOURCE_OWN }?.let { InfoState.Found(it) } ?: InfoState.NotFound
        }
    }
    suspend fun fetch() {
        info = InfoState.Downloading(-1f)
        val ok = vm.fetchGameInfo(game) { p -> info = InfoState.Downloading(p) }
        if (ok) load() else info = InfoState.DownloadFailed
    }
    LaunchedEffect(game.key) {
        lastPlayed = vm.lastPlayed(game.key)
        load()
        // Automatic game info: no button to press.
        if ((info == InfoState.NotDownloaded || canTopUp) && vm.gameInfoAutomatic) fetch()
    }
    fun lookUpAs(name: String) {
        renaming = false
        scope.launch {
            info = InfoState.Downloading(-1f)
            if (vm.lookUpGameAs(game, name)) load() else info = InfoState.DownloadFailed
        }
    }
    fun download() { scope.launch { fetch() } }
    /** Closes the description editor, back to the button that opened it (or Play, if that's gone). */
    suspend fun endDescribing() {
        describing = false
        repeat(10) { androidx.compose.runtime.withFrameNanos { }; if (runCatching { describe.requestFocus() }.getOrDefault(false)) return }
        runCatching { play.requestFocus() }
    }
    /** Closes the full-screen screenshot, back to it in the row. */
    fun closeScreenshot() {
        gallery.open = null
        scope.launch { repeat(10) { androidx.compose.runtime.withFrameNanos { }; if (runCatching { gallery.requester.requestFocus() }.getOrDefault(false)) return@launch } }
    }
    /** B: an open screenshot closes or a text being typed is cancelled first, then the page closes. */
    fun back() { if (gallery.open != null) closeScreenshot() else if (describing) scope.launch { endDescribing() } else onClose() }
    androidx.activity.compose.BackHandler(enabled = describing || gallery.open != null) { back() }

    if (active) ProvideHints(listOf("B" to if (describing) "Cancel" else "Back", "X" to if (isFavourite) "Unfavourite" else "Favourite", "A" to if (coverFocused) "Change cover" else "Select")) { b ->
        when (b) { "B" -> back(); "X" -> onToggleFavourite(); "A" -> if (coverFocused) changeCover() }
    }
    val found = (info as? InfoState.Found)?.info
    val hasDescription = found?.description != null || (found == null && own != null)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (active) Modifier.trapFocus() else Modifier)
            .onFocusChanged { pageFocused = it.hasFocus }
            .background(Lh.colors.background)
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent), endY = 600f))
            .onTap {} // taps don't reach the page behind
            // After the children: B while typing a name only closes the keyboard (the text field takes it first).
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.ButtonB, Key.Escape, Key.Back -> { back(); true }
                    Key.ButtonX -> { onToggleFavourite(); true }
                    else -> false
                }
            },
    ) {
        // Small handhelds (4:3 at ~430dp wide, square ones): a smaller cover and title, facts in one column.
        val maxWidth = maxWidth
        val maxHeight = maxHeight
        val compact = maxWidth < 600.dp
        // Bigger ones: the screenshots along the bottom, and the page scrolls if that leaves too little for the rest.
        // Not while typing: the keyboard needs the room.
        val shotsBelow = !compact && shots.isNotEmpty()
        val showShots = shots.isNotEmpty() && !describing && !renaming
        val shotHeight = if (compact) 110.dp else if (maxHeight < 700.dp) 130.dp else 170.dp
        val inView = maxHeight - HintBarHeight - 24.dp
        val topHeight = (inView - shotHeight - 24.dp - 30.dp * io.cttech.lighthouse.ui.components.textScale().coerceAtLeast(1f)).coerceAtLeast(0.dp)
        val coverRoom = if (shotsBelow) (topHeight - 40.dp).coerceAtLeast(210.dp) else maxHeight - HintBarHeight - 80.dp
        val coverWidth = min(min(240.dp, coverRoom * (2f / 3f)), maxWidth * if (compact) 0.3f else 0.4f)
        val outerScroll = rememberScrollState()
        // Back on the cover or the buttons: the logo above them comes back into view too.
        var atTop by remember { mutableStateOf(true) }
        LaunchedEffect(atTop) { if (atTop) { androidx.compose.runtime.withFrameNanos { }; outerScroll.animateScrollTo(0) } }
        var atShots by remember { mutableStateOf(false) }
        LaunchedEffect(atShots) { if (atShots) { androidx.compose.runtime.withFrameNanos { }; outerScroll.animateScrollTo(outerScroll.maxValue) } }
        DetailsBackdrop(remember(game.coverPath, art) { detailsPicture(game, art) })
        val edge = if (compact) 16.dp else 32.dp
        val screenshots: @Composable () -> Unit = {
            ScreenshotRow(shots, gallery, above = if (hasDescription) descriptionFocus else play, cardHeight = shotHeight, edge = if (compact) 0.dp else edge, modifier = Modifier.onFocusChanged { atShots = it.hasFocus }.padding(top = 10.dp))
        }
        Column(
            Modifier.fillMaxSize().silentWhen(gallery.open != null)
                .padding(top = if (compact) 12.dp else if (shotsBelow) 16.dp else 24.dp, bottom = HintBarHeight + 8.dp)
                .then(if (shotsBelow) Modifier.verticalScroll(outerScroll) else Modifier),
        ) {
        // Upright there's room to spare: the screenshots come straight after the rest rather than at the very bottom.
        val fill = if (shotsBelow) Modifier.heightIn(min = if (maxWidth > maxHeight) topHeight else 0.dp) else Modifier.weight(1f)
        Row(fill.fillMaxWidth().padding(horizontal = edge)) {
            Column(Modifier.onFocusChanged { if (it.hasFocus) atTop = true }, horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                CoverCard(
                    game = game,
                    accent = accent,
                    isFavourite = isFavourite,
                    modifier = Modifier.width(coverWidth).focusRequester(cover).onFocusChanged { coverFocused = it.isFocused },
                    onFocused = {},
                    onLaunch = ::changeCover, // A on the cover changes it; Play is the button beside it
                    onToggleFavourite = onToggleFavourite,
                )
                Text(
                    if (game.coverPath == null) "Add a cover" else "Change cover",
                    color = if (coverFocused) Lh.colors.text else Lh.colors.textMuted.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Spacer(Modifier.width(if (compact) 16.dp else 28.dp))
            // Small screens: the whole side scrolls (the description's ▲ ▼ move it); big ones keep the
            // description in its own scrolling box under fixed facts.
            val pageScroll = rememberScrollState()
            Column(Modifier.weight(1f).then(if (compact) Modifier.verticalScroll(pageScroll) else Modifier)) {
                val logo = art?.logo?.takeIf { logoReadable(art.logoLightness, Lh.colors.background) }
                if (logo != null) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    coil3.compose.AsyncImage(
                        model = remember(logo) { coil3.request.ImageRequest.Builder(context).data(java.io.File(logo)).build() },
                        contentDescription = shownTitle(game, found),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        alignment = androidx.compose.ui.Alignment.CenterStart,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 280.dp).height(if (compact) 56.dp else 64.dp).semantics { heading() },
                    )
                } else Text(
                    shownTitle(game, found), color = Lh.colors.text,
                    fontSize = if (compact) 20.sp else 28.sp, fontWeight = FontWeight.Bold, lineHeight = if (compact) 24.sp else 32.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                )
                val line = listOfNotNull(platform?.tabLabel, found?.year?.toString() ?: game.year?.toString(), found?.genre).joinToString(" · ")
                if (line.isNotEmpty()) Text(line, color = Lh.colors.textMuted, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
                // Wraps: a Row squeezed the last button to nothing, its text then stood one letter per line and pushed
                // everything below it off a small screen.
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.onFocusChanged { atTop = it.hasFocus }
                        .downTo(descriptionFocus.takeIf { hasDescription && !describing && !renaming }).padding(top = if (compact) 10.dp else 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PillButton("Play", Modifier.focusRequester(play)) { openedBy = play; onPlay() }
                    PillButton(if (isFavourite) "★ Favourite" else "☆ Favourite", says = if (isFavourite) "Remove from favourites" else "Add to favourites", onClick = onToggleFavourite)
                    when (info) {
                        InfoState.NotDownloaded ->
                            PillButton(
                                if (needsDatabase) "Get game info (${vm.gameInfoSizeMb(game.platformId)} MB)" else "Get game info",
                                onClick = ::download,
                            )
                        InfoState.DownloadFailed -> PillButton("Try again", onClick = ::download)
                        InfoState.NotFound -> PillButton("Search by name") { describing = false; renaming = true }
                        is InfoState.Found -> {
                            if (own == null && canTopUp && !vm.gameInfoAutomatic) PillButton(if (found?.description == null) "Get description" else "Full description", onClick = ::download)
                            PillButton("Wrong game?") { describing = false; renaming = true }
                        }
                        else -> Unit
                    }
                    // Offered where there's nothing better: ROM hacks and homebrew are in no database.
                    val nothingFound = info == InfoState.NotFound || info == InfoState.DownloadFailed || (found != null && found.description == null && !canTopUp)
                    if (own != null || nothingFound) {
                        PillButton(if (own == null) "Add description" else "Edit description", Modifier.focusRequester(describe)) { renaming = false; describing = true }
                    }
                }
                if (describing) DescriptionEditor(
                    text = own,
                    onSave = { text -> vm.setOwnDescription(game, text).also { saved ->
                        // The page's scope: the editor's own ends when it closes.
                        if (saved) { load(); scope.launch { endDescribing() } }
                    } },
                    onCancel = { scope.launch { endDescribing() } },
                )
                if (renaming) {
                    var name by remember { mutableStateOf(typedName) }
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        io.cttech.lighthouse.ui.components.ControllerTextField(
                            value = name,
                            onValueChange = { name = it },
                            placeholder = "The game's full name",
                            modifier = Modifier.weight(1f),
                            editRequest = 1,
                            onSubmit = { if (name.isNotBlank()) lookUpAs(name) },
                        )
                        PillButton("Search") { if (name.isNotBlank()) lookUpAs(name) }
                        PillButton("Cancel") { renaming = false }
                    }
                }
                Facts(
                    columns = if (maxWidth < 720.dp) 1 else 2,
                    facts = buildList {
                        found?.developer?.let { add("Developer" to it) }
                        found?.publisher?.takeIf { it != found.developer }?.let { add("Publisher" to it) }
                        found?.let(::released)?.let { add("Released" to it) }
                        found?.playersText?.let { add("Players" to it) }
                        found?.franchise?.let { add("Series" to it) }
                        emulator?.let { add("Opens in" to it) }
                        // Played from Lighthouse but no time: Usage access is off (Settings → Library → Play time).
                        add("Play time" to (playedMs?.let(PlayTime::format) ?: if (lastPlayed != null) "Not measured" else "None yet"))
                        lastPlayed?.let { add("Last played" to date(it)) }
                    },
                )
                @Composable
                fun DescriptionAndCredit(text: String?, source: String) {
                    text?.let {
                        // ▼ at its end goes on to the screenshots.
                        val size = when {
                            compact -> Modifier
                            shotsBelow -> Modifier.heightIn(max = 126.dp + (topHeight - 375.dp).coerceAtLeast(0.dp))
                            else -> Modifier.weight(1f, fill = false)
                        }
                        if (compact) Description(it, size.focusRequester(descriptionFocus).focusProperties { up = play }, scroll = pageScroll, ownScroll = false, more = showShots)
                        else Description(it, size.focusRequester(descriptionFocus).focusProperties { up = play }, more = showShots)
                    }
                    Text(GameInfo.credit(source), color = Lh.colors.textMuted.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
                when (val s = info) {
                    InfoState.Loading -> Unit
                    InfoState.NotDownloaded -> Muted(
                        when {
                            needsDatabase -> "Genre, year, developer and a description come from the libretro database. " +
                                "It's downloaded once for all your ${platform?.tabLabel ?: ""} games, then works offline."
                            source == InfoSource.Steam -> "Genre, release date, developer and a description from the game's Steam store page " +
                                "(or Wikipedia), looked up by its name."
                            source == InfoSource.Libretro -> "The libretro database has nothing on this game, so it's looked up on Wikipedia by its name. Search by name to try its full title."
                            else -> "Genre, release date, developer and a description from Wikipedia, looked up by its name."
                        },
                    )
                    is InfoState.Downloading -> Muted(
                        if (s.progress < 0) "Getting game info…" else "Downloading game info… ${(s.progress * 100).toInt()}%",
                    )
                    InfoState.DownloadFailed -> Muted("Couldn't get the game info. Check that Lighthouse is online.")
                    InfoState.NotFound -> if (own == null) Muted(
                        when (source) {
                            InfoSource.Libretro -> "Not in the libretro database or on Wikipedia under this name. A No-Intro or Redump file name, or the game's full title, helps. Search by name to try it, or add a description of your own."
                            InfoSource.Steam -> "Couldn't find this game on Steam or Wikipedia by its name. Search by name to try its full title, or add a description of your own."
                            InfoSource.Wikipedia -> "Couldn't find this game on Wikipedia by its name. Search by name to try its full title, or add a description of your own."
                        },
                    )
                    is InfoState.Found -> DescriptionAndCredit(s.info.description, s.info.source)
                }
                if (info !is InfoState.Found) own?.let { DescriptionAndCredit(it, GameInfo.SOURCE_OWN) }
                if (compact && showShots) screenshots()
            }
        }
        if (shotsBelow && showShots) screenshots()
        }
        if (active) ScreenshotViewer(shots, gallery, onClose = ::closeScreenshot)
    }
    FocusOnAppear(play, game.key)
}

@Composable
internal fun Facts(facts: List<Pair<String, String>>, columns: Int = 2) {
    if (facts.isEmpty()) return
    // One or two columns of label / value pairs.
    val half = if (columns == 1) facts.size else (facts.size + 1) / 2
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        listOf(facts.take(half), facts.drop(half)).filter { it.isNotEmpty() }.forEach { column ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                column.forEach { (label, value) ->
                    Row {
                        Text(label, color = Lh.colors.textMuted, fontSize = 14.sp, modifier = Modifier.width(96.dp * io.cttech.lighthouse.ui.components.textScale().coerceAtLeast(1f)))
                        Text(value, color = Lh.colors.text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Writing or pasting a description. [onSave] is false when it couldn't be saved; the text then stays. */
@Composable
private fun DescriptionEditor(text: String?, onSave: suspend (String) -> Boolean, onCancel: () -> Unit) {
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(text.orEmpty()) }
    var failed by remember { mutableStateOf(false) }
    val save = remember { FocusRequester() }
    fun save(new: String) { scope.launch { failed = !onSave(new) } }
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        io.cttech.lighthouse.ui.components.ControllerTextField(
            value = draft,
            onValueChange = { draft = it.take(io.cttech.lighthouse.metadata.GameInfoStore.MAX_OWN_DESCRIPTION) },
            placeholder = "Type or paste a description",
            editRequest = 1,
            multiLine = true,
            // Straight down, the nearest is Cancel, which would throw the text away.
            modifier = Modifier.focusProperties { down = save },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Save", Modifier.focusRequester(save)) { save(draft) }
            PillButton("Cancel", onClick = onCancel)
            if (text != null) PillButton("Remove") { save("") }
        }
        if (failed) Text("Couldn't save it. The storage may be full.", color = Lh.colors.textMuted, fontSize = 14.sp)
    }
}

@Composable
private fun Muted(text: String) =
    Text(text, color = Lh.colors.textMuted, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 18.dp))

/** The description: focusable so the D-pad can reach it, then ▲ ▼ scroll it (▲ at the top goes back to the buttons). */
@Composable
internal fun Description(
    text: String,
    modifier: Modifier,
    scroll: androidx.compose.foundation.ScrollState = rememberScrollState(),
    /** False when [scroll] belongs to the page around it (small screens), which then does the scrolling. */
    ownScroll: Boolean = true,
    /** Something comes after it, which ▼ at the end goes to. */
    more: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
    Box(
        modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .border(2.dp, if (focused) Lh.colors.focus.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(10.dp))
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionDown -> if (scroll.value < scroll.maxValue) { scope.launch { scroll.animateScrollBy(step) }; true } else !more
                    Key.DirectionUp -> if (scroll.value > 0) { scope.launch { scroll.animateScrollBy(-step) }; true } else false
                    else -> false
                }
            }
            .focusable()
            .then(if (ownScroll) Modifier.verticalScroll(scroll) else Modifier)
            .padding(10.dp),
    ) {
        Text(text, color = Lh.colors.text.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 22.sp)
    }
}

internal fun released(info: GameInfo): String? {
    val year = info.year ?: return null
    val month = info.month ?: return year.toString()
    return "${java.time.Month.of(month).getDisplayName(TextStyle.FULL, Locale.getDefault())} $year"
}

internal fun date(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/** The heading for a game: the name the user gave it, else its proper name from [info], else the one from its file. */
internal fun shownTitle(game: Game, info: GameInfo?): String = if (game.originalTitle != null) game.title else info?.let(::displayTitle) ?: game.title

/** The game's proper name from wherever its info came from: "The Legend of Zelda: Breath of the Wild", not the file's. */
internal fun displayTitle(info: GameInfo): String = when (info.source.substringBefore(',')) {
    GameInfo.SOURCE_STEAM, GameInfo.SOURCE_OWN -> info.name
    GameInfo.SOURCE_WIKIPEDIA -> info.name.replace(Regex("""\s*\([^)]*\)\s*$"""), "")
    else -> io.cttech.lighthouse.library.TitleCleaner.clean("${info.name}.x")
}
