package io.cttech.lighthouse.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject

/** Where the user's own wallpaper shows: HOME only (platform tabs keep the theme's), or on every view. */
enum class WallpaperScope { Home, Everywhere }

/**
 * The user's changes on top of whichever theme is selected (Settings → Appearance → Your touches): their own
 * wallpaper, how much it's dimmed and an accent colour. Like the font, they stay when the theme changes. Null means
 * "the theme's own".
 */
data class ThemeCustom(
    /** Image model for the wallpaper (an absolute file path), or null for the theme's backgrounds. */
    val wallpaper: String? = null,
    val scope: WallpaperScope = WallpaperScope.Everywhere,
    /** 0..0.9 black over the backgrounds; replaces the theme's [LhTheme.scrim]. */
    val dim: Float? = null,
    val accent: Color? = null,
) {
    val isEmpty: Boolean get() = wallpaper == null && dim == null && accent == null
}

/** The theme with the user's [custom] changes applied. */
fun LhTheme.customised(custom: ThemeCustom): LhTheme {
    if (custom.isEmpty) return this
    val wallpaper = custom.wallpaper
    return copy(
        // The accents on offer are bright, for dark themes: on a light one they're darkened until they can be seen.
        colors = custom.accent?.let { colors.copy(accent = if (colors.isLight) it.readableOn(colors.surface, 3f) else it) } ?: colors,
        scrim = custom.dim?.coerceIn(0f, 0.9f) ?: scrim,
        backgrounds = when {
            wallpaper == null -> backgrounds
            custom.scope == WallpaperScope.Everywhere -> mapOf("default" to wallpaper)
            // HOME only: platform tabs keep the theme's images (their own, or its "default").
            else -> backgrounds + ("home" to wallpaper)
        },
        // The theme's tint is drawn for its own art; on a photo it's just a coloured smear.
        platformTint = if (wallpaper != null && custom.scope == WallpaperScope.Everywhere) 0f else platformTint,
    )
}

/** Accent colours offered in Settings, in the order ◀ ▶ steps through them. Bright enough for the dark themes. */
object Accents {
    val all: List<Pair<String, Color>> = listOf(
        "Sky" to Color(0xFF6FA8FF),
        "Indigo" to Color(0xFF8C8CFF),
        "Violet" to Color(0xFFB27CFF),
        "Pink" to Color(0xFFFF5FA2),
        "Red" to Color(0xFFFF5A5F),
        "Orange" to Color(0xFFFF8A3D),
        "Amber" to Color(0xFFFFB627),
        "Lime" to Color(0xFFB8E04A),
        "Green" to Color(0xFF4CD787),
        "Teal" to Color(0xFF2EC4B6),
        "Silver" to Color(0xFFD5DAE3),
    )

    fun name(color: Color): String = all.firstOrNull { it.second == color }?.first ?: hex(color)
}

/** Dim levels offered in Settings: none to heavy. */
val DIM_STEPS = listOf(0f, 0.15f, 0.3f, 0.45f, 0.6f, 0.75f)

internal fun hex(c: Color): String = "#%08X".format(c.toArgb())

/**
 * [theme] (already [customised]) as a theme.json for Lighthouse/themes/<id>/, so the user's touches become a theme of
 * their own, shareable like any other. [files] maps each background model in the theme to its file name in the folder.
 */
fun themeJson(theme: LhTheme, id: String, name: String, files: Map<String, String>): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("author", "Me")
    .put("version", 1)
    .putOpt("font", theme.font)
    .put("colors", JSONObject()
        .put("background", hex(theme.colors.background))
        .put("surface", hex(theme.colors.surface))
        .put("accent", hex(theme.colors.accent))
        .put("text", hex(theme.colors.text))
        .put("textMuted", hex(theme.colors.textMuted))
        .put("focus", hex(theme.colors.focus)))
    .put("cover", JSONObject().put("cornerRadius", theme.coverCorner.value.toDouble()).put("focusScale", theme.focusScale.toDouble()))
    .put("scrim", theme.scrim.toDouble())
    .put("platformTint", theme.platformTint.toDouble())
    .put("platformGradient", theme.platformGradient)
    .put("backgrounds", JSONObject().apply { theme.backgrounds.forEach { (view, model) -> files[model]?.let { put(view, it) } } })

/** An id and name for a new theme called [name] ("My Aurora" → "my-aurora"), numbered "2", "3"… if the id is [taken]. */
fun newThemeId(name: String, taken: Set<String>): Pair<String, String> {
    val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "my-theme" }
    if (base !in taken) return base to name
    val n = generateSequence(2) { it + 1 }.first { "$base-$it" !in taken }
    return "$base-$n" to "$name $n"
}
