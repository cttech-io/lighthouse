package io.cttech.lighthouse.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.cttech.lighthouse.art.GameArt
import io.cttech.lighthouse.library.PlatformCatalog
import io.cttech.lighthouse.metadata.GameInfo
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.model.HomeItem
import io.cttech.lighthouse.system.CardSize
import io.cttech.lighthouse.system.PlayTime
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.ui.components.CoverCard
import io.cttech.lighthouse.ui.components.FocusOnAppear
import io.cttech.lighthouse.ui.components.PillButton
import io.cttech.lighthouse.ui.components.popupHints
import io.cttech.lighthouse.ui.components.popupWidth
import io.cttech.lighthouse.ui.components.ProvideHints
import io.cttech.lighthouse.ui.components.keepSideways
import io.cttech.lighthouse.ui.components.trapFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/** What Showcase shows large: [focused] follows the controller; [shown] once it has rested there for a moment. */
internal class ShowcaseState {
    data class Showing(val tabKey: String, val item: HomeItem)

    var focused by mutableStateOf<Showing?>(null)
    var shown by mutableStateOf<Showing?>(null)
        private set

    /** Going quickly along a row doesn't load and fade every game on the way; the first game of a tab shows at once. */
    @Composable
    fun Settle() {
        LaunchedEffect(focused) {
            val f = focused
            if (shown != null && shown?.tabKey == f?.tabKey) delay(SETTLE_MS)
            shown = f
        }
    }

    /** The game shown on tab [tabKey], as the library has it now; null on another tab, or on a platform tile. */
    fun gameOn(tabKey: String, library: List<Game>): Game? {
        val g = (shown?.takeIf { it.tabKey == tabKey }?.item as? HomeItem.GameItem)?.game ?: return null
        return library.firstOrNull { it.key == g.key } ?: g
    }

    private companion object { const val SETTLE_MS = 240L }
}

/** How a Showcase page is divided: the game's part on top, then a row of cards. */
internal data class ShowcaseSizes(val hero: Dp, val card: Dp) {
    companion object {
        /** [rows]: several rows with titles (HOME), so the next title peeks in below; else one row of games. */
        fun of(size: CardSize, width: Dp, height: Dp, textScale: Float, rows: Boolean): ShowcaseSizes {
            val share = when (size) { CardSize.Small -> 0.46f; CardSize.Medium -> 0.53f; CardSize.Large -> 0.6f }
            val title = 30f * textScale.coerceAtLeast(1f)
            val peek = ROW_PADDING * 2 + if (rows) title * 2 else 0f
            // A very small screen with large text: no room for the next title.
            val around = if (rows && height.value * share - peek < MIN_CARD * 1.5f) peek - title else peek
            val card = minOf((height.value * share - around) / 1.5f, width.value / 3.4f).coerceAtLeast(MIN_CARD)
            return ShowcaseSizes(hero = (height.value - card * 1.5f - around).coerceAtLeast(0f).dp, card = card.dp)
        }

        const val ROW_PADDING = 12f
        private const val MIN_CARD = 56f
    }
}

/** A logo is only used where it can be seen: not a white one on a light theme, nor a black one on a dark one. */
internal fun logoReadable(lightness: Float, background: Color): Boolean {
    // Perceived lightness, like the logo's own (it's averaged over the picture's sRGB values).
    val behind = 0.2126f * background.red + 0.7152f * background.green + 0.0722f * background.blue
    return abs(lightness - behind) >= 0.18f
}

