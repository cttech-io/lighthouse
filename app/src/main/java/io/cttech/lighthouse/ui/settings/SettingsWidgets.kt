package io.cttech.lighthouse.ui.settings

import io.cttech.lighthouse.ui.components.rememberTicks
import io.cttech.lighthouse.ui.components.tickOnFocus
import io.cttech.lighthouse.ui.components.popupWidth
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.ui.components.FocusOnAppear
import io.cttech.lighthouse.ui.components.trapFocus

private val RowShape = RoundedCornerShape(12.dp)

/**
 * Settings' description strip: with a controller, the focused row's note shows once, in a fixed place at the
 * bottom, instead of every row carrying its paragraph. Rows outside a strip (pop-ups, setup) and touch use keep
 * their notes inline.
 */
internal class SettingHelp {
    var text by mutableStateOf<String?>(null)
        private set
    private var owner: Any? = null

    fun show(owner: Any, text: String?) { this.owner = owner; this.text = text }
    fun clear(owner: Any) { if (this.owner === owner) { this.owner = null; text = null } }
}

internal val LocalSettingHelp = staticCompositionLocalOf<SettingHelp?> { null }

/** True when this row's note should be drawn under it rather than in the help strip. */
@Composable
private fun notesInline(): Boolean =
    LocalSettingHelp.current == null || LocalInputModeManager.current.inputMode == InputMode.Touch

/** The strip itself: drawn by the Settings screen above its button hints. */
@Composable
internal fun SettingHelpStrip(help: SettingHelp, modifier: Modifier = Modifier) {
    if (LocalInputModeManager.current.inputMode == InputMode.Touch) return
    Box(modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.TopStart) {
        // Already read with the focused row (its state), so TalkBack skips the strip.
        help.text?.let { Text(it, color = Lh.colors.textMuted, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.clearAndSetSemantics {}) }
    }
}

@Composable
internal fun SectionTitle(title: String) {
    Spacer(Modifier.height(8.dp))
    // Read as written, not letter by letter as all-caps can be, and a heading so TalkBack can jump between sections.
    Text(
        title.uppercase(), color = Lh.colors.textMuted.copy(alpha = 0.75f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.clearAndSetSemantics { contentDescription = title; heading() },
    )
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) =
    Text(text, color = Lh.colors.textMuted, fontSize = 14.sp, lineHeight = 19.sp, modifier = modifier)

/**
 * The basic settings line: a label on the left, a value on the right, optional note underneath.
 * Focusable; A or a tap runs [onClick]. [onLeft]/[onRight] (D-pad) make it a ◀ value ▶ chooser.
 */
@Composable
internal fun SettingRow(
    label: String,
    value: String? = null,
    modifier: Modifier = Modifier,
    note: String? = null,
    enabled: Boolean = true,
    /** Marked "●" and reported as selected: the current choice in a picker. */
    selected: Boolean = false,
    onLeft: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val help = LocalSettingHelp.current
    val inline = notesInline()
    val owner = remember { Any() }
    if (help != null) {
        LaunchedEffect(focused, note) { if (focused) help.show(owner, note) else help.clear(owner) }
        DisposableEffect(help) { onDispose { help.clear(owner) } }
    }
    Column(
        modifier
            // One announcement (the clickable merges the row): label, value as the state ("Layout, Grid"), then the
            // note. The ◀ ▶ arrows aren't read.
            .semantics {
                // The note is in the strip, not under the row: TalkBack still reads it with the row, after the value.
                val state = listOfNotNull(value, note.takeIf { !inline })
                if (state.isNotEmpty()) stateDescription = state.joinToString(". ")
                if (selected) this.selected = true
            }
            .fillMaxWidth()
            .background(if (focused) Lh.colors.text.copy(alpha = 0.14f) else Lh.colors.text.copy(alpha = 0.05f), RowShape)
            .border(if (focused) 2.dp else 0.dp, if (focused) Lh.colors.focus else Color.Transparent, RowShape)
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> onLeft?.let { it(); true } ?: false
                    Key.DirectionRight -> onRight?.let { it(); true } ?: false
                    else -> false
                }
            }
            .onKeyEvent { e -> if (enabled && e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { onClick(); true } else false }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) Text("● ", color = Lh.colors.text, fontSize = 16.sp, modifier = Modifier.clearAndSetSemantics {})
            Text(label, color = if (enabled) Lh.colors.text else Lh.colors.textMuted, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (value != null) {
                val arrows = onLeft != null || onRight != null
                Text(
                    if (arrows && focused) "◀  $value  ▶" else value,
                    color = if (focused) Lh.colors.text else Lh.colors.textMuted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
        if (inline) note?.let { Note(it) }
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, modifier: Modifier = Modifier, note: String? = null, onToggle: (Boolean) -> Unit) {
    val ticks = rememberTicks()
    val toggle = { onToggle(!checked); ticks.press() }
    SettingRow(
        label, if (checked) "On" else "Off", modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(checked) }, note,
        onLeft = toggle, onRight = toggle, onClick = toggle,
    )
}

/** ◀ option ▶: A or D-pad right picks the next option, D-pad left the previous one. */
@Composable
internal fun <T> ChoiceRow(
    label: String,
    options: List<T>,
    selected: T,
    display: (T) -> String,
    modifier: Modifier = Modifier,
    note: String? = null,
    onSelect: (T) -> Unit,
) {
    val i = options.indexOf(selected).coerceAtLeast(0)
    val ticks = rememberTicks()
    fun step(d: Int) { onSelect(options[(i + d).mod(options.size)]); ticks.move() }
    SettingRow(label, display(selected), modifier, note, onLeft = { step(-1) }, onRight = { step(+1) }) { step(+1) }
}

/** A small list pop-up: pick one of [options]. B / Back / tap outside closes. */
@Composable
internal fun <T> OptionPicker(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    detail: (T) -> String? = { null },
    onPick: (T) -> Unit,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    CompositionLocalProvider(LocalSettingHelp provides null) {
    Box(
        Modifier
            .fillMaxSize()
            .trapFocus()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(indication = null, interactionSource = null, onClick = onClose)
            .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && (e.key == Key.ButtonB || e.key == Key.Escape)) { onClose(); true } else false },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .popupWidth(460.dp)
                .heightIn(max = 520.dp)
                .background(Lh.colors.surface, RoundedCornerShape(18.dp))
                .clickable(indication = null, interactionSource = null) {}
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, color = Lh.colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            val focusIndex = options.indexOf(selected).coerceAtLeast(0)
            options.forEachIndexed { i, o ->
                SettingRow(
                    label = label(o),
                    note = detail(o),
                    selected = o == selected,
                    modifier = if (i == focusIndex) Modifier.focusRequester(first) else Modifier,
                ) { onPick(o) }
            }
        }
    }
    }
    FocusOnAppear(first, Unit)
}
