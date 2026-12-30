package io.cttech.lighthouse.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.cttech.lighthouse.art.GameArt
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.ui.components.FocusOnAppear
import io.cttech.lighthouse.ui.components.HintBarHeight
import io.cttech.lighthouse.ui.components.ProvideHints
import io.cttech.lighthouse.ui.components.keepSideways
import io.cttech.lighthouse.ui.components.onTap
import io.cttech.lighthouse.ui.components.rememberTicks
import io.cttech.lighthouse.ui.components.tickOnFocus
import io.cttech.lighthouse.ui.components.trapFocus
import java.io.File

/** Behind the whole details page only art made to be a background is sharp: a screenshot or the cover is blurred. */
internal fun softPicture(game: Game, art: GameArt?): ShowcasePicture? =
    art?.background?.let { ShowcasePicture(it, soft = false) }
        ?: (art?.screenshots?.firstOrNull() ?: game.coverPath)?.let { ShowcasePicture(it, soft = true) }

/** The game's art over the whole page, darkening (on a light theme: lightening) towards the bottom, where the text is. */
@Composable
internal fun DetailsBackdrop(picture: ShowcasePicture?) = ShadedArt(picture, 0f to 0.66f, 0.45f to 0.84f, 0.75f to 0.96f)

/** [picture] over the whole screen, under the theme's background colour at [shade]'s strengths, from top to bottom. */
@Composable
internal fun ShadedArt(picture: ShowcasePicture?, vararg shade: Pair<Float, Float>) {
    val context = LocalContext.current
    val background = Lh.colors.background
    Crossfade(picture, Modifier.fillMaxSize(), animationSpec = tween(260), label = "shadedArt") { p ->
        if (p != null) Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = remember(p) { ImageRequest.Builder(context).data(File(p.path)).apply { if (p.soft) tiny(24, 24) }.build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = if (p.soft) FilterQuality.High else FilterQuality.Low,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(*Array(shade.size) { shade[it].first to background.copy(alpha = shade[it].second) }))
            })
        }
    }
}

/** Decoded at a few pixels, for a blur. Exact: otherwise a sharp copy that's still in memory is used instead. */
internal fun ImageRequest.Builder.tiny(width: Int, height: Int) = size(width, height).precision(coil3.size.Precision.EXACT)

/** Which screenshot has (or gets back) the focus, and which one is open full screen. */
internal class ScreenshotsState {
    var last by mutableIntStateOf(0)
    var open by mutableStateOf<Int?>(null)
    val requester = FocusRequester()
}

/**
 * ▼ out of these buttons goes to [target]. The nearest below is judged by its middle, so a wide description lost to
 * the first screenshot under it.
 */
internal fun Modifier.downTo(target: FocusRequester?): Modifier =
    if (target == null) this
    else focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Down) target.requestFocus() } }.focusGroup()

/** The game's screenshots in a row, which scrolls right to the sides of the screen, [edge] away. ◀ ▶ stay in it, ▲ goes to [above], A opens one full screen. */
@Composable
internal fun ScreenshotRow(shots: List<String>, state: ScreenshotsState, above: FocusRequester, cardHeight: Dp, modifier: Modifier = Modifier, edge: Dp = 0.dp) {
    val last = state.last.coerceIn(0, shots.lastIndex)
    Column(modifier) {
        Text("Screenshots", color = Lh.colors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = edge).semantics { heading() })
        Row(
            Modifier
                // Always in at the one left last, not the one that happens to be below the button.
                .focusProperties { onEnter = { state.requester.requestFocus() } }
                .keepSideways()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 10.dp, horizontal = edge),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            shots.forEachIndexed { i, path ->
                ScreenshotCard(
                    path, "Screenshot ${i + 1} of ${shots.size}",
                    Modifier.height(cardHeight).focusProperties { up = above }.then(if (i == last) Modifier.focusRequester(state.requester) else Modifier),
                    onFocused = { state.last = i },
                ) { state.last = i; state.open = i }
            }
        }
    }
}

@Composable
private fun ScreenshotCard(path: String, says: String, modifier: Modifier, onFocused: () -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    // The shape of the picture itself: 4:3, wide, or a DS's two screens on top of each other.
    var ratio by remember(path) { mutableFloatStateOf(16f / 9f) }
    val scale = animateFloatAsState(if (focused) 1.03f else 1f, label = "shotScale")
    val shape = RoundedCornerShape(10.dp)
    AsyncImage(
        model = remember(path) { ImageRequest.Builder(context).data(File(path)).build() },
        contentDescription = says,
        contentScale = ContentScale.Crop,
        onSuccess = { s -> s.result.image.let { if (it.width > 0 && it.height > 0) ratio = (it.width.toFloat() / it.height).coerceIn(0.5f, 2.4f) } },
        modifier = modifier
            .aspectRatio(ratio, matchHeightConstraintsFirst = true)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .clip(shape)
            .background(Lh.colors.surface)
            .border(3.dp, if (focused) Lh.colors.focus else Color.Transparent, shape)
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { onOpen(); true } else false }
            .clickable(role = Role.Button, onClickLabel = "Open full screen", onClick = onOpen),
    )
}

/** One screenshot over the whole screen; ◀ ▶ (or a swipe) go to the others, B (or a tap) closes it. */
@Composable
internal fun ScreenshotViewer(shots: List<String>, state: ScreenshotsState, onClose: () -> Unit) {
    val at = (state.open ?: return).coerceIn(0, shots.lastIndex)
    val context = LocalContext.current
    val ticks = rememberTicks()
    val focus = remember { FocusRequester() }
    fun go(by: Int) {
        val to = (state.open ?: return) + by
        if (to in shots.indices) { state.open = to; state.last = to; ticks.focus() }
    }
    val swipe by rememberUpdatedState<(Int) -> Unit> { go(it) }
    ProvideHints(if (shots.size > 1) listOf("B" to "Close", "◀ ▶" to "Next") else listOf("B" to "Close")) { b ->
        when (b) { "B" -> onClose(); "◀" -> go(-1); "▶" -> go(1) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .trapFocus()
            .background(Lh.colors.background) // the hint bar over it is in the theme's colours
            .onTap(onClose)
            .pointerInput(Unit) {
                var moved = 0f
                detectHorizontalDragGestures(
                    onDragStart = { moved = 0f },
                    onDragEnd = { if (moved < -48.dp.toPx()) swipe(1) else if (moved > 48.dp.toPx()) swipe(-1) },
                ) { change, by -> change.consume(); moved += by }
            }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> go(-1)
                    Key.DirectionRight -> go(1)
                    Key.ButtonB, Key.Escape, Key.Back -> onClose()
                    Key.ButtonA, Key.ButtonX, Key.DirectionUp, Key.DirectionDown -> Unit // not the page behind
                    else -> return@onKeyEvent false
                }
                true
            },
    ) {
        Crossfade(shots[at], Modifier.fillMaxSize().padding(bottom = HintBarHeight), animationSpec = tween(160), label = "screenshot") { path ->
            AsyncImage(
                model = remember(path) { ImageRequest.Builder(context).data(File(path)).build() },
                contentDescription = null, // the counter says which
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            "${at + 1} / ${shots.size}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .focusRequester(focus)
                .focusable()
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    FocusOnAppear(focus, Unit)
}
