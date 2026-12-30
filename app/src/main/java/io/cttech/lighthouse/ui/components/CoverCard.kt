package io.cttech.lighthouse.ui.components

import io.cttech.lighthouse.theme.Lh
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import kotlin.math.roundToInt
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.cttech.lighthouse.art.GameArt
import io.cttech.lighthouse.model.Game
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.unit.Dp


/**
 * A 2:3 cover tile. Until real artwork arrives (milestone 4) it draws a generated placeholder.
 * Handles its own focus visuals, haptic tick, and the A / X buttons.
 */
@Composable
fun CoverCard(
    game: Game,
    accent: Color,
    isFavourite: Boolean,
    modifier: Modifier = Modifier,
    focusedScale: Float = Lh.theme.focusScale,
    /** Largest scale the card is ever drawn at (including any scaling by its parent), so artwork is decoded sharp enough for it. */
    drawnScale: Float = focusedScale,
    onFocused: () -> Unit,
    onLaunch: () -> Unit,
    onToggleFavourite: () -> Unit,
    /** Start button or long-press: game options (change cover…). */
    onOptions: () -> Unit = {},
    /** The cover's width, when the card sizes itself so that it can open into [wide]; else [modifier] says how wide it is. */
    width: Dp? = null,
    /** Art to open into, shortly after the card gets focus. */
    wide: GameArt? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val opening = if (width != null) rememberWideCard(width, wide, focused, drawnScale / focusedScale) else null
    val ticks = rememberTicks()
    val corner = Lh.theme.coverCorner
    val CoverShape = remember(corner) { RoundedCornerShape(corner) }
    val ringColor = Lh.colors.focus
    val scale by animateFloatAsState(
        if (focused) focusedScale else 1f,
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "coverScale",
    )
    val ring = animateFloatAsState(if (focused) 1f else 0f, label = "coverRing") // read in draw phase
    val brush = remember(game.key, accent, game.offline) { placeholderBrush(game, accent) }

    Box(
        modifier
            .then(opening?.modifier ?: Modifier.aspectRatio(2f / 3f))
            .graphicsLayer { val s = opening?.scale(scale) ?: scale; scaleX = s; scaleY = s }
            .then(if (focused) Modifier.shadow(16.dp, CoverShape, ambientColor = accent, spotColor = accent) else Modifier)
            .background(brush, CoverShape)
            .drawWithContent {
                drawContent()
                val a = ring.value
                if (a > 0f) {
                    val w = 3.dp.toPx()
                    drawRoundRect(
                        ringColor.copy(alpha = 0.92f * a),
                        topLeft = Offset(w / 2, w / 2),
                        size = Size(size.width - w, size.height - w),
                        cornerRadius = CornerRadius(corner.toPx()),
                        style = Stroke(w),
                    )
                }
            }
            .onFocusChanged {
                if (it.isFocused && !focused) {
                    ticks.focus()
                    onFocused()
                }
                focused = it.isFocused
            }
            // TalkBack: the title once (not the artwork, monogram and title in turn), with X as an action. No
            // mergeDescendants here: the clickable below already merges, and a second boundary splits the card in two.
            .semantics {
                contentDescription = game.title
                spokenState(isFavourite, game.offline)?.let { stateDescription = it }
                customActions = listOf(
                    CustomAccessibilityAction(if (isFavourite) "Remove from favourites" else "Add to favourites") { onToggleFavourite(); true },
                )
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.ButtonA -> { onLaunch(); true }
                    Key.ButtonX -> { onToggleFavourite(); true }
                    Key.ButtonStart -> { onOptions(); true }
                    else -> false
                }
            }
            // Handles touch, Enter and D-pad centre.
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Play",
                onLongClickLabel = "Options",
                onLongClick = onOptions,
                onClick = onLaunch,
            ),
    ) {
        if (game.coverPath != null) {
            // Real artwork, decoded at the largest size the card is drawn at: focus scaling is a draw-time
            // transform, so decoding at the layout size alone would leave the focused card blurry.
            // The cover keeps its size while the card opens, or it would be decoded again on every frame.
            androidx.compose.foundation.layout.BoxWithConstraints((if (width != null) Modifier.fillMaxHeight().requiredWidth(width).align(Alignment.CenterStart) else Modifier.fillMaxSize()).clip(CoverShape)) {
                val context = LocalPlatformContext.current
                val bounded = constraints.hasBoundedWidth && constraints.hasBoundedHeight
                val w = if (bounded) (constraints.maxWidth * drawnScale).roundToInt() else 0
                val h = if (bounded) (constraints.maxHeight * drawnScale).roundToInt() else 0
                val request = remember(game.coverPath, w, h) {
                    ImageRequest.Builder(context).data(File(game.coverPath)).apply { if (w > 0 && h > 0) size(w, h) }.build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null, // the card says the title
                    contentScale = ContentScale.Crop,
                    colorFilter = if (game.offline) Greyscale else null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            val icon = rememberAppIcon(game.packageName)
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.align(Alignment.Center).padding(bottom = 18.dp).fillMaxSize(0.48f))
            }
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            // Small cards (side cards on 4:3 handhelds are ~60dp wide) only fit the initials, smaller and centred.
            val tiny = maxWidth < 90.dp
            Column(
                Modifier.fillMaxSize().clearAndSetSemantics {}.padding(if (tiny) 4.dp else 10.dp),
                verticalArrangement = if (tiny) androidx.compose.foundation.layout.Arrangement.Center else androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                horizontalAlignment = if (tiny) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                Text(
                    if (icon != null || game.packageName != null) "" else monogram(game.title),
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = if (tiny) 22.sp else 30.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    softWrap = false,
                )
                if (!tiny) Text(
                    game.title,
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                )
            }
            }
        }
        if (opening != null) WideArt(opening, game, drawnScale, CoverShape)
        if (game.offline) androidx.compose.foundation.layout.BoxWithConstraints(
            // Under the ring and the heart; the title behind stays readable.
            Modifier.fillMaxSize().clearAndSetSemantics {}.background(Color.Black.copy(alpha = 0.45f), CoverShape),
            contentAlignment = Alignment.Center,
        ) {
            if (maxWidth >= 90.dp) Text(
                "SD card out",
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }
        if (isFavourite) {
            Text("♥", color = Color(0xFFFF6A8A), fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).clearAndSetSemantics {}.padding(8.dp))
        }
    }
}

/** For a game whose card is out. */
internal val Greyscale = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) })

/** What TalkBack adds after a game's title. */
internal fun spokenState(isFavourite: Boolean, offline: Boolean): String? =
    listOfNotNull("Favourite".takeIf { isFavourite }, "SD card not inserted".takeIf { offline }).joinToString(", ").ifEmpty { null }

private fun monogram(title: String): String =
    title.split(' ', ':', '-').filter { it.isNotBlank() && it.first().isLetterOrDigit() }
        .take(2).joinToString("") { it.first().uppercase() }

/** Deterministic per-title gradient, nudged toward the platform accent. */
private fun placeholderBrush(game: Game, accent: Color): Brush {
    val h = (game.title.hashCode() and 0x7fffffff) % 360
    val base = Color.hsv(h.toFloat(), if (game.offline) 0f else 0.55f, 0.55f)
    val top = if (game.offline) base else lerp(base, accent, 0.35f)
    val bottom = lerp(base, Color.Black, 0.65f)
    return Brush.verticalGradient(listOf(top, bottom))
}
