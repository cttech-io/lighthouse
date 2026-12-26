package io.cttech.lighthouse.ui.components

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.theme.Lh
import java.io.File

/** Which panels are up, so one that takes another's place (menu -> collections) doesn't slide in again. */
private object OpenPanels {
    var count = 0
    var lastClosed = 0L
    fun replacing() = count > 0 || SystemClock.uptimeMillis() - lastClosed < 150
}

/**
 * The menu panel: slides in from the right at full height, with [title], [lines] and an optional [picture] on top and
 * the rows ([MenuRow]) below, which scroll if they don't fit. Every list of choices uses it, so they all look alike.
 *
 * B and the back gesture run [onBack], which may go to the panel before this one ([backLabel] is its button hint); a tap
 * outside runs [onClose]. Keys are handled after the content, so B in a text field only ends typing.
 */
@Composable
fun SidePanel(
    title: String,
    onClose: () -> Unit,
    lines: List<String> = emptyList(),
    picture: (@Composable (compact: Boolean) -> Unit)? = null,
    onBack: () -> Unit = onClose,
    backLabel: String = "Close",
    /** Start opened it, so Start closes it too. */
    startCloses: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shown = remember { Animatable(if (OpenPanels.replacing()) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) }
    DisposableEffect(Unit) {
        OpenPanels.count++
        onDispose { OpenPanels.count--; OpenPanels.lastClosed = SystemClock.uptimeMillis() }
    }
    BackHandler(onBack = onBack)
    ProvideHints(popupHints(backLabel)) { if (it == "B") onBack() }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .trapFocus() // D-pad can't wander behind the panel
            .drawBehind { drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.7f))), alpha = shown.value) }
            .clickable(indication = null, interactionSource = null, onClick = onClose)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.ButtonB, Key.Escape -> { onBack(); true }
                    Key.ButtonStart -> { if (startCloses) onClose(); startCloses }
                    else -> false
                }
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        val compact = maxHeight < 440.dp
        Column(
            Modifier
                .padding(start = 40.dp) // small screens: always something to tap outside it
                .widthIn(max = 384.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .graphicsLayer { translationX = (1f - shown.value) * size.width }
                .background(Lh.colors.surface)
                .clickable(indication = null, interactionSource = null) {} // taps inside don't close
                .padding(horizontal = 16.dp),
        ) {
            Row(
                Modifier.padding(start = 8.dp, end = 8.dp, top = if (compact) 12.dp else 20.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                picture?.invoke(compact)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        title, color = Lh.colors.text, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                    )
                    lines.forEach { Text(it, color = Lh.colors.textMuted, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f).fadingEdges(scroll, 24.dp, vertical = true).verticalScroll(scroll).padding(bottom = 8.dp), content = content)
            // HOME draws the hints over the panel, in this space; a page with a bar of its own is covered, so they're here.
            if (LocalHintHost.current == null) HintBar(popupHints(backLabel)) { if (it == "B") onBack() }
            else Box(Modifier.height(HintBarHeight))
        }
    }
}

/** [game]'s cover, or its app icon, for the top of a [SidePanel]; null when it has neither. [small] on a menu's own pages. */
fun gamePicture(game: Game, small: Boolean = false): (@Composable (Boolean) -> Unit)? = when {
    game.coverPath != null -> { compact ->
        val width = if (small || compact) 44.dp else 72.dp
        AsyncImage(
            model = File(game.coverPath), contentDescription = null, contentScale = ContentScale.Crop,
            colorFilter = if (game.offline) Greyscale else null,
            modifier = Modifier.size(width, width * 1.5f).clip(RoundedCornerShape(8.dp)),
        )
    }
    game.packageName != null -> { _ -> AppPicture(game.packageName) }
    else -> null
}

@Composable
fun AppPicture(packageName: String) {
    rememberAppIcon(packageName)?.let { Image(it, contentDescription = null, modifier = Modifier.size(56.dp)) }
}

