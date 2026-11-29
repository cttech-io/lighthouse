package io.cttech.lighthouse.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class FontsTest {
    private fun theme(font: String?) = ThemeRepository.Fallback.copy(id = "t", font = font)

    @Test fun themeSettingUsesTheThemesFont() {
        assertEquals("nunito", LhFonts.resolve(LhFonts.THEME, theme("nunito")).id)
    }

    @Test fun themeWithoutAFontGetsTheSystemFont() {
        assertEquals(LhFonts.SYSTEM, LhFonts.resolve(LhFonts.THEME, theme(null)).id)
    }

    @Test fun userChoiceBeatsTheTheme() {
        assertEquals("rajdhani", LhFonts.resolve("rajdhani", theme("nunito")).id)
    }

    @Test fun unknownChoiceFallsBackToSystem() {
        assertEquals(LhFonts.SYSTEM, LhFonts.resolve("comic-sans", theme("nunito")).id)
    }

    @Test fun idsAreUnique() {
        assertEquals(LhFonts.all.size, LhFonts.all.map { it.id }.toSet().size)
    }
}
