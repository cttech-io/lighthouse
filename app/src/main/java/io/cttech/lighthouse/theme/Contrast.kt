package io.cttech.lighthouse.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

// Colours come from themes and the user, so what's drawn on them is worked out rather than assumed to be white.

/** WCAG contrast of two opaque colours, 1 to 21: text needs 4.5, large text, icons and outlines 3. */
fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return maxOf(x, y) / minOf(x, y)
}

/** Black or white, whichever reads better on [background]. */
fun inkOn(background: Color): Color = if (background.luminance() > 0.179f) Color.Black else Color.White

/** This colour, darkened (or lightened, on a dark [background]) only as far as it takes to stand out from it by [ratio]. */
fun Color.readableOn(background: Color, ratio: Float): Color {
    val end = inkOn(background)
    return (0..20).asSequence().map { lerp(this, end, it / 20f) }.first { contrast(it, background) >= ratio || it == end }
}

/** Dark text on a light background. */
val ThemeColors.isLight: Boolean get() = background.luminance() > 0.4f

/** A button that isn't highlighted, and a switch that's on, as they come out on [ThemeColors.surface]. */
val ThemeColors.button: Color get() = text.copy(alpha = 0.12f).compositeOver(surface)
val ThemeColors.switchedOn: Color get() = accent.copy(alpha = if (isLight) 0.25f else 0.32f).compositeOver(surface)

/** What a theme's scrim (and the user's Dim) lays over its images so text can be read: towards the background, not always black. */
val LhTheme.scrimColor: Color get() = (if (colors.isLight) colors.background else Color.Black).copy(alpha = scrim)
