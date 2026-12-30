package io.cttech.lighthouse.metadata

import io.cttech.lighthouse.covers.LookupFailed
import io.cttech.lighthouse.covers.httpGetOrFail
import io.cttech.lighthouse.library.TitleCleaner
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Game info for things the libretro database doesn't cover: Android games (ports and recomps of PC games),
 * games streamed with Moonlight, and DroidDeck / GameNative games. Uses the Steam store's public search and app
 * details (no key, no account). [get] is the HTTP call (swapped in tests): null for "no such page", [LookupFailed] when
 * there was no answer.
 */
class SteamStore(private val get: (url: String) -> ByteArray? = { httpGetOrFail(it) }) {
    data class Hit(val appId: Int, val name: String)

    /** Steam's best match for a title, if its name really is that game (not its soundtrack, DLC or a namesake). */
    fun findAppId(title: String): Int? {
        val term = searchTerm(title).takeIf { it.isNotBlank() } ?: return null
        val hits = search(term)
        return pick(term, hits)?.appId
    }

    fun search(term: String): List<Hit> {
        val body = get("$BASE/api/storesearch/?term=${URLEncoder.encode(term, "UTF-8")}&cc=us&l=english") ?: return emptyList()
        val json = answer(body)
        return runCatching {
            val items = json.optJSONArray("items") ?: return emptyList()
            List(items.length()) { items.optJSONObject(it) }.filterNotNull()
                .filter { it.optString("type") == "app" }
                .mapNotNull { o -> o.optInt("id", -1).takeIf { it > 0 }?.let { Hit(it, o.optString("name")) } }
        }.getOrDefault(emptyList())
    }

    /** The store page's facts for [appId]; null when Steam has no such (public) app. */
    fun details(appId: Int): GameInfo? {
        val body = get("$BASE/api/appdetails?appids=$appId&cc=us&l=english") ?: return null
        answer(body)
        return runCatching { parseDetails(String(body), appId) }.getOrNull()
    }

    /** The store page's screenshots, as image URLs. */
    fun screenshots(appId: Int): List<String> {
        val body = get("$BASE/api/appdetails?appids=$appId&filters=screenshots") ?: return emptyList()
        // "data" is an empty list instead of an object when the page has none.
        val shots = answer(body).optJSONObject(appId.toString())?.optJSONObject("data")?.optJSONArray("screenshots") ?: return emptyList()
        return List(shots.length()) { shots.optJSONObject(it)?.optString("path_full").orEmpty() }.filter { it.startsWith("https://") }
    }

    /** Not JSON at all (a sign-in page on hotel Wi-Fi, "null" when Steam has had enough): that's no answer. */
    private fun answer(body: ByteArray): JSONObject =
        runCatching { JSONObject(String(body)) }.getOrElse { throw LookupFailed("Steam sent something that isn't an answer") }

    companion object {
        private const val BASE = "https://store.steampowered.com"
        // Words Android ports add to a game's name: "Silksong Recomp", "Celeste (Android Port)".
        private val PORT_WORDS = Regex("""\b(recomp(iled|ilation)?|android|port|apk|edition for android)\b""", RegexOption.IGNORE_CASE)
        private val NOT_A_GAME = Regex("""\b(soundtrack|ost|artbook|art book|dlc|demo|season pass|playtest|dedicated server|wallpapers?)\b""", RegexOption.IGNORE_CASE)

        internal fun searchTerm(title: String): String =
            TitleCleaner.clean("$title.x").replace(PORT_WORDS, " ").replace(Regex("""[\s:\-–]+$"""), "").replace(Regex("""\s+"""), " ").trim()

        /** Words that make a mobile release a different game from the PC one ("Call of Duty: Mobile", "PUBG Mobile"). */
        private val MOBILE_GAME = setOf("mobile", "lite", "go", "pocket", "mini")

        /**
         * The hit that is this game: the same name; Steam's name with a series name in front ("Hollow Knight:
         * Silksong" for "Silksong"); or the app's name with an edition after Steam's ("Dead Cells: Netflix Edition").
         * Never a longer Steam name that merely starts like it ("Minecraft Dungeons" for "Minecraft"), and never a
         * soundtrack, DLC or demo.
         */
        internal fun pick(term: String, hits: List<Hit>): Hit? {
            val want = TitleCleaner.sortKey(term)
            if (want.length < 3) return null
            val games = hits.filterNot { NOT_A_GAME.containsMatchIn(it.name) }
            games.firstOrNull { TitleCleaner.sortKey(it.name) == want }?.let { return it }
            return games.firstOrNull { h ->
                val name = TitleCleaner.sortKey(h.name)
                when {
                    name.length > want.length -> want.length >= 5 && name.endsWith(" $want")
                    else -> name.length >= 5 && want.startsWith("$name ") &&
                        want.removePrefix("$name ").split(' ').none { it in MOBILE_GAME }
                }
            }
        }

        internal fun parseDetails(json: String, appId: Int): GameInfo? {
            val entry = JSONObject(json).optJSONObject(appId.toString()) ?: return null
            if (!entry.optBoolean("success")) return null
            val d = entry.optJSONObject("data") ?: return null
            fun names(key: String) = d.optJSONArray(key)?.let { a -> List(a.length()) { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
            fun descriptions(key: String) = d.optJSONArray(key)?.let { a -> List(a.length()) { a.optJSONObject(it)?.optString("description").orEmpty() }.filter { it.isNotBlank() } }.orEmpty()
            val date = d.optJSONObject("release_date")?.optString("date").orEmpty()
            val released = parseDate(date)
            val categories = descriptions("categories")
            val multi = categories.any { it.contains("Multi-player") || it.contains("Co-op") || it.contains("PvP") }
            return GameInfo(
                name = d.optString("name").ifBlank { return null },
                serial = "steam:$appId",
                genre = descriptions("genres").filterNot { it == "Free To Play" || it == "Early Access" }.take(3).joinToString(" / ").ifEmpty { null },
                year = released?.year ?: Regex("""\b(19|20)\d{2}\b""").find(date)?.value?.toInt(),
                month = released?.monthValue,
                developer = names("developers").take(2).joinToString(", ").ifEmpty { null },
                publisher = names("publishers").take(2).joinToString(", ").ifEmpty { null },
                players = if (!multi && categories.contains("Single-player")) 1 else null,
                description = d.optString("short_description").let(::plain).ifEmpty { null },
                source = GameInfo.SOURCE_STEAM,
            )
        }

        private fun parseDate(s: String): LocalDate? = listOf("MMM d, yyyy", "d MMM, yyyy", "MMMM d, yyyy").firstNotNullOfOrNull { p ->
            runCatching { LocalDate.parse(s.trim(), DateTimeFormatter.ofPattern(p, Locale.ENGLISH)) }.getOrNull()
        }

        /** Steam's short descriptions are plain text but can carry HTML entities or the odd tag. */
        private fun plain(s: String) = s.replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()
    }
}
