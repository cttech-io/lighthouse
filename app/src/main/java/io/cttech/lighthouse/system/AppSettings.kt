package io.cttech.lighthouse.system

import android.content.Context
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import io.cttech.lighthouse.model.COLLECTION_SECTION_PREFIX
import io.cttech.lighthouse.model.ArtStyle
import io.cttech.lighthouse.model.HomeLayout
import io.cttech.lighthouse.model.HomePageLayout
import org.json.JSONObject

enum class HapticStrength { Off, Light, Normal, Strong }

/** What the Home button does while Lighthouse is already showing. */
enum class HomeButtonAction { TopLeft, LastPosition }

/** Games that arrive without local artwork: ask before going online, fetch on its own, or leave them. */
enum class CoverAutoMode { Ask, Always, Never }

/** Backgrounds, logos and screenshots: [Ask] until Showcase is first used, then as the user said. */
enum class ArtMode { Ask, Always, Never }

/** Game info for the details page: fetched only from its button, or automatically for the whole library. */
enum class GameInfoMode { OnRequest, Automatic }

/** Where the Wi-Fi network name comes from: Android's location route, root, either, or never shown. */
enum class WifiNameSource { Auto, Location, Root, Off }

enum class CardSize { Small, Medium, Large }

/** Interface text size (Settings → Appearance), times Android's own. */
enum class TextSize(val label: String, val scale: Float) { Normal("Normal", 1f), Large("Large", 1.15f), Larger("Larger", 1.3f), Largest("Largest", 1.5f) }

/** HOME dashboard sections, default order. The first visible one gets the large covers. */
val HOME_SECTIONS = listOf("favourites", "continue", "recent", "streaming", "moonlight", "platforms")

/**
 * A saved section order brought up to date: unknown ids are dropped, and a section added in an update goes after
 * its default neighbour rather than at the end of the saved order.
 */
internal fun mergeHomeSectionOrder(saved: List<String>): List<String> =
    // Collections are kept as saved; [withCollections] drops deleted ones once the database is read.
    HOME_SECTIONS.filter { it !in saved }.fold(saved.filter { it in HOME_SECTIONS || it.startsWith(COLLECTION_SECTION_PREFIX) }) { order, id ->
        val before = HOME_SECTIONS.subList(0, HOME_SECTIONS.indexOf(id)).lastOrNull { it in order }
        order.toMutableList().apply { add(if (before == null) 0 else indexOf(before) + 1, id) }
    }

/**
 * The section order with the user's collections in it: deleted ones leave, and a new one goes after the last
 * collection already placed (or after Favourites, for the first), so it shows up near the top, not under Platforms.
 */
internal fun withCollections(order: List<String>, collectionSections: List<String>): List<String> {
    val result = order.filter { !it.startsWith(COLLECTION_SECTION_PREFIX) || it in collectionSections }.toMutableList()
    for (id in collectionSections.filter { it !in result }) {
        val anchor = result.indexOfLast { it.startsWith(COLLECTION_SECTION_PREFIX) }.takeIf { it >= 0 } ?: result.indexOf("favourites")
        result.add(anchor + 1, id) // no Favourites in the order (never happens) puts it first
    }
    return result
}

