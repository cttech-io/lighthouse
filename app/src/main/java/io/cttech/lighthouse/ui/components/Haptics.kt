package io.cttech.lighthouse.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.cttech.lighthouse.system.AppSettings
import io.cttech.lighthouse.system.HapticStrength
import io.cttech.lighthouse.system.LocalAppSettings
import kotlin.math.floor

/**
 * When a slider ticks: on every press that changes it; while held or dragged, once per level (or per tenth when there are
 * more than [MAX_BANDS] levels, which would be a buzz); and on reaching either end. Never when nothing changed, so an end
 * can be felt. Positions run from 0 to 1.
 */
internal object SliderTicks {
    private const val MAX_BANDS = 20

    fun ticks(from: Float, to: Float, levels: Int, press: Boolean): Boolean {
        if (from == to) return false
        val bands = if (levels in 1..MAX_BANDS) levels else 10
        fun band(position: Float) = floor(position * bands + 0.001f).toInt()
        return press || to <= 0f || to >= 1f || band(from) != band(to)
    }
}

/**
 * Which moves of the focus are the user's own: those right after a D-pad press. Focus also moves when a panel opens, a tab
 * changes or a game closes, and by touch, and none of those should tick. Keeps held buttons from becoming a buzz too.
 */
internal class NavKeys {
    private var movedAt = NEVER
    private var tickedAt = NEVER

    /** Every key press, before anything handles it ([at] in uptime milliseconds). Any other button ends a move. */
    fun pressed(dpad: Boolean, at: Long) { movedAt = if (dpad) at else NEVER }

    fun isMoving(at: Long): Boolean = movedAt != NEVER && at - movedAt <= FOCUS_FOLLOWS_MS

    /** Whether a tick is due at [at], which then counts as given. */
    fun claimTick(at: Long): Boolean {
        if (tickedAt != NEVER && at - tickedAt < MIN_GAP_MS) return false
        tickedAt = at
        return true
    }

    companion object {
        private const val NEVER = -1L
        /** Focus can take a few frames to follow, when a list has to scroll first. */
        private const val FOCUS_FOLLOWS_MS = 300L
        /** A held button repeats every 50 ms. */
        private const val MIN_GAP_MS = 90L

        /** The one [MainActivity][io.cttech.lighthouse.MainActivity] reports key presses to. */
        val shared = NavKeys()
    }
}

/**
 * The small vibrations, at the user's chosen strength (Settings → Controls; nothing when Off). The strength is read when
 * one is given, so changing it can be felt straight away.
 */
class Ticks internal constructor(private val haptics: HapticFeedback, private val settings: AppSettings) {
    /** The highlight arrived on an item. Only ticks when the D-pad moved it there. */
    fun focus() { if (NavKeys.shared.isMoving(SystemClock.uptimeMillis())) move() }

    /** One step along: a tab, the next option, a favourite passing another. At most about ten a second. */
    fun move() { if (NavKeys.shared.claimTick(SystemClock.uptimeMillis())) step() }

    /** One step of a slider, which decides itself how often ([SliderTicks]). */
    fun step() = give(HapticFeedbackType.SegmentFrequentTick, HapticFeedbackType.SegmentTick, HapticFeedbackType.ContextClick)

    /** Something was switched, or asks to be confirmed: firmer than moving. */
    fun press() = give(HapticFeedbackType.ContextClick, HapticFeedbackType.VirtualKey, HapticFeedbackType.LongPress)

    private fun give(light: HapticFeedbackType, normal: HapticFeedbackType, strong: HapticFeedbackType) {
        haptics.performHapticFeedback(
            when (settings.haptics) {
                HapticStrength.Off -> return
                HapticStrength.Light -> light
                HapticStrength.Normal -> normal
                HapticStrength.Strong -> strong
            },
        )
    }
}

@Composable
fun rememberTicks(): Ticks {
    val haptics = LocalHapticFeedback.current
    val settings = LocalAppSettings.current
    return remember(haptics, settings) { Ticks(haptics, settings) }
}

/** Ticks when the D-pad moves the highlight here. Goes before the modifier that makes it focusable. */
@Composable
fun Modifier.tickOnFocus(): Modifier {
    val ticks = rememberTicks()
    val focused = remember { booleanArrayOf(false) }
    return onFocusChanged {
        if (it.isFocused && !focused[0]) ticks.focus()
        focused[0] = it.isFocused
    }
}