/** The focused game's logo (or title), platform · year · genre, and the start of its description. */
@Composable
internal fun ShowcaseInfo(
    state: ShowcaseState, tabKey: String, library: List<Game>, art: Map<String, GameArt>, infos: Map<String, GameInfo?>, playTime: Map<String, Long>,
) {
    val showing = state.shown?.takeIf { it.tabKey == tabKey }
    AnimatedContent(
        targetState = showing,
        transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(120))) },
        contentKey = { it?.item?.key },
        modifier = Modifier.fillMaxSize(),
        label = "showcaseInfo",
    ) { s ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 600.dp
            val roomy = maxHeight >= 170.dp
            Column(
                Modifier.fillMaxHeight().fillMaxWidth(if (compact) 0.7f else 0.48f)
                    .padding(start = if (compact) 16.dp else 32.dp, top = if (roomy) 14.dp else 4.dp, bottom = 6.dp),
            ) {
                when (val item = s?.item) {
                    null -> Unit
                    is HomeItem.PlatformItem -> {
                        ShowcaseTitle(item.platform.tabLabel, compact)
                        MetaLine(
                            if (item.platform.id == PlatformCatalog.ANDROID) (if (item.count == 1) "1 app" else "${item.count} apps")
                            else "${item.count} ${if (item.count == 1) "game" else "games"}",
                        )
                    }
                    is HomeItem.GameItem -> {
                        val game = library.firstOrNull { it.key == item.game.key } ?: item.game
                        val info = infos[game.key]
                        val a = art[game.key]
                        val logo = a?.logo?.takeIf { logoReadable(a.logoLightness, Lh.colors.background) }
                        if (logo != null) {
                            val context = LocalContext.current
                            AsyncImage(
                                model = remember(logo) { ImageRequest.Builder(context).data(File(logo)).build() },
                                contentDescription = shownTitle(game, info),
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart,
                                modifier = Modifier.height(this@BoxWithConstraints.maxHeight * 0.44f).fillMaxWidth(0.72f),
                            )
                        } else ShowcaseTitle(shownTitle(game, info), compact)
                        MetaLine(
                            listOfNotNull(
                                PlatformCatalog.byId(game.platformId)?.tabLabel, (info?.year ?: game.year)?.toString(), info?.genre,
                                playTime[game.key]?.let { "${PlayTime.format(it)} played" }, "SD card out".takeIf { game.offline },
                            ).joinToString(" · "),
                        )
                        info?.description?.let {
                            Text(
                                it, color = Lh.colors.text.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 20.sp,
                                maxLines = if (compact) 3 else 5, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 8.dp).weight(1f, fill = false),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowcaseTitle(title: String, compact: Boolean) = Text(
    title, color = Lh.colors.text, fontSize = if (compact) 22.sp else 34.sp, lineHeight = if (compact) 26.sp else 39.sp,
    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
)

@Composable
private fun MetaLine(text: String) {
    if (text.isNotEmpty()) Text(
        text, color = Lh.colors.textMuted, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** [soft]: not wide art but the cover, blurred. */
internal data class ShowcasePicture(val path: String, val soft: Boolean)

internal fun showcasePicture(game: Game?, art: GameArt?): ShowcasePicture? =
    art?.wide?.let { ShowcasePicture(it, soft = false) } ?: game?.coverPath?.let { ShowcasePicture(it, soft = true) }

/**
 * The focused game's art, behind everything in the top right, fading out into the theme's background. [picture] is read
 * here, so going to another game redraws this and not the whole screen.
 */
@Composable
internal fun ShowcaseArt(picture: () -> ShowcasePicture?) {
    val context = LocalContext.current
    val background = Lh.colors.background
    val current = picture()
    Box(Modifier.fillMaxSize()) {
        // One mask over both pictures of a cross-fade, rather than one each.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(0.74f)
                .fillMaxHeight(0.64f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val across = Brush.horizontalGradient(0.1f to Color.Transparent, 0.62f to Color.Black)
                    val down = Brush.verticalGradient(0.5f to Color.Black, 1f to Color.Transparent)
                    onDrawWithContent {
                        drawContent()
                        drawRect(across, blendMode = BlendMode.DstIn)
                        drawRect(down, blendMode = BlendMode.DstIn)
                    }
                },
        ) {
            Crossfade(current, animationSpec = tween(260), label = "showcaseArt") { p ->
                if (p != null) AsyncImage(
                    // The cheapest blur there is, and one Android 11 can do too: a few pixels, stretched.
                    model = remember(p) { ImageRequest.Builder(context).data(File(p.path)).apply { if (p.soft) tiny(20, 30) }.build() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = if (p.soft) FilterQuality.High else FilterQuality.Low,
                    alpha = if (p.soft) 0.55f else 1f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        // The tabs and status icons stay readable on bright art.
        val shade = animateFloatAsState(if (current != null) 0.82f else 0f, tween(320), label = "showcaseShade")
        Box(Modifier.fillMaxWidth().height(104.dp).drawBehind {
            drawRect(Brush.verticalGradient(listOf(background.copy(alpha = shade.value), background.copy(alpha = 0f))))
        })
    }
}

/** The other layouts with Game art on: the focused game's art behind all of it. [picture] is read here, as in [ShowcaseArt]. */
@Composable
internal fun Backdrop(wordy: Boolean, picture: () -> ShowcasePicture?) {
    // Lighter in the middle, over the covers; not behind List + Details, which has text all the way down.
    val shade = if (wordy) floatArrayOf(0.78f, 0.8f, 0.88f) else floatArrayOf(0.74f, 0.6f, 0.86f)
    ShadedArt(picture(), 0f to shade[0], 0.45f to shade[1], 1f to shade[2])
}

/** Showcase on a platform tab: the focused game on top, all of the platform's games in one row below. */
@Composable
internal fun ShowcaseShelf(
    games: List<Game>, initialFocus: Int, actions: CardActions, refocus: Boolean, cardSize: CardSize,
    info: @Composable () -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialFocus)
    val scope = rememberCoroutineScope()
    val requester = remember { FocusRequester() }
    var focused by remember { mutableIntStateOf(initialFocus) }
    FollowMovedGame(games, initialFocus, { focused }) { focused = it; listState.scrollToItem(it) }
    val textScale = io.cttech.lighthouse.ui.components.textScale()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sizes = remember(cardSize, maxWidth, maxHeight, textScale) { ShowcaseSizes.of(cardSize, maxWidth, maxHeight, textScale, rows = false) }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(sizes.hero)) { info() }
            LazyRow(
                state = listState,
                modifier = Modifier.keepSideways().fillMaxWidth(),
                contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = ShowcaseSizes.ROW_PADDING.dp, bottom = ShowcaseSizes.ROW_PADDING.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(games, key = { _, g -> g.key }) { i, game ->
                    CoverCard(
                        game = game,
                        accent = actions.accent,
                        isFavourite = game.key in actions.favourites,
                        focusedScale = 1.07f,
                        modifier = Modifier.width(sizes.card).then(if (i == initialFocus) Modifier.focusRequester(requester) else Modifier),
                        onFocused = {
                            focused = i
                            actions.onFocused(i, game)
                            // One game before it stays in view.
                            scope.launch { listState.animateScrollToItem((i - 1).coerceAtLeast(0)) }
                        },
                        onLaunch = { actions.onLaunch(game) },
                        onToggleFavourite = { actions.onToggleFavourite(game) },
                        onOptions = { actions.onOptions(game) },
                    )
                }
            }
        }
    }
    RestoreFocus(requester, refocus)
}

/** Asked once, the first time Showcase is shown: nothing is downloaded without a yes. */
@Composable
internal fun ArtOfferDialog(onYes: () -> Unit, onNo: () -> Unit) {
    val first = remember { FocusRequester() }
    ProvideHints(popupHints("Not now")) { if (it == "B") onNo() }
    Box(
        Modifier.fillMaxSize().trapFocus().background(Color.Black.copy(alpha = 0.6f))
            .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && (e.key == Key.ButtonB || e.key == Key.Escape)) { onNo(); true } else false },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.popupWidth(520.dp).background(Lh.colors.surface, RoundedCornerShape(18.dp)).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Download game art?", color = Lh.colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Backgrounds, logos and screenshots for your games, and for new ones as you add them. They come from Steam, libretro and, with a key, SteamGridDB. " +
                    "Games without any use their cover. You can change this in Settings → Covers.",
                color = Lh.colors.textMuted, fontSize = 15.sp, lineHeight = 20.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton("Download", Modifier.focusRequester(first), onClick = onYes)
                PillButton("Not now", onClick = onNo)
            }
        }
    }
    FocusOnAppear(first, Unit)
}
