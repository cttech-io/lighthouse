package io.cttech.lighthouse.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import io.cttech.lighthouse.art.GameArt
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.ui.home.logoReadable
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.roundToInt

/** How wide a card [cover] wide opens: 16:9 at the cover's height, or what the screen has room for. Null: not worth opening. */
internal fun wideCardWidth(cover: Dp, screen: Dp, scale: Float): Dp? =
    minOf(cover * 1.5f * (16f / 9f), (screen - 96.dp) / scale).takeIf { it >= cover * 1.4f }

/** A cover that opens sideways into the game's art while it has focus; the cards after it move along. */
internal class WideCard(
    val modifier: Modifier, private val art: GameArt?, private val cover: Dp, private val width: Dp, private val open: Animatable<Float, *>,
) {
    /** An open card grows by as many pixels as a cover does, not as much for its size: it ran into its neighbours. */
    fun scale(focused: Float): Float = 1f + (focused - 1f) * (1f + (cover / width - 1f) * open.value)

    /** Over the cover, fading in as the card opens. */
    @Composable
    fun BoxScope.Content(game: Game, scale: Float, shape: Shape) {
        val picture = art?.wide ?: return
        // Only loaded for a card that opens, not for every card on the shelf.
        val visible by remember(open) { derivedStateOf { open.value > 0f } }
        if (!visible) return
        val context = LocalContext.current
        val px = with(LocalDensity.current) { (width * scale).roundToPx() }
        val filter = if (game.offline) Greyscale else null
        Box(Modifier.fillMaxSize().clip(shape).graphicsLayer { alpha = open.value }.clearAndSetSemantics {}) {
            AsyncImage(
                model = remember(picture, px) { ImageRequest.Builder(context).data(File(picture)).size(px, px * 9 / 16).build() },
                contentDescription = null, contentScale = ContentScale.Crop, colorFilter = filter,
                modifier = Modifier.align(Alignment.Center).fillMaxHeight().requiredWidth(width),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
            Column(Modifier.align(Alignment.BottomStart).requiredWidthStart(width).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.Bottom) {
                val logo = art.logo?.takeIf { logoReadable(art.logoLightness, Color.Black) }
                if (logo != null) AsyncImage(
                    model = remember(logo) { ImageRequest.Builder(context).data(File(logo)).size(Size.ORIGINAL).build() },
                    contentDescription = null, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart, colorFilter = filter,
                    modifier = Modifier.fillMaxWidth(0.5f).height(width * (9f / 16f) * 0.3f),
                ) else Text(
                    game.title, color = Color.White, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.8f),
                )
            }
        }
    }
}

/** Laid out [width] wide from the left whatever room there is yet, so text doesn't wrap anew as the card opens. */
private fun Modifier.requiredWidthStart(width: Dp) = layout { measurable, constraints ->
    val p = measurable.measure(Constraints.fixedWidth(width.roundToPx()))
    layout(constraints.maxWidth.coerceAtMost(p.width), p.height) { p.place(0, 0) }
}

@Composable
internal fun BoxScope.WideArt(card: WideCard, game: Game, scale: Float, shape: Shape) = with(card) { Content(game, scale, shape) }

/** [growth]: how much larger the card's parent draws it when focused, which the cards after an open one make room for. */
@Composable
internal fun rememberWideCard(cover: Dp, art: GameArt?, focused: Boolean, growth: Float): WideCard {
    val full = wideCardWidth(cover, LocalConfiguration.current.screenWidthDp.dp, growth)
    val opens = focused && full != null && art?.wide != null
    val open = remember { Animatable(0f) }
    val inView = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    LaunchedEffect(opens, full) {
        if (!opens || full == null) { open.animateTo(0f, tween(CLOSE_MS)); return@LaunchedEffect }
        // Going quickly along a row opens nothing on the way.
        delay(REST_MS)
        open.animateTo(1f, tween(OPEN_MS))
        // At the right-hand side of the screen it opened past the edge.
        with(density) { inView.bringIntoView(Rect(-EDGE.toPx(), 0f, (full + EDGE).toPx(), (cover * 1.5f).toPx())) }
    }
    val modifier = remember(cover, full, growth) {
        Modifier.bringIntoViewRequester(inView).layout { measurable, _ ->
            val w = cover.toPx()
            val now = w + ((full ?: cover).toPx() - w) * open.value
            val p = measurable.measure(Constraints.fixed(now.roundToInt(), (w * 1.5f).roundToInt()))
            layout((now + (now - w) * (growth - 1f)).roundToInt(), p.height) { p.place(0, 0) }
        }
    }
    return remember(modifier, art, full) { WideCard(modifier, art, cover, full ?: cover, open) }
}

private val EDGE = 24.dp
private const val REST_MS = 240L
private const val OPEN_MS = 220
private const val CLOSE_MS = 160
