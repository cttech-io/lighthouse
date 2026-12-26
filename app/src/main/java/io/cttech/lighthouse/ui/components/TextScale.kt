package io.cttech.lighthouse.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

/** The most Lighthouse's own text size adds up to with Android's. */
const val MAX_TEXT_SCALE = 2f

/** How much larger than designed text is drawn (Android's font size and Lighthouse's), for the few sizes that must follow it. */
@Composable
fun textScale(): Float = LocalDensity.current.fontScale
