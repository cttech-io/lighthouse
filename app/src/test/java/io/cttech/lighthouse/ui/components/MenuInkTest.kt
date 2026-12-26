package io.cttech.lighthouse.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The highlighted row takes the theme's (or the user's) focus colour, whatever it is: its text has to stay readable. */
class MenuInkTest {
    @Test
    fun lightHighlightsGetBlackText_darkOnesWhite() {
        assertEquals(Color.Black, inkOn(Color(0xFF7DFFD9)))
        assertEquals(Color.Black, inkOn(Color.White))
        assertEquals(Color.White, inkOn(Color(0xFF123A8C)))
    }

    @Test
    fun everyHighlightIsReadable() {
        for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
            val bg = Color(r, g, b)
            val (hi, lo) = listOf(bg.luminance(), inkOn(bg).luminance()).sortedDescending()
            assertTrue("$r $g $b", (hi + 0.05f) / (lo + 0.05f) >= 4.5f)
        }
    }
}