/**
 * Small user preferences. Backed by SharedPreferences; exposed as Compose state so the UI reacts instantly,
 * and as [changes] (bumped on every library-affecting write) so view models can rebuild their state.
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("lighthouse_settings", Context.MODE_PRIVATE)

    /**
     * Installed before 0.3.1, when the defaults were the Lighthouse theme, the theme's font and Carousel. Those
     * keep their look after updating even if they never chose one; new installs start on Aurora, Exo 2 and List.
     */
    private val olderInstall = prefs.contains(KEY_SETUP_DONE) || prefs.contains(KEY_SETUP_STEP)

    init {
        // Saved straight away: after setup has run, this install counts as an older one, so unsaved defaults would flip back.
        if (!olderInstall) prefs.edit().apply {
            if (!prefs.contains(KEY_THEME)) putString(KEY_THEME, "aurora")
            if (!prefs.contains(KEY_FONT)) putString(KEY_FONT, "exo2")
            if (!prefs.contains(KEY_LAYOUT)) putString(KEY_LAYOUT, HomeLayout.ListDetails.name)
            if (!prefs.contains(KEY_HOME_LAYOUT)) putString(KEY_HOME_LAYOUT, HomePageLayout.Showcase.name)
        }.apply()
    }

    private val _changes = MutableStateFlow(0)
    /** Bumped when tab order/visibility/labels, emulator choices or "counts as game" overrides change. */
    val changes: StateFlow<Int> = _changes
    private fun changed() { _changes.value++ }

    // --- Controls ---------------------------------------------------------------------------------

    var haptics by mutableStateOf(
        prefs.getString(KEY_HAPTIC_STRENGTH, null)?.let { runCatching { HapticStrength.valueOf(it) }.getOrNull() }
            ?: if (prefs.getBoolean(KEY_HAPTICS, true)) HapticStrength.Normal else HapticStrength.Off,
    )
        private set

    val hapticsEnabled: Boolean get() = haptics != HapticStrength.Off

    fun updateHaptics(strength: HapticStrength) {
        prefs.edit().apply {
            putString(KEY_HAPTIC_STRENGTH, strength.name)
            if (strength == HapticStrength.Off && hapticsEnabled) putString(KEY_HAPTIC_LAST, haptics.name)
        }.apply()
        haptics = strength
    }

    /** Off, or back on at the strength it had before. */
    fun toggleHaptics() = updateHaptics(
        if (hapticsEnabled) HapticStrength.Off
        else HapticStrength.entries.firstOrNull { it != HapticStrength.Off && it.name == prefs.getString(KEY_HAPTIC_LAST, null) } ?: HapticStrength.Normal,
    )

    /** Nintendo-style layout: the right face button confirms. Swaps A and B for the whole app. */
    var swapAB by mutableStateOf(prefs.getBoolean(KEY_SWAP_AB, false))
        private set

    fun updateSwapAB(on: Boolean) {
        swapAB = on
        prefs.edit().putBoolean(KEY_SWAP_AB, on).apply()
    }

    /** Labels for the on-screen button hints (Settings → Controls); Auto follows the controller in use. */
    var glyphStyle by mutableStateOf(enumPref(KEY_GLYPH_STYLE, GlyphStyle.Auto))
        private set

    fun updateGlyphStyle(style: GlyphStyle) {
        glyphStyle = style
        prefs.edit().putString(KEY_GLYPH_STYLE, style.name).apply()
    }

    /** The glyphs to draw right now: the chosen style, or the detected controller's. */
    val glyphs: GlyphStyle get() = if (glyphStyle == GlyphStyle.Auto) ButtonGlyphs.detected else glyphStyle

    var homeButton by mutableStateOf(enumPref(KEY_HOME_BUTTON, HomeButtonAction.TopLeft))
        private set

    fun updateHomeButton(action: HomeButtonAction) {
        homeButton = action
        prefs.edit().putString(KEY_HOME_BUTTON, action.name).apply()
    }

    // --- System -----------------------------------------------------------------------------------

    /** Use root for extras when available. Off = behave exactly like a non-rooted device. */
    var rootExtrasEnabled by mutableStateOf(prefs.getBoolean(KEY_ROOT, true))
        private set

    fun setRootExtras(enabled: Boolean) {
        rootExtrasEnabled = enabled
        Root.enabled = enabled
        prefs.edit().putBoolean(KEY_ROOT, enabled).apply()
    }

    /** First-run setup finished (or skipped). Settings → System can run it again. */
    var setupDone by mutableStateOf(prefs.getBoolean(KEY_SETUP_DONE, false))
        private set

    fun updateSetupDone(done: Boolean) {
        setupDone = done
        prefs.edit().putBoolean(KEY_SETUP_DONE, done).apply()
    }

    /**
     * Setup step to come back to. Setup can restart Lighthouse (becoming the Home app does), and the activity keeps
     * no saved state, so the step is stored; back to 0 when setup ends.
     */
    var setupStep: Int
        get() = prefs.getInt(KEY_SETUP_STEP, 0)
        // Written at once: a restore restarts Lighthouse straight after setting it.
        set(value) { prefs.edit().putInt(KEY_SETUP_STEP, value).commit() }

    var wifiNameSource by mutableStateOf(enumPref(KEY_WIFI_NAME, WifiNameSource.Auto))
        private set

    fun updateWifiNameSource(source: WifiNameSource) {
        wifiNameSource = source
        prefs.edit().putString(KEY_WIFI_NAME, source.name).apply()
    }

    /** Tailscale exit node offered in Quick Settings, by its name in Tailscale. Empty = none offered. */
    var tailscaleExitNode by mutableStateOf(prefs.getString(KEY_TS_EXIT_NODE, "").orEmpty())
        private set

    fun updateTailscaleExitNode(name: String) {
        tailscaleExitNode = name
        prefs.edit().putString(KEY_TS_EXIT_NODE, tailscaleExitNode).apply()
    }

    /** While using the exit node, still reach devices on the local network (Tailscale's "Allow LAN access"). */
    var tailscaleExitNodeLan by mutableStateOf(prefs.getBoolean(KEY_TS_EXIT_LAN, true))
        private set

    fun updateTailscaleExitNodeLan(on: Boolean) {
        tailscaleExitNodeLan = on
        prefs.edit().putBoolean(KEY_TS_EXIT_LAN, on).apply()
    }

    // --- Covers -----------------------------------------------------------------------------------

    /** The user's own SteamGridDB API key (cover art). Empty = SteamGridDB not used. */
    var steamGridDbKey by mutableStateOf(prefs.getString(KEY_SGDB, "").orEmpty())
        private set

    fun updateSteamGridDbKey(key: String) {
        steamGridDbKey = key
        prefs.edit().putString(KEY_SGDB, key).apply()
    }

    var coverAuto by mutableStateOf(enumPref(KEY_COVER_AUTO, CoverAutoMode.Ask))
        private set

    fun updateCoverAuto(mode: CoverAutoMode) {
        coverAuto = mode
        prefs.edit().putString(KEY_COVER_AUTO, mode.name).apply()
    }

    var artMode by mutableStateOf(enumPref(KEY_ART, ArtMode.Ask))
        private set

    fun updateArtMode(mode: ArtMode) {
        artMode = mode
        prefs.edit().putString(KEY_ART, mode.name).apply()
    }

    var gameInfoMode by mutableStateOf(enumPref(KEY_GAME_INFO, GameInfoMode.OnRequest))
        private set

    fun updateGameInfoMode(mode: GameInfoMode) {
        gameInfoMode = mode
        prefs.edit().putString(KEY_GAME_INFO, mode.name).apply()
    }

    /** Whether installed Android apps are offered online covers too. Off by default: apps have their icons. */
    var coverForApps by mutableStateOf(prefs.getBoolean(KEY_COVER_APPS, false))
        private set

    fun updateCoverForApps(on: Boolean) {
        coverForApps = on
        prefs.edit().putBoolean(KEY_COVER_APPS, on).apply()
    }

    /** Games already offered (or tried) for an online cover, so nobody is asked twice about the same game. */
    fun coverOffered(): Set<String> = prefs.getStringSet(KEY_COVER_OFFERED, emptySet()).orEmpty()

    /** Records [keys] as offered. Only keys in [inLibrary] are kept, so deleted games don't pile up in the preferences. */
    fun markCoverOffered(keys: Collection<String>, inLibrary: Set<String>) {
        if (keys.isEmpty()) return
        prefs.edit().putStringSet(KEY_COVER_OFFERED, (coverOffered() + keys).filterTo(HashSet()) { it in inLibrary }).apply()
    }

    // --- Appearance -------------------------------------------------------------------------------

    /** Selected theme id ("lighthouse" = built-in look). */
    var themeId by mutableStateOf(prefs.getString(KEY_THEME, if (olderInstall) "lighthouse" else "aurora").orEmpty())
        private set

    fun updateTheme(id: String) {
        themeId = id
        prefs.edit().putString(KEY_THEME, id).apply()
    }

    /** Interface font: an [io.cttech.lighthouse.theme.LhFonts] id, or "theme" to use the theme's own (the default). */
    var fontId by mutableStateOf(prefs.getString(KEY_FONT, if (olderInstall) io.cttech.lighthouse.theme.LhFonts.THEME else "exo2").orEmpty())
        private set

    fun updateFont(id: String) {
        fontId = id
        prefs.edit().putString(KEY_FONT, id).apply()
    }

    /** The user's own wallpaper: a file name in [io.cttech.lighthouse.theme.Wallpapers.dir], or "" for the theme's backgrounds. */
    var wallpaperFile by mutableStateOf(prefs.getString(KEY_WALLPAPER, "").orEmpty())
        private set

    fun updateWallpaperFile(name: String?) {
        wallpaperFile = name.orEmpty()
        prefs.edit().putString(KEY_WALLPAPER, wallpaperFile).apply()
    }

    var wallpaperScope by mutableStateOf(enumPref(KEY_WALLPAPER_SCOPE, io.cttech.lighthouse.theme.WallpaperScope.Everywhere))
        private set

    fun updateWallpaperScope(scope: io.cttech.lighthouse.theme.WallpaperScope) {
        wallpaperScope = scope
        prefs.edit().putString(KEY_WALLPAPER_SCOPE, scope.name).apply()
    }

    /** Black over the backgrounds, 0..0.9; negative: the theme's own scrim. */
    var backgroundDim by mutableStateOf(prefs.getFloat(KEY_DIM, -1f))
        private set

    fun updateBackgroundDim(dim: Float?) {
        backgroundDim = dim ?: -1f
        prefs.edit().putFloat(KEY_DIM, backgroundDim).apply()
    }

    /** Accent colour as ARGB; 0: the theme's own. */
    var accentArgb by mutableStateOf(prefs.getInt(KEY_ACCENT, 0))
        private set

    fun updateAccent(argb: Int?) {
        accentArgb = argb ?: 0
        prefs.edit().putInt(KEY_ACCENT, accentArgb).apply()
    }

    /** The touches as applied to a theme; [wallpaperDir] is where [wallpaperFile] lives. */
    fun themeCustom(wallpaperDir: java.io.File) = io.cttech.lighthouse.theme.ThemeCustom(
        wallpaper = wallpaperFile.takeIf { it.isNotEmpty() }?.let { java.io.File(wallpaperDir, it).absolutePath },
        scope = wallpaperScope,
        dim = backgroundDim.takeIf { it >= 0f },
        accent = accentArgb.takeIf { it != 0 }?.let { androidx.compose.ui.graphics.Color(it) },
    )

    /** All the user's touches back to the theme's own (the wallpaper file itself is deleted by the caller). */
    fun resetThemeCustom() {
        updateWallpaperFile(null)
        updateWallpaperScope(io.cttech.lighthouse.theme.WallpaperScope.Everywhere)
        updateBackgroundDim(null)
        updateAccent(null)
    }

    var textSize by mutableStateOf(enumPref(KEY_TEXT_SIZE, TextSize.Normal))
        private set

    fun updateTextSize(size: TextSize) {
        textSize = size
        prefs.edit().putString(KEY_TEXT_SIZE, size.name).apply()
    }

    var cardSize by mutableStateOf(enumPref(KEY_CARD_SIZE, CardSize.Medium))
        private set

    fun updateCardSize(size: CardSize) {
        cardSize = size
        prefs.edit().putString(KEY_CARD_SIZE, size.name).apply()
    }

    /** Carousel or grid on platform tabs. Y on a shelf switches it too, and the choice is kept. */
    var layout by mutableStateOf(enumPref(KEY_LAYOUT, if (olderInstall) HomeLayout.Carousel else HomeLayout.ListDetails))
        private set

    fun updateLayout(l: HomeLayout) {
        layout = l
        prefs.edit().putString(KEY_LAYOUT, l.name).apply()
    }

    /** How the HOME page looks. Installed before 0.6.0: as it was, until changed. */
    var homeLayout by mutableStateOf(enumPref(KEY_HOME_LAYOUT, if (olderInstall) HomePageLayout.Rows else HomePageLayout.Showcase))
        private set

    fun updateHomeLayout(l: HomePageLayout) {
        homeLayout = l
        prefs.edit().putString(KEY_HOME_LAYOUT, l.name).apply()
    }

    /** Game art in the layouts besides Showcase. */
    var artStyle by mutableStateOf(enumPref(KEY_ART_STYLE, ArtStyle.Off))
        private set

    fun updateArtStyle(s: ArtStyle) {
        artStyle = s
        prefs.edit().putString(KEY_ART_STYLE, s.name).apply()
    }

    /** The stats line at the top of HOME (games, apps, free space, last scan). Off by default. */
    var showHomeStats by mutableStateOf(prefs.getBoolean(KEY_HOME_STATS, false))
        private set

    fun updateShowHomeStats(show: Boolean) {
        showHomeStats = show
        prefs.edit().putBoolean(KEY_HOME_STATS, show).apply()
    }

    /** HOME dashboard sections in display order; ids not listed (new sections) follow in the default order. */
    var homeSectionOrder by mutableStateOf(
        mergeHomeSectionOrder(prefs.getString(KEY_HOME_ORDER, null)?.split(',')?.filter { it.isNotBlank() }.orEmpty()),
    )
        private set

    fun updateHomeSectionOrder(ids: List<String>) {
        homeSectionOrder = ids
        prefs.edit().putString(KEY_HOME_ORDER, ids.joinToString(",")).apply()
        changed()
    }

    var hiddenHomeSections by mutableStateOf(prefs.getStringSet(KEY_HOME_HIDDEN, emptySet()).orEmpty().toSet())
        private set

    fun setHomeSectionHidden(id: String, hidden: Boolean) {
        hiddenHomeSections = if (hidden) hiddenHomeSections + id else hiddenHomeSections - id
        prefs.edit().putStringSet(KEY_HOME_HIDDEN, hiddenHomeSections).apply()
        changed()
    }

    // --- Platforms (tabs) -------------------------------------------------------------------------

    /** Platform ids in the user's tab order; platforms not listed keep the catalogue order after these. */
    var tabOrder by mutableStateOf(prefs.getString(KEY_TAB_ORDER, "").orEmpty().split(',').filter { it.isNotBlank() })
        private set

    fun updateTabOrder(ids: List<String>) {
        tabOrder = ids
        prefs.edit().putString(KEY_TAB_ORDER, ids.joinToString(",")).apply()
        changed()
    }

    /** Profiles whose one-time "make sure the core is downloaded" notice has been shown (see LaunchResult.CoreUnchecked). */
    fun coreHintShown(profileId: String): Boolean = profileId in prefs.getStringSet(KEY_CORE_HINTS, emptySet()).orEmpty()

    fun markCoreHintShown(profileId: String) {
        val seen = prefs.getStringSet(KEY_CORE_HINTS, emptySet()).orEmpty()
        prefs.edit().putStringSet(KEY_CORE_HINTS, seen + profileId).apply()
    }

    var hiddenTabs by mutableStateOf(prefs.getStringSet(KEY_HIDDEN_TABS, emptySet()).orEmpty().toSet())
        private set

    fun setTabHidden(id: String, hidden: Boolean) {
        hiddenTabs = if (hidden) hiddenTabs + id else hiddenTabs - id
        prefs.edit().putStringSet(KEY_HIDDEN_TABS, hiddenTabs).apply()
        changed()
    }

    /** Custom tab names, e.g. "switch" -> "NS". */
    var tabLabels by mutableStateOf(readMap(KEY_TAB_LABELS))
        private set

    fun updateTabLabel(id: String, label: String?) {
        tabLabels = if (label.isNullOrBlank()) tabLabels - id else tabLabels + (id to label.trim())
        writeMap(KEY_TAB_LABELS, tabLabels)
        changed()
    }

    // --- Emulators --------------------------------------------------------------------------------

    /** Platform id -> launch profile id the user picked (when several emulators are installed). */
    var emulatorChoice by mutableStateOf(readMap(KEY_EMULATORS))
        private set

    fun updateEmulator(platformId: String, profileId: String?) {
        emulatorChoice = if (profileId == null) emulatorChoice - platformId else emulatorChoice + (platformId to profileId)
        writeMap(KEY_EMULATORS, emulatorChoice)
        changed()
    }

    /** Game key -> launch profile id, overriding [emulatorChoice] for that one game (picked in its options). */
    var gameEmulators by mutableStateOf(readMap(KEY_GAME_EMULATORS))
        private set

    fun updateGameEmulator(key: String, profileId: String?) {
        gameEmulators = if (profileId == null) gameEmulators - key else gameEmulators + (key to profileId)
        writeMap(KEY_GAME_EMULATORS, gameEmulators)
        changed()
    }

    /** Game key -> the name the user gave the game, shown instead of the one from its file. */
    var gameTitles = readMap(KEY_GAME_TITLES)
        private set

    /** What [game] should be called now, whether or not the library has caught up. */
    fun titleOf(game: io.cttech.lighthouse.model.Game): String = gameTitles[game.key] ?: game.lookupTitle

    /** Null or blank: back to the game's own name. */
    fun renameGame(key: String, title: String?) {
        val name = title?.replace('\n', ' ')?.trim()?.take(MAX_TITLE).orEmpty()
        gameTitles = if (name.isEmpty()) gameTitles - key else gameTitles + (key to name)
        writeMap(KEY_GAME_TITLES, gameTitles)
        changed()
    }

    /** Game key -> file name of the disc last played, for games with several and no playlist. */
    var lastDiscs = readMap(KEY_LAST_DISC)
        private set

    fun rememberDisc(key: String, fileName: String) {
        lastDiscs = lastDiscs + (key to fileName)
        writeMap(KEY_LAST_DISC, lastDiscs)
    }

    /** A game's file moved ([moves]: old key -> new key): its emulator and "counts as a game" choices go along. */
    fun moveGames(moves: Map<String, String>) {
        fun <V> Map<String, V>.moved(): Map<String, V>? =
            if (keys.none { it in moves }) null else filterKeys { it in moves }.mapKeys { moves.getValue(it.key) } + filterKeys { it !in moves }
        gameEmulators.moved()?.let { gameEmulators = it; writeMap(KEY_GAME_EMULATORS, it) }
        gameTitles.moved()?.let { gameTitles = it; writeMap(KEY_GAME_TITLES, it); changed() }
        lastDiscs.moved()?.let { lastDiscs = it; writeMap(KEY_LAST_DISC, it) }
        gameOverrides.moved()?.let { m -> gameOverrides = m; writeMap(KEY_GAME_OVERRIDES, m.mapValues { if (it.value) "1" else "0" }) }
    }

    // --- "Counts as a game" overrides ---------------------------------------------------------------

    /** Game key -> true/false, overriding the automatic guess for Continue playing. */
    var gameOverrides by mutableStateOf(readMap(KEY_GAME_OVERRIDES).mapValues { it.value == "1" })
        private set

    fun updateGameOverride(key: String, isGame: Boolean?) {
        gameOverrides = if (isGame == null) gameOverrides - key else gameOverrides + (key to isGame)
        writeMap(KEY_GAME_OVERRIDES, gameOverrides.mapValues { if (it.value) "1" else "0" })
        changed()
    }

    // --- Backup -----------------------------------------------------------------------------------

    /** A backup once a week (Settings → System), kept in Lighthouse/backups/. Off until chosen. */
    var autoBackup by mutableStateOf(prefs.getBoolean(KEY_AUTO_BACKUP, false))
        private set

    fun updateAutoBackup(on: Boolean) {
        autoBackup = on
        prefs.edit().putBoolean(KEY_AUTO_BACKUP, on).apply()
    }

    /** When the last backup (automatic or not) was saved; 0 = never. */
    var lastBackupAt by mutableStateOf(prefs.getLong(KEY_LAST_BACKUP, 0L))
        private set

    fun markBackedUp(at: Long) {
        lastBackupAt = at
        prefs.edit().putLong(KEY_LAST_BACKUP, at).apply()
    }

    /** A message to show once, the next time Lighthouse starts (what a restore did, said after its restart). */
    fun setStartMessage(message: String) {
        prefs.edit().putString(KEY_START_MESSAGE, message).commit()
    }

    /** The message from [setStartMessage], once: it's cleared as it's read. */
    fun takeStartMessage(): String? =
        prefs.getString(KEY_START_MESSAGE, null)?.also { prefs.edit().remove(KEY_START_MESSAGE).apply() }

    /** Every preference worth carrying to another device; not setup progress or per-device bookkeeping. */
    fun exportForBackup(): Map<String, Any> =
        prefs.all.filterKeys { it !in NOT_BACKED_UP }.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()

    /**
     * Replaces the backed-up preferences with [values] (what isn't in them goes back to its default). Settings that
     * name games are moved onto this device's games with [mapKey]. Written synchronously: Lighthouse restarts next.
     */
    fun importFromBackup(values: Map<String, Any>, mapKey: (String) -> String) {
        val edit = prefs.edit()
        prefs.all.keys.filter { it !in NOT_BACKED_UP }.forEach { edit.remove(it) }
        for ((k, v) in values) {
            if (k in NOT_BACKED_UP) continue
            // SharedPreferences throws when a value is read as another type, which would crash every start.
            if (!hasRightType(k, v)) { android.util.Log.w("LighthouseSettings", "backup has the wrong kind of value for $k"); continue }
            when (v) {
                is String -> edit.putString(k, if (k in GAME_KEYED) remapJsonKeys(v, mapKey) else v)
                is Boolean -> edit.putBoolean(k, v)
                is Int -> edit.putInt(k, v)
                is Long -> edit.putLong(k, v)
                is Float -> edit.putFloat(k, v)
                is Set<*> -> edit.putStringSet(k, v.map { it.toString() }.toSet())
            }
        }
        edit.commit()
    }

    private fun remapJsonKeys(json: String, mapKey: (String) -> String): String = runCatching {
        val o = JSONObject(json)
        JSONObject().apply { o.keys().forEach { put(mapKey(it), o.get(it)) } }.toString()
    }.getOrDefault(json)

    init { Root.enabled = rootExtrasEnabled }

    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E): E =
        prefs.getString(key, null)?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: default

    private fun readMap(key: String): Map<String, String> = runCatching {
        val o = JSONObject(prefs.getString(key, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    private fun writeMap(key: String, map: Map<String, String>) {
        prefs.edit().putString(key, JSONObject(map).toString()).apply()
    }

    private companion object {
        const val KEY_HAPTICS = "haptics_enabled" // pre-M6 on/off, read once for migration
        const val KEY_HAPTIC_STRENGTH = "haptic_strength"
        const val KEY_HAPTIC_LAST = "haptic_strength_last"
        const val KEY_SWAP_AB = "swap_ab"
        const val KEY_HOME_BUTTON = "home_button"
        const val KEY_GLYPH_STYLE = "glyph_style"
        const val KEY_ROOT = "root_extras_enabled"
        const val KEY_SETUP_DONE = "setup_done"
        const val KEY_SETUP_STEP = "setup_step"
        const val KEY_SGDB = "steamgriddb_api_key"
        const val KEY_COVER_AUTO = "cover_auto"
        const val KEY_ART = "game_art"
        const val KEY_GAME_INFO = "game_info_mode"
        const val KEY_COVER_OFFERED = "cover_offered"
        const val KEY_COVER_APPS = "cover_for_apps"
        const val KEY_THEME = "theme_id"
        const val KEY_FONT = "font_id"
        const val KEY_TAB_ORDER = "tab_order"
        const val KEY_HIDDEN_TABS = "hidden_tabs"
        const val KEY_CORE_HINTS = "core_hints_shown"
        const val KEY_TAB_LABELS = "tab_labels"
        const val KEY_EMULATORS = "emulator_choice"
        const val KEY_GAME_EMULATORS = "game_emulator_choice"
        const val KEY_GAME_TITLES = "game_titles"
        private const val MAX_TITLE = 120
        const val KEY_LAST_DISC = "last_disc"
        const val KEY_GAME_OVERRIDES = "game_overrides"
        const val KEY_WIFI_NAME = "wifi_name_source"
        const val KEY_TS_EXIT_NODE = "tailscale_exit_node"
        const val KEY_TS_EXIT_LAN = "tailscale_exit_node_lan"
        const val KEY_CARD_SIZE = "card_size"
        const val KEY_TEXT_SIZE = "text_size"
        const val KEY_WALLPAPER = "wallpaper_file"
        const val KEY_WALLPAPER_SCOPE = "wallpaper_scope"
        const val KEY_DIM = "background_dim"
        const val KEY_ACCENT = "accent_color"
        const val KEY_LAYOUT = "layout"
        const val KEY_HOME_LAYOUT = "home_layout"
        const val KEY_ART_STYLE = "art_style"
        const val KEY_HOME_ORDER = "home_section_order"
        const val KEY_HOME_HIDDEN = "home_sections_hidden"
        const val KEY_HOME_STATS = "home_stats"
        const val KEY_AUTO_BACKUP = "auto_backup"
        const val KEY_LAST_BACKUP = "last_backup_at"
        const val KEY_START_MESSAGE = "start_message"

        /** Kept out of backups: setup progress, one-time notices and offers, and when this device last backed up. */
        val NOT_BACKED_UP = setOf(KEY_SETUP_DONE, KEY_SETUP_STEP, KEY_CORE_HINTS, KEY_COVER_OFFERED, KEY_LAST_BACKUP, KEY_HAPTICS, KEY_START_MESSAGE)

        private val BOOLEANS = setOf(KEY_SWAP_AB, KEY_ROOT, KEY_TS_EXIT_LAN, KEY_COVER_APPS, KEY_HOME_STATS, KEY_AUTO_BACKUP)
        private val SETS = setOf(KEY_HIDDEN_TABS, KEY_HOME_HIDDEN)
        private val STRINGS = setOf(
            KEY_TEXT_SIZE,
            KEY_HAPTIC_STRENGTH, KEY_HAPTIC_LAST, KEY_HOME_BUTTON, KEY_GLYPH_STYLE, KEY_SGDB, KEY_COVER_AUTO, KEY_GAME_INFO, KEY_THEME, KEY_FONT, KEY_TAB_ORDER,
            KEY_TAB_LABELS, KEY_EMULATORS, KEY_GAME_EMULATORS, KEY_GAME_OVERRIDES, KEY_LAST_DISC, KEY_GAME_TITLES, KEY_WIFI_NAME, KEY_TS_EXIT_NODE, KEY_CARD_SIZE, KEY_WALLPAPER,
            KEY_WALLPAPER_SCOPE, KEY_LAYOUT, KEY_HOME_LAYOUT, KEY_HOME_ORDER, KEY_ART, KEY_ART_STYLE,
        )

        /** Settings this version doesn't know are let through: nothing reads them. */
        fun hasRightType(key: String, value: Any): Boolean = when (key) {
            in BOOLEANS -> value is Boolean
            in SETS -> value is Set<*>
            in STRINGS -> value is String
            KEY_DIM -> value is Float
            KEY_ACCENT -> value is Int
            else -> true
        }

        /** JSON maps keyed by game: moved onto the restoring device's games. */
        val GAME_KEYED = setOf(KEY_GAME_EMULATORS, KEY_GAME_OVERRIDES, KEY_LAST_DISC, KEY_GAME_TITLES)
    }
}

val LocalAppSettings = compositionLocalOf<AppSettings> { error("AppSettings not provided") }
