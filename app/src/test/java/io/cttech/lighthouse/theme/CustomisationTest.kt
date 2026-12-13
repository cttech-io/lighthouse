package io.cttech.lighthouse.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CustomisationTest {
    private val theme = ThemeRepository.Fallback.copy(
        id = "t",
        scrim = 0.25f,
        platformTint = 0.5f,
        backgrounds = mapOf("default" to "asset/default.webp", "home" to "asset/home.webp", "platform:gba" to "asset/gba.webp"),
    )

    @Test fun nothingChangedIsTheSameTheme() {
        assertSame(theme, theme.customised(ThemeCustom()))
    }

    @Test fun wallpaperEverywhereReplacesEveryBackground() {
        val t = theme.customised(ThemeCustom(wallpaper = "/w.jpg", scope = WallpaperScope.Everywhere))
        assertEquals("/w.jpg", t.backgroundFor("home"))
        assertEquals("/w.jpg", t.backgroundFor("platform:gba"))
        assertEquals("/w.jpg", t.backgroundFor("platform:n64"))
        assertEquals(0f, t.platformTint)
    }

    @Test fun wallpaperOnHomeOnlyLeavesTabsAlone() {
        val t = theme.customised(ThemeCustom(wallpaper = "/w.jpg", scope = WallpaperScope.Home))
        assertEquals("/w.jpg", t.backgroundFor("home"))
        assertEquals("asset/gba.webp", t.backgroundFor("platform:gba"))
        assertEquals("asset/default.webp", t.backgroundFor("platform:n64"))
        assertEquals(0.5f, t.platformTint)
    }

    @Test fun dimAndAccentReplaceTheThemes() {
        val t = theme.customised(ThemeCustom(dim = 0.6f, accent = Color(0xFF2EC4B6)))
        assertEquals(0.6f, t.scrim)
        assertEquals(Color(0xFF2EC4B6), t.colors.accent)
        assertEquals(theme.colors.surface, t.colors.surface)
        assertEquals(theme.backgrounds, t.backgrounds)
    }

    @Test fun dimIsCapped() {
        assertEquals(0.9f, theme.customised(ThemeCustom(dim = 2f)).scrim)
    }

    @Test fun accentNamesAreUnique() {
        assertEquals(Accents.all.size, Accents.all.map { it.first }.toSet().size)
        assertEquals("Teal", Accents.name(Color(0xFF2EC4B6)))
    }

    @Test fun newThemeIdsAreSlugsNumberedWhenTaken() {
        assertEquals("my-aurora" to "My Aurora", newThemeId("My Aurora", emptySet()))
        assertEquals("my-aurora-3" to "My Aurora 3", newThemeId("My Aurora", setOf("my-aurora", "my-aurora-2")))
        assertEquals("my-theme", newThemeId("!!!", emptySet()).first)
    }

    @Test fun themeJsonHoldsTheThemeAndItsFiles() {
        val t = theme.customised(ThemeCustom(wallpaper = "/files/wallpaper/w-1.jpg", accent = Color(0xFF2EC4B6), dim = 0.3f)).copy(font = "inter")
        val o = themeJson(t, "my-t", "My T", mapOf("/files/wallpaper/w-1.jpg" to "wallpaper.jpg"))
        assertEquals("my-t", o.getString("id"))
        assertEquals("My T", o.getString("name"))
        assertEquals("inter", o.getString("font"))
        assertEquals("#FF2EC4B6", o.getJSONObject("colors").getString("accent"))
        assertEquals(0.3, o.getDouble("scrim"), 0.001)
        assertEquals("wallpaper.jpg", o.getJSONObject("backgrounds").getString("default"))
    }
}
