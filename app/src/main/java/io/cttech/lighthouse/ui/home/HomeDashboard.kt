package io.cttech.lighthouse.ui.home

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import io.cttech.lighthouse.ui.components.keepSideways
import io.cttech.lighthouse.ui.components.rememberTicks
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.system.ButtonGlyphs
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.cttech.lighthouse.library.PlatformCatalog
import io.cttech.lighthouse.model.HomeItem
import io.cttech.lighthouse.model.HomeRow
import io.cttech.lighthouse.system.LocalAppSettings
import io.cttech.lighthouse.ui.components.CoverCard
import io.cttech.lighthouse.ui.components.ProvideHints


/**
 * Console-style dashboard: stacked rows, D-pad up/down between rows, left/right within a row.
 * Focus returns to the last focused item (by key) when you come back to Home.
 */
@Composable
internal fun HomeDashboard(
    rows: List<HomeRow>,
    statusLine: String,
    rememberedKey: String?,
    actions: CardActions,
    onFocusedKey: (String) -> Unit,
    onOpenPlatform: (Int) -> Unit,
    refocus: Boolean,
    /** Key of the favourite lifted to be moved along the Favourites row, if any. */
    movingFavourite: String? = null,
    onMoveFavourite: (delta: Int) -> Unit = {},
    onDoneMoving: () -> Unit = {},
    /** Showcase: drawn above the rows, which then go by one at a time with this size of card. Null: all rows, as many as fit. */
    showcase: (@Composable () -> Unit)? = null,
    /** Game art as wide cards: a game's art, for the focused card to open into. Not in Showcase. */
    wideArt: ((io.cttech.lighthouse.model.Game) -> io.cttech.lighthouse.art.GameArt?)? = null,
    onFocusedItem: (HomeItem) -> Unit = {},
) {
    val requester = remember { FocusRequester() }
    val ticks = rememberTicks()
    if (movingFavourite != null) {
        ProvideHints(listOf(ButtonGlyphs.LEFT_RIGHT to "Move", "A" to "Done")) { if (it == "A") onDoneMoving() }
        // Unfavourited or hidden meanwhile (from another device, a rescan): nothing left to move.
        val stillThere = rows.any { r -> r.id == FAVOURITES_ROW && r.items.any { it.key == movingFavourite } }
        LaunchedEffect(stillThere) { if (!stillThere) onDoneMoving() }
    }
    // The same game can sit in several rows (e.g. Favourites and Recently added), so Home positions are
    // "row|item". No memory (fresh start or Home button) = top-left: first item of the top row.
    val positions = rows.flatMap { row -> row.items.map { homePosition(row, it) } }
    val target = positions.firstOrNull { it == rememberedKey } ?: positions.firstOrNull()
    val listState = rememberLazyListState()
    val token = LocalRefocusToken.current
    val showStats = io.cttech.lighthouse.system.LocalAppSettings.current.showHomeStats
    // Lazy rows only exist on screen, so the remembered item's row is scrolled into view before focus is
    // restored (RestoreFocus retries for a few frames); otherwise coming back to Home left nothing focused.
    val targetRow = rows.indexOfFirst { row -> row.items.any { homePosition(row, it) == target } }
    LaunchedEffect(token, target) {
        if (rememberedKey == null) { listState.scrollToItem(0); return@LaunchedEffect }
        if (targetRow >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == targetRow }) listState.scrollToItem(targetRow)
    }

    val cardSize = io.cttech.lighthouse.system.LocalAppSettings.current.cardSize
    val textScale = io.cttech.lighthouse.ui.components.textScale()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val sizes = remember(cardSize, maxWidth, maxHeight, textScale) { ShowcaseSizes.of(cardSize, maxWidth, maxHeight, textScale, rows = true) }
    val rowsHeight = maxHeight - sizes.hero
    Column(Modifier.fillMaxSize()) {
    // Fixed above the rows rather than the first item of the list, so scrolling never leaves it cut in half.
    if (showcase != null) Box(Modifier.fillMaxWidth().height(sizes.hero)) { showcase() }
    else if (showStats) Text(
        statusLine,
        color = Lh.colors.textMuted.copy(alpha = 0.85f),
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 2.dp),
    )
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        state = listState,
        // Showcase: room for the last row to come to the top too.
        contentPadding = PaddingValues(bottom = if (showcase != null) rowsHeight else 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(rows, key = { _, r -> r.id }) { rowIndex, row ->
            // Focus only scrolls the card's own (unscaled) bounds into view, so a focused card at the edge drew its
            // enlarged ring past the list and lost it. Show the whole row instead: title, cards and the padding
            // that leaves room for the scale and ring.
            val rowInView = remember { BringIntoViewRequester() }
            val scope = rememberCoroutineScope()
            Column(
                Modifier
                    .bringIntoViewRequester(rowInView)
                    .onFocusChanged { 
                        if (it.hasFocus) scope.launch {
                            withFrameNanos { }
                            if (showcase != null) listState.animateScrollToItem(rowIndex) else rowInView.bringIntoView()
                        }
                    },
            ) {
                Text(
                    row.title,
                    color = Lh.colors.textMuted,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 32.dp, top = 8.dp).semantics { heading() },
                )
                val rowState = rememberLazyListState()
                val targetItem = row.items.indexOfFirst { homePosition(row, it) == target }
                LaunchedEffect(token, target) {
                    if (targetItem >= 0 && rowState.layoutInfo.visibleItemsInfo.none { it.index == targetItem }) rowState.scrollToItem(targetItem)
                }
                LazyRow(
                    state = rowState,
                    modifier = Modifier.keepSideways(),
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(row.items, key = { it.key }) { item ->
                        val position = homePosition(row, item)
                        val focusMod = if (position == target) Modifier.focusRequester(requester) else Modifier
                        val lifted = row.id == FAVOURITES_ROW && item.key == movingFavourite
                        when (item) {
                            is HomeItem.GameItem -> CoverCard(
                                game = item.game,
                                accent = PlatformCatalog.byId(item.game.platformId)?.accent ?: actions.accent,
                                isFavourite = item.game.key in actions.favourites,
                                modifier = focusMod
                                    .then(
                                        if (lifted) Modifier.liftedForMoving(
                                            onMove = { d ->
                                                if (row.items.indexOfFirst { it.key == item.key } + d in row.items.indices) ticks.move()
                                                onMoveFavourite(d)
                                            },
                                            onDone = onDoneMoving,
                                        ) else Modifier,
                                    )
                                    // The others slide aside as a moved favourite passes them.
                                    .then(if (row.id == FAVOURITES_ROW) Modifier.animateItem() else Modifier),
                                width = if (showcase != null) sizes.card else if (row.hero) LocalCardMetrics.current.heroWidth else LocalCardMetrics.current.rowWidth,
                                // Not while a favourite is being moved: the row would jump about under it.
                                wide = if (showcase == null && movingFavourite == null) wideArt?.invoke(item.game) else null,
                                focusedScale = if (lifted) 1.14f else 1.07f,
                                onFocused = { onFocusedKey(position); onFocusedItem(item) },
                                onLaunch = { actions.onLaunch(item.game) },
                                onToggleFavourite = { actions.onToggleFavourite(item.game) },
                                onOptions = { actions.onOptions(item.game) },
                            )
                            is HomeItem.PlatformItem -> PlatformTile(item, focusMod, { onFocusedKey(position); onFocusedItem(item) }) { onOpenPlatform(item.tabIndex) }
                        }
                    }
                }
            }
        }
    }
    }
    }
    RestoreFocus(requester, refocus)
}

