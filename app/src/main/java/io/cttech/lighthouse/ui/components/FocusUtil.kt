package io.cttech.lighthouse.ui.components

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager

/**
 * Moves focus into a pop-up once its first control exists. A single requestFocus() on the first frame can
 * fail silently (the node isn't attached yet), leaving focus behind the pop-up where its B handler never
 * sees key events. requestFocus() throws until attached, so retry for a few frames.
 * Pop-ups opened by touch (e.g. long-press a game) leave Android in touch mode, where buttons refuse focus;
 * switch to keyboard mode first so the D-pad can take over straight away.
 */
@Composable
fun FocusOnAppear(requester: FocusRequester, vararg keys: Any?) {
    val inputMode = LocalInputModeManager.current
    // Set when every try failed: Android 11 and 12 start apps in touch mode, which an app can't leave by itself
    // (requestInputMode only works from Android 13), and in touch mode buttons refuse focus. requestFocus() then
    // returns false rather than throwing, so the controller did nothing at all until the screen was touched.
    val missed = androidx.compose.runtime.remember { booleanArrayOf(false) }
    LaunchedEffect(*keys) {
        missed[0] = false
        if (inputMode.inputMode == InputMode.Touch) inputMode.requestInputMode(InputMode.Keyboard)
        repeat(30) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
        missed[0] = true
    }
    RetryWhenTouchModeEnds(requester, missed, *keys)
}

/**
 * Keeps D-pad focus inside a pop-up while it's open. Without this, moving past an edge (e.g. right of the
 * last theme card) searched the whole screen and landed on the top bar behind the pop-up, where the
 * pop-up's key handlers no longer see presses. Apply to the pop-up's outermost container.
 */
fun androidx.compose.ui.Modifier.trapFocus(): androidx.compose.ui.Modifier =
    this
        .then(androidx.compose.ui.Modifier.focusProperties { onExit = { cancelFocusChange() } })
        .then(androidx.compose.ui.Modifier.focusGroup())

/**
 * Keeps ◀ ▶ inside a shelf: at its end they do nothing. Without this, right on the last game searched the whole screen and
 * landed on the search or status icons. Up and down still leave it.
 */
fun androidx.compose.ui.Modifier.keepSideways(): androidx.compose.ui.Modifier =
    this
        .then(
            androidx.compose.ui.Modifier.focusProperties {
                onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
            },
        )
        .then(androidx.compose.ui.Modifier.focusGroup())

/**
 * Runs [action] when the space around a pop-up is tapped; on the pop-up itself, `onTap {}` keeps taps from getting there.
 * Not a clickable: TalkBack would stop on it, as a button the size of the screen without a name.
 */
@Composable
fun androidx.compose.ui.Modifier.onTap(action: () -> Unit): androidx.compose.ui.Modifier {
    val current by androidx.compose.runtime.rememberUpdatedState(action)
    return this.pointerInput(Unit) { detectTapGestures { current() } }
}

/**
 * Safety net for full-screen pages: if focus leaves this subtree entirely (the focused row was removed, a
 * list reloaded), hand it to [fallback]. Without focus, Compose gets no key events, so B would stop working.
 * Apply before [trapFocus] so it observes the page's focus group.
 */
@Composable
fun androidx.compose.ui.Modifier.refocusWhenLost(fallback: () -> FocusRequester): androidx.compose.ui.Modifier {
    var lost by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val hasFocus = androidx.compose.runtime.remember { booleanArrayOf(false) }
    LaunchedEffect(lost) {
        if (lost == 0) return@LaunchedEffect
        repeat(60) {
            withFrameNanos { }
            // Someone else (e.g. a closing pop-up returning focus to its opener) got there first: leave it.
            if (hasFocus[0]) return@LaunchedEffect
            if (runCatching { fallback().requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    // Coming back from another app (a game, Magisk, Android settings) can leave nothing focused without a
    // focus-change callback here, so re-check on every resume; the loop above returns at once if focus is fine.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { lost++; onPauseOrDispose { } }
    return this.then(androidx.compose.ui.Modifier.onFocusChanged { hasFocus[0] = it.hasFocus; if (!it.hasFocus) lost++ })
}

/**
 * Width for pop-ups and panels: [max] on big screens, never wider than the screen minus a margin
 * (small handhelds are ~430–640dp wide). Use in place of a fixed width.
 */
fun androidx.compose.ui.Modifier.popupWidth(max: androidx.compose.ui.unit.Dp, margin: androidx.compose.ui.unit.Dp = 16.dp): androidx.compose.ui.Modifier =
    this.padding(horizontal = margin).widthIn(max = max).fillMaxWidth()

/**
 * Takes focus with [requester] the moment Android leaves touch mode (the first controller press does that), if
 * [missed] says the earlier tries failed. On Android 11 and 12 an app starts in touch mode and can't leave it by
 * itself, and buttons refuse focus until it does.
 */
@Composable
fun RetryWhenTouchModeEnds(requester: FocusRequester, missed: BooleanArray, vararg keys: Any?) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view, *keys) {
        val listener = android.view.ViewTreeObserver.OnTouchModeChangeListener { inTouchMode ->
            if (!inTouchMode && missed[0]) {
                view.post { if (runCatching { requester.requestFocus() }.getOrDefault(false)) missed[0] = false }
            }
        }
        view.viewTreeObserver.addOnTouchModeChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnTouchModeChangeListener(listener) }
    }
}

/** While a pop-up is open over this ([covered]), TalkBack stays out of it. */
fun androidx.compose.ui.Modifier.silentWhen(covered: Boolean): androidx.compose.ui.Modifier =
    if (covered) clearAndSetSemantics {} else this