/** The icons of the menus, as SVG path data on a 24-unit grid; drawn as lines unless [filled]. */
enum class MenuIcon(internal val data: String, internal val filled: Boolean = false) {
    Play("M7 5L19 12L7 19Z", filled = true),
    Info("M3 12A9 9 0 1 1 21 12A9 9 0 1 1 3 12M12 11V16.5M12 7.5V7.6"),
    Heart("M12 20S4.5 15.4 4.5 10A4.2 4.2 0 0 1 12 7.4A4.2 4.2 0 0 1 19.5 10C19.5 15.4 12 20 12 20Z"),
    Move("M4 12H20M8 8L4 12L8 16M16 8L20 12L16 16"),
    Collections("M4 9H20V19H4ZM7 5H17"),
    Emulator("M8 8H16A5 5 0 0 1 16 18H8A5 5 0 0 1 8 8M8 11.5V14.5M6.5 13H9.5M15.5 12V12.1M17.5 14V14.1"),
    Rename("M4 20L5 16L16 5L19 8L8 19Z"),
    Hide("M3 12S6.5 6 12 6S21 12 21 12S17.5 18 12 18S3 12 3 12M4 4L20 20"),
    Show("M3 12S6.5 6 12 6S21 12 21 12S17.5 18 12 18S3 12 3 12M9.5 12A2.5 2.5 0 1 1 14.5 12A2.5 2.5 0 1 1 9.5 12"),
    Remove("M5 7H19M9 7V4H15V7M7 7L8 20H16L17 7"),
    Undo("M9 5L4 10L9 15M4 10H14A5 5 0 0 1 14 20H11"),
    Add("M12 5V19M5 12H19"),
    Check("M5 12.5L9.5 17L19 7.5"),
    Next("M9 6L15 12L9 18"),
}

@Composable
internal fun MenuGlyph(icon: MenuIcon, tint: Color, size: Int = 20) {
    val path = remember(icon) { PathParser().parsePathString(icon.data).toPath() }
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.minDimension / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (icon.filled) drawPath(path, tint)
            else drawPath(path, tint, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Black or white, whichever reads better on [background] (a theme's or the user's own highlight colour). */
internal fun inkOn(background: Color): Color = if (background.luminance() > 0.179f) Color.Black else Color.White

/**
 * One line of a [SidePanel]: [icon], [label], and what it's set to now ([value]) on the right. [opens] marks one that
 * leads to another panel, [quiet] one that's kept apart (Hide). A null [icon] leaves its space, so labels line
 * up, unless [indent] is false.
 */
@Composable
fun MenuRow(
    icon: MenuIcon?,
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    detail: String? = null,
    opens: Boolean = false,
    quiet: Boolean = false,
    indent: Boolean = true,
    /** The current choice of a list. */
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val highlight = Lh.colors.focus
    val ink = when { focused -> inkOn(highlight); quiet -> Lh.colors.textMuted; else -> Lh.colors.text }
    val soft = if (focused) ink.copy(alpha = 0.8f) else Lh.colors.textMuted
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) highlight else Color.Transparent)
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { onClick(); true } else false }
            .semantics { if (selected) this.selected = true }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) MenuGlyph(icon, ink) else if (indent) Box(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, color = soft, fontSize = 13.sp, lineHeight = 17.sp) }
        }
        value?.let { Text(it, color = soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp)) }
        if (opens) MenuGlyph(MenuIcon.Next, soft, 16)
    }
}

/** A [MenuRow] for what can't be undone: the first press asks ([confirmLabel]), the second does it, as [ConfirmPillButton]. */
@Composable
fun ConfirmMenuRow(icon: MenuIcon, label: String, confirmLabel: String, modifier: Modifier = Modifier, onConfirm: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    val ticks = rememberTicks()
    LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(4000); armed = false } }
    MenuRow(icon, if (armed) confirmLabel else label, modifier.onFocusChanged { if (!it.isFocused) armed = false }, quiet = true) {
        if (armed) { armed = false; onConfirm() } else { armed = true; ticks.press() }
    }
}

/** A thin line between groups of rows. */
@Composable
fun MenuDivider() = Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Lh.colors.text.copy(alpha = 0.12f)))
