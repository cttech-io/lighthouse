package io.cttech.lighthouse.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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

/** The navigation "tick" at the user's chosen strength (Settings → Controls). Does nothing when Off. */
@Composable
fun rememberNavTick(): () -> Unit {
    val haptics = LocalHapticFeedback.current
    val type = when (LocalAppSettings.current.haptics) {
        HapticStrength.Off -> return {}
        HapticStrength.Light -> HapticFeedbackType.SegmentFrequentTick
        HapticStrength.Normal -> HapticFeedbackType.SegmentTick
        HapticStrength.Strong -> HapticFeedbackType.ContextClick
    }
    return { haptics.performHapticFeedback(type) }
}
