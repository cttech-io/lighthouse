package io.cttech.lighthouse.ui.home

import androidx.compose.foundation.layout.heightIn
import io.cttech.lighthouse.ui.components.keepSideways
import io.cttech.lighthouse.ui.components.textScale
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.cttech.lighthouse.library.PlatformCatalog
import io.cttech.lighthouse.metadata.GameInfo
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.system.PlayTime
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.ui.components.CoverCard
import io.cttech.lighthouse.ui.components.fadingEdges
import io.cttech.lighthouse.ui.components.rememberTicks
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

/**
 * List + Details: game names down the left (▲ ▼), and the focused game's cover, facts and description on the
 * right. The buttons are the cards' (A plays, X favourites, Start opens the game menu, where Details opens
 * the full page). Game info is shown when it's already on the device; this layout never goes online by itself
 * (automatic game info fetches it for the whole library).
 */
@Composable
internal fun ListDetailsShelf(
    games: List<Game>,
    initialFocus: Int,
    actions: CardActions,
    refocus: Boolean,
    vm: HomeViewModel,
    playTime: Map<String, Long>,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initialFocus - 3).coerceAtLeast(0))
    val requester = remember { FocusRequester() }
    var focused by remember { mutableIntStateOf(initialFocus) }
    val current = games.getOrNull(focused) ?: games.first()
    FollowMovedGame(games, initialFocus, { focused }) { focused = it; listState.scrollToItem((it - 3).coerceAtLeast(0)) }
    val lastPlayed by vm.lastPlayedAt.collectAsStateWithLifecycle()
    // Game info from the session's shared memory (HomeViewModel.gameInfos): usually already read when Lighthouse
    // started, so the pane fills at once. Anything missing is read in the background, the focused game first.
    // Keyed on the games' keys: the list is rebuilt on every library update (a favourite, a new cover).
    val keys = remember(games) { games.map { it.key } }
    val infos by vm.gameInfos.collectAsStateWithLifecycle()
    LaunchedEffect(keys) { vm.loadGameInfo(games, current) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Small handhelds (4:3 at ~430dp wide, square ones): half the width for names, so they aren't cut to a word.
    val compact = maxWidth < 600.dp
    Row(Modifier.fillMaxSize().padding(top = 4.dp)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.keepSideways().fillMaxHeight().fillMaxWidth(if (compact) 0.5f else 0.4f).fadingEdges(listState, 32.dp, vertical = true),
            contentPadding = PaddingValues(start = if (compact) 12.dp else 24.dp, end = 8.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(games, key = { _, g -> g.key }) { i, game ->
                ListRow(
                    game = game,
                    isFavourite = game.key in actions.favourites,
                    accent = actions.accent,
                    modifier = if (i == initialFocus) Modifier.focusRequester(requester) else Modifier,
                    onFocused = { focused = i; actions.onFocused(i, game) },
                    onLaunch = { actions.onLaunch(game) },
                    onToggleFavourite = { actions.onToggleFavourite(game) },
                    onOptions = { actions.onOptions(game) },
                )
            }
        }
        DetailsPane(
            current, actions, playTime[current.key], lastPlayed[current.key],
            info = infos[current.key], infoKnown = infos.containsKey(current.key),
            compact = compact,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
    }
    RestoreFocus(requester, refocus)
}

/** One game in the list: a small cover, the title, ★ for a favourite. Same buttons as a cover card. */
@Composable
private fun ListRow(
    game: Game,
    isFavourite: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    onFocused: () -> Unit,
    onLaunch: () -> Unit,
    onToggleFavourite: () -> Unit,
    onOptions: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val ticks = rememberTicks()
    val context = LocalContext.current
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Lh.colors.focus.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent)
            .border(2.dp, if (focused) Lh.colors.focus else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(10.dp))
            .onFocusChanged {
                if (it.isFocused && !focused) { ticks.focus(); onFocused() }
                focused = it.isFocused
            }
            .semantics {
                contentDescription = game.title
                io.cttech.lighthouse.ui.components.spokenState(isFavourite, game.offline)?.let { stateDescription = it }
                customActions = listOf(
                    CustomAccessibilityAction(if (isFavourite) "Remove from favourites" else "Add to favourites") { onToggleFavourite(); true },
                    CustomAccessibilityAction("Options") { onOptions(); true },
                )
            }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.ButtonA -> { onLaunch(); true }
                    Key.ButtonX -> { onToggleFavourite(); true }
                    Key.ButtonStart -> { onOptions(); true }
                    else -> false
                }
            }
            .combinedClickable(onClick = onLaunch, onLongClick = onOptions)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 28.dp, height = 40.dp).alpha(if (game.offline) 0.5f else 1f).clip(RoundedCornerShape(4.dp)).background(accent.copy(alpha = 0.35f))) {
            val path = game.coverPath
            if (path != null) {
                val request = remember(path) { ImageRequest.Builder(context).data(File(path)).size(84, 120).build() }
                AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                    colorFilter = if (game.offline) io.cttech.lighthouse.ui.components.Greyscale else null)
            } else if (game.packageName != null) {
                // Apps without a cover: their icon, as on the cards.
                io.cttech.lighthouse.ui.components.rememberAppIcon(game.packageName)?.let {
                    androidx.compose.foundation.Image(it, contentDescription = null, modifier = Modifier.align(Alignment.Center).size(24.dp))
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            game.title,
            color = if (game.offline) Lh.colors.textMuted.copy(alpha = if (focused) 1f else 0.85f) else if (focused) Lh.colors.text else Lh.colors.text.copy(alpha = 0.82f),
            fontSize = 16.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (game.offline) Text("SD card out", color = Lh.colors.textMuted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        if (isFavourite) Text("★", color = Lh.colors.textMuted, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

/** The focused game: cover, proper title, platform · year · genre, a few facts and the start of the description. */
@Composable
private fun DetailsPane(
    game: Game,
    actions: CardActions,
    playedMs: Long?,
    lastPlayed: Long?,
    /** The game's info; [infoKnown] false while the tab's info is still being read. */
    info: GameInfo?,
    infoKnown: Boolean,
    compact: Boolean,
    modifier: Modifier,
) {
    val shown = info
    val platform = PlatformCatalog.byId(game.platformId)
    BoxWithConstraints(modifier.padding(start = if (compact) 8.dp else 16.dp, end = if (compact) 12.dp else 32.dp, top = 8.dp, bottom = 16.dp)) {
        val paneWidth = maxWidth
        // At most half the pane's height tall, so the description has room below.
        val coverWidth = min(min(200.dp, maxHeight * 0.5f * (2f / 3f)), maxWidth * if (compact) 0.34f else 0.4f)
        Column {
            Row {
                CoverCard(
                    game = game,
                    accent = platform?.accent ?: actions.accent,
                    isFavourite = game.key in actions.favourites,
                    modifier = Modifier.width(coverWidth).focusProperties { canFocus = false },
                    onFocused = {},
                    onLaunch = { actions.onLaunch(game) },
                    onToggleFavourite = { actions.onToggleFavourite(game) },
                )
                Spacer(Modifier.width(if (compact) 10.dp else 20.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        shownTitle(game, shown),
                        color = Lh.colors.text, fontSize = if (compact) 16.sp else 24.sp, fontWeight = FontWeight.Bold,
                        lineHeight = if (compact) 20.sp else 28.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                    val line = listOfNotNull(platform?.tabLabel, shown?.year?.toString() ?: game.year?.toString(), shown?.genre).joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, color = Lh.colors.textMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 2)
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        buildList {
                            shown?.developer?.let { add("Developer" to it) }
                            shown?.playersText?.let { add("Players" to it) }
                            add("Play time" to (playedMs?.let(PlayTime::format) ?: if (lastPlayed != null) "Not measured" else "None yet"))
                            lastPlayed?.let { add("Last played" to date(it)) }
                        }.forEach { (label, value) ->
                            val name = @Composable { m: Modifier -> Text(label, color = Lh.colors.textMuted, fontSize = 13.sp, modifier = m) }
                            val fact = @Composable { Text(value, color = Lh.colors.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            // Small screen and large text: no room side by side.
                            if (textScale() >= 1.3f && paneWidth < 260.dp * textScale()) Column { name(Modifier); fact() }
                            else Row { name(Modifier.width((if (compact) 64.dp else 88.dp) * textScale().coerceAtLeast(1f))); fact() }
                        }
                    }
                }
            }
            val description = shown?.description
            if (description != null) {
                Text(
                    description,
                    color = Lh.colors.text.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 20.sp,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 14.dp).weight(1f, fill = false),
                )
            } else if (infoKnown) {
                Text(
                    "Start → Details for more about this game.",
                    color = Lh.colors.textMuted.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp),
                )
            }
        }
    }
}