/** A shortcut to a platform tab: name, game count, platform colour. A jumps to the tab. */
@Composable
private fun PlatformTile(item: HomeItem.PlatformItem, modifier: Modifier, onFocused: () -> Unit, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ticks = rememberTicks()
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "platformScale")
    val accent = item.platform.accent
    Box(
        modifier
            .widthIn(min = 168.dp)
            .heightIn(min = 96.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(lerp(accent, Color.Black, 0.35f), lerp(accent, Color.Black, 0.75f))))
            .border(3.dp, if (focused) Lh.colors.focus else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged {
                if (it.isFocused && !focused) {
                    ticks.focus()
                    onFocused()
                }
                focused = it.isFocused
            }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { onOpen(); true } else false }
            .clickable(onClick = onOpen)
            .padding(14.dp),
    ) {
        Column {
            Text(item.platform.tabLabel, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (item.platform.id == PlatformCatalog.ANDROID) (if (item.count == 1) "1 app" else "${item.count} apps") else "${item.count} ${if (item.count == 1) "game" else "games"}",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp,
                maxLines = 1,
            )
        }
    }
}

private const val FAVOURITES_ROW = "favourites"

/**
 * A favourite picked up to move: drawn raised, and it takes every button so nothing else happens meanwhile (A would
 * launch it, X unfavourite it, L1/R1 change tab). ◀ ▶ move it; A, B, Start or Select put it down.
 */
private fun Modifier.liftedForMoving(onMove: (Int) -> Unit, onDone: () -> Unit): Modifier = this
    .graphicsLayer { translationY = -12.dp.toPx() }
    .onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown) when (e.key) {
            Key.DirectionLeft -> onMove(-1)
            Key.DirectionRight -> onMove(+1)
            Key.ButtonA, Key.ButtonB, Key.ButtonStart, Key.ButtonSelect, Key.Enter, Key.Escape, Key.Back -> onDone()
            else -> Unit
        }
        true
    }

/** Unique position of an item on Home: its row plus its key (a game may appear in more than one row). */
private fun homePosition(row: HomeRow, item: HomeItem) = "${row.id}|${item.key}"
