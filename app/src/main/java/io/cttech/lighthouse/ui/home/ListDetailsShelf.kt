package io.cttech.lighthouse.ui.home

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
import io.cttech.lighthouse.ui.components.rememberNavTick
import kotlinx.coroutines.delay
import java.io.File

/**
 * List + Details: game names down the left (▲ ▼), and the focused game's cover, facts and description on the
 * right. The buttons are the cards' (A plays, X favourites, Select opens the game menu, where Details opens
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

    Row(Modifier.fillMaxSize().padding(top = 4.dp)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxHeight().fillMaxWidth(0.4f).fadingEdges(listState, 32.dp, vertical = true),
            contentPadding = PaddingValues(start = 24.dp, end = 8.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(games, key = { _, g -> g.key }) { i, game ->
                ListRow(
                    game = game,
                    isFavourite = game.key in actions.favourites,
                    accent = actions.accent,
                    modifier = if (i == initialFocus) Modifier.focusRequester(requester) else Modifier,
                    onFocused = { focused = i; actions.onFocused(i) },
                    onLaunch = { actions.onLaunch(game) },
                    onToggleFavourite = { actions.onToggleFavourite(game) },
                    onOptions = { actions.onOptions(game) },
                )
            }
        }
        DetailsPane(current, actions, vm, playTime[current.key], Modifier.weight(1f).fillMaxHeight())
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
    val tick = rememberNavTick()
    val context = LocalContext.current
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Lh.colors.focus.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent)
            .onFocusChanged {
                if (it.isFocused && !focused) { tick(); onFocused() }
                focused = it.isFocused
            }
            .semantics {
                contentDescription = game.title
                if (isFavourite) stateDescription = "Favourite"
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
                    Key.ButtonSelect -> { onOptions(); true }
                    else -> false
                }
            }
            .combinedClickable(onClick = onLaunch, onLongClick = onOptions)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 28.dp, height = 40.dp).clip(RoundedCornerShape(4.dp)).background(accent.copy(alpha = 0.35f))) {
            game.coverPath?.let { path ->
                val request = remember(path) { ImageRequest.Builder(context).data(File(path)).size(84, 120).build() }
                AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            game.title,
            color = if (focused) Lh.colors.text else Lh.colors.text.copy(alpha = 0.82f),
            fontSize = 16.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isFavourite) Text("★", color = Lh.colors.textMuted, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

/** The focused game: cover, proper title, platform · year · genre, a few facts and the start of the description. */
@Composable
private fun DetailsPane(game: Game, actions: CardActions, vm: HomeViewModel, playedMs: Long?, modifier: Modifier) {
    var info by remember { mutableStateOf<GameInfo?>(null) }
    var infoFor by remember { mutableStateOf<String?>(null) }
    var lastPlayed by remember { mutableStateOf<Long?>(null) }
    // Holding ▼ through a long list: only look up the game the list stops on.
    LaunchedEffect(game.key) {
        delay(120)
        info = vm.findGameInfo(game)
        lastPlayed = vm.lastPlayed(game.key)
        infoFor = game.key
    }
    val shown = info.takeIf { infoFor == game.key }
    val platform = PlatformCatalog.byId(game.platformId)
    BoxWithConstraints(modifier.padding(start = 16.dp, end = 32.dp, top = 8.dp, bottom = 16.dp)) {
        // At most half the pane's height tall, so the description has room below.
        val coverWidth = min(min(200.dp, maxHeight * 0.5f * (2f / 3f)), maxWidth * 0.4f)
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
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        shown?.let(::displayTitle) ?: game.title,
                        color = Lh.colors.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                    val line = listOfNotNull(platform?.tabLabel, shown?.year?.toString() ?: game.year?.toString(), shown?.genre).joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, color = Lh.colors.textMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 2)
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        buildList {
                            shown?.developer?.let { add("Developer" to it) }
                            shown?.playersText?.let { add("Players" to it) }
                            add("Play time" to (playedMs?.let(PlayTime::format) ?: if (lastPlayed != null && infoFor == game.key) "Not measured" else "None yet"))
                            lastPlayed?.takeIf { infoFor == game.key }?.let { add("Last played" to date(it)) }
                        }.forEach { (label, value) ->
                            Row {
                                Text(label, color = Lh.colors.textMuted, fontSize = 13.sp, modifier = Modifier.width(88.dp))
                                Text(value, color = Lh.colors.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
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
            } else if (infoFor == game.key) {
                Text(
                    "Select → Details for more about this game.",
                    color = Lh.colors.textMuted.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp),
                )
            }
        }
    }
}
