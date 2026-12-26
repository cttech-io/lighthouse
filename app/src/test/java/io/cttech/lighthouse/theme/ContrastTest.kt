package io.cttech.lighthouse.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Text and highlights can be read in every built-in theme (WCAG AA), with any accent the user can pick. */
class ContrastTest {
    private val themes: Map<String, ThemeColors> = File("src/main/assets/themes").listFiles()!!.associate { dir ->
        val json = File(dir, "theme.json").readText()
        fun c(name: String) = Color(0xFF000000 or Regex("\"$name\": \"#(\\w{6})\"").find(json)!!.groupValues[1].toLong(16))
        dir.name to ThemeColors(c("background"), c("surface"), c("accent"), c("text"), c("textMuted"), c("focus"))
    }

    private fun check(what: String, fg: Color, bg: Color, atLeast: Float) =
        assertTrue("$what: ${contrast(fg, bg)}", contrast(fg, bg) >= atLeast)

    private fun Color.faded(on: Color) = copy(alpha = 0.85f).compositeOver(on)

    @Test
    fun textIsReadableInEveryTheme() = themes.forEach { (name, c) ->
        for (bg in listOf(c.background, c.surface)) {
            check("$name text", c.text, bg, 7f)
            check("$name muted text", c.textMuted, bg, 4.5f)
            check("$name faded muted text", c.textMuted.faded(bg), bg, 4.5f)
            check("$name focus outline", c.focus, bg, 3f)
        }
        check("$name button", c.text, c.button, 4.5f)
        check("$name highlighted button", inkOn(c.focus), c.focus, 4.5f)
        check("$name highlight against a button", c.focus, c.button, 3f)
    }

    @Test
    fun switchesAndSlidersAreReadableWithEveryAccent() = themes.forEach { (name, own) ->
        val theme = ThemeRepository.Fallback.copy(colors = own)
        for (accent in listOf(null) + Accents.all.map { it.second }) {
            val c = theme.customised(ThemeCustom(accent = accent)).colors
            check("$name, $accent on tile", c.text, c.switchedOn, 4.5f)
            check("$name, $accent on tile's state", c.text.faded(c.switchedOn), c.switchedOn, 4.5f)
            check("$name, $accent slider", c.accent, c.surface, 3f)
        }
    }

    @Test
    fun thereIsALightTheme() = assertEquals(setOf("daylight"), themes.filterValues { it.isLight }.keys)

    @Test
    fun lightHighlightsGetBlackText_darkOnesWhite() {
        assertEquals(Color.Black, inkOn(Color(0xFF7DFFD9)))
        assertEquals(Color.White, inkOn(Color(0xFF123A8C)))
    }

    @Test
    fun anyHighlightIsReadable() {
        for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
            val bg = Color(r, g, b)
            check("$r $g $b", inkOn(bg), bg, 4.5f)
        }
    }

    @Test
    fun aColourThatAlreadyStandsOutIsKept() {
        val sky = Color(0xFF6FA8FF)
        assertEquals(sky, sky.readableOn(Color.Black, 4.5f))
        assertTrue(contrast(sky.readableOn(Color.White, 4.5f), Color.White) >= 4.5f)
    }

    @Test
    fun theDimOfALightThemeIsLight() {
        val light = ThemeRepository.Fallback.copy(colors = themes.getValue("daylight"), scrim = 0.5f)
        assertEquals(light.colors.background.copy(alpha = 0.5f), light.scrimColor)
        assertEquals(Color.Black.copy(alpha = 0.5f), ThemeRepository.Fallback.copy(scrim = 0.5f).scrimColor)
    }
}
