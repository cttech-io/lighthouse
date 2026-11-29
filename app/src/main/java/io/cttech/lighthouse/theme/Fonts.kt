package io.cttech.lighthouse.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import io.cttech.lighthouse.R

/**
 * A typeface Lighthouse can draw its interface in (Settings → Appearance → Font). All bundled faces are SIL OFL 1.1
 * from Google Fonts, subset to Latin (see tools/fonts/README.md); characters they lack fall back to the system font.
 * Themes name one by [id] in theme.json ("font"), and the user can override it.
 */
data class LhFont(val id: String, val name: String, val family: FontFamily, val note: String)

object LhFonts {
    /** The setting's value meaning "whatever the theme asks for". */
    const val THEME = "theme"
    const val SYSTEM = "system"

    // The weights the UI actually uses. Variable fonts get one instance per weight.
    private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)

    private fun variable(res: Int) = FontFamily(
        weights.map { w -> Font(res, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight))) },
    )

    val all: List<LhFont> = listOf(
        LhFont(SYSTEM, "System", FontFamily.Default, "The device's own font (usually Roboto)."),
        LhFont("inter", "Inter", variable(R.font.inter), "Clean and very legible at a distance."),
        LhFont("nunito", "Nunito", variable(R.font.nunito), "Soft and rounded."),
        LhFont("lexend", "Lexend", variable(R.font.lexend), "Wide letters designed for easy reading."),
        LhFont("spacegrotesk", "Space Grotesk", variable(R.font.spacegrotesk), "Modern, a little quirky."),
        LhFont("exo2", "Exo 2", variable(R.font.exo2), "Geometric and techy."),
        LhFont(
            "rajdhani", "Rajdhani",
            FontFamily(
                Font(R.font.rajdhani_regular, FontWeight.Normal),
                Font(R.font.rajdhani_medium, FontWeight.Medium),
                Font(R.font.rajdhani_semibold, FontWeight.SemiBold),
                Font(R.font.rajdhani_bold, FontWeight.Bold),
            ),
            "Narrow, console HUD style. Fits more on a line.",
        ),
        LhFont("pixelify", "Pixelify Sans", variable(R.font.pixelifysans), "Pixel art, for a retro look."),
    )

    fun byId(id: String?): LhFont? = all.firstOrNull { it.id == id }

    /** The font to draw with: the user's choice, else the theme's, else the system font. */
    fun resolve(setting: String, theme: LhTheme): LhFont =
        (if (setting == THEME) byId(theme.font) else byId(setting)) ?: all.first()
}
