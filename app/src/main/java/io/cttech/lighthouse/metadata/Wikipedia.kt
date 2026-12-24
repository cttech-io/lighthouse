package io.cttech.lighthouse.metadata

import io.cttech.lighthouse.covers.LookupFailed
import io.cttech.lighthouse.covers.httpGetOrFail
import io.cttech.lighthouse.library.TitleCleaner
import org.json.JSONObject
import java.net.URLEncoder

/**
 * The fallback for games the libretro database and Steam don't know (GTA San Andreas and Kingdom Hearts II have
 * no details in libretro's PS2 set; Genshin Impact isn't on Steam). English Wikipedia finds the game's article
 * (its first paragraph is the description, CC BY-SA 4.0), and Wikidata (CC0) gives the genre, release date on
 * the game's platform, developer, publisher, series and single/multiplayer. No key or account.
 * Only an article Wikidata says is a video game, whose title is the game's name, is used.
 */
class Wikipedia(private val get: (url: String) -> ByteArray? = { httpGetOrFail(it) }) {

    /** Null when nothing matched; [LookupFailed] when Wikipedia didn't answer, so it's worth asking again. */
    fun find(title: String, platformId: String): GameInfo? = runCatching {
        val exactTitle = title.trim()
        // "Gran Turismo (2009 video game)": the article's own title, as typed in Search by name. Used as it is (if
        // Wikipedia says it's a video game), and compared without its "(…)" when searching.
        val want = exactTitle.replace(DISAMBIGUATION, "").trim()
        if (TitleCleaner.sortKey(want).length < 2) return null
        if (exactTitle != want) article(exactTitle)?.let { return build(it, PLATFORMS[platformId]) }
        val hits = search("$want video game").let { found ->
            // Japanese long vowels are spelled three ways (Ōkami, Okami, Ookami): when nothing matches, search the short spelling too.
            val short = foldLongVowels(want)
            if (short != want && found.none { sameGame(want, it) }) found + search("$short video game") else found
        }
        // "Mario Kart 8 Deluxe" and "… Remastered" usually live in the original game's article.
        val base = want.replace(EDITION, "").trim()
        var candidates = hits.filter { sameGame(want, it) }
        if (candidates.isEmpty() && base != want && TitleCleaner.sortKey(base).length >= 3) {
            candidates = (hits + search("$base video game")).distinct().filter { sameGame(base, it) }
        }
        // A plain title first, then "(video game)", then the rest ("(2018 video game)" is often a remake).
        candidates = candidates.sortedBy { if (!it.endsWith(")")) 0 else if (it.endsWith("(video game)")) 1 else 2 }
        val platformQid = PLATFORMS[platformId]
        fun pick(pages: List<String>): Article? {
            var fallback: Article? = null
            for (page in pages.take(5)) {
                val a = article(page) ?: continue
                // Wikidata lists the game's platforms: an article for another platform's version is only a fallback.
                val platforms = ids(a.claims, "P400")
                if (platformQid == null || platforms.isEmpty() || platformQid in platforms) return a
                if (fallback == null) fallback = a
            }
            return fallback
        }
        // Games released as a pair share an article ("Pokémon FireRed and LeafGreen"), which Wikipedia redirects each name to.
        build(pick(candidates) ?: pick(redirects(want)) ?: return null, platformQid)
    }.getOrElse { if (it is LookupFailed) throw it else null }

    private fun build(found: Article, platformQid: String?): GameInfo? = runCatching {
        val (page, qid, summary, claims) = found
        val genres = ids(claims, "P136").take(3)
        val developers = ids(claims, "P178").take(2)
        val publishers = ids(claims, "P123").take(2)
        val series = ids(claims, "P179").take(1)
        val labels = labels((genres + developers + publishers + series).distinct())
        fun named(list: List<String>) = list.mapNotNull { labels[it] }.joinToString(", ").ifEmpty { null }
        val modes = ids(claims, "P404")
        val date = releaseDate(claims, platformQid)
        GameInfo(
            name = page,
            serial = "wikidata:$qid",
            genre = genres.mapNotNull { labels[it]?.replaceFirstChar(Char::uppercase) }.joinToString(" / ").ifEmpty { null },
            year = date?.first,
            month = date?.second,
            developer = named(developers),
            publisher = named(publishers),
            players = if (SINGLE in modes && modes.none { it in MULTI }) 1 else null,
            franchise = named(series),
            description = summary.optString("extract").trim().ifEmpty { null },
            source = GameInfo.SOURCE_WIKIPEDIA,
        ).takeIf { it.hasDetails }
    }.getOrElse { if (it is LookupFailed) throw it else null }

    private data class Article(val page: String, val qid: String, val summary: JSONObject, val claims: JSONObject)

    /** The article's summary and Wikidata claims, if Wikidata says it's a video game. */
    private fun article(page: String): Article? {
        val summary = json(REST + "page/summary/" + enc(page.replace(' ', '_'))) ?: return null
        val qid = summary.optString("wikibase_item").takeIf { it.startsWith("Q") } ?: return null
        val claims = json("$WIKIDATA?action=wbgetentities&ids=$qid&props=claims&format=json")
            ?.optJSONObject("entities")?.optJSONObject(qid)?.optJSONObject("claims") ?: return null
        return Article(page, qid, summary, claims).takeIf { ids(claims, "P31").any { it in GAME_TYPES } }
    }

    private fun search(term: String): List<String> {
        val o = json("$API?action=query&list=search&format=json&srlimit=6&srprop=&srsearch=${enc(term)}") ?: return emptyList()
        val a = o.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        return List(a.length()) { a.optJSONObject(it)?.optString("title").orEmpty() }.filter { it.isNotEmpty() }
    }

    /** The articles Wikipedia itself opens for this name, as its editors set up, in the usual spellings. */
    private fun redirects(name: String): List<String> {
        val plain = name.replace(":", "")
        val names = listOf(name, plain, plain.replace(VERSION, "")).flatMap { listOf(it, it.replace(POKEMON, "Pokémon")) }
            .map { it.replace(SPACES, " ").trim() }.filter { it.isNotEmpty() && '|' !in it }.distinct()
        val q = json("$API?action=query&redirects=1&format=json&titles=${enc(names.joinToString("|"))}")?.optJSONObject("query") ?: return emptyList()
        val to = listOf("normalized", "redirects").flatMap { list ->
            val a = q.optJSONArray(list)
            List(a?.length() ?: 0) { a!!.optJSONObject(it) }.filterNotNull().map { it.optString("from") to it.optString("to") }
        }.toMap()
        val pages = q.optJSONObject("pages") ?: return emptyList()
        val exist = pages.keys().asSequence().mapNotNull { pages.optJSONObject(it) }.filterNot { it.has("missing") || it.has("invalid") }.map { it.optString("title") }.toSet()
        return names.map { n -> generateSequence(n) { to[it] }.take(4).last() }.distinct().filter { it in exist }
    }

    private fun labels(ids: List<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val e = json("$WIKIDATA?action=wbgetentities&ids=${ids.joinToString("|")}&props=labels&languages=en|mul&format=json")
            ?.optJSONObject("entities") ?: return emptyMap()
        // Names (companies, series) are often only under "mul", the label for every language.
        return ids.mapNotNull { id ->
            val labels = e.optJSONObject(id)?.optJSONObject("labels")
            listOf("en", "mul").firstNotNullOfOrNull { lang -> labels?.optJSONObject(lang)?.optString("value")?.takeIf { it.isNotEmpty() } }?.let { id to it }
        }.toMap()
    }

    private fun json(url: String): JSONObject? = get(url)?.let { body ->
        runCatching { JSONObject(String(body)) }.getOrElse { throw LookupFailed("Wikipedia sent something that isn't an answer") }
    }

    companion object {
        private const val API = "https://en.wikipedia.org/w/api.php"
        private const val REST = "https://en.wikipedia.org/api/rest_v1/"
        private const val WIKIDATA = "https://www.wikidata.org/w/api.php"
        private const val VIDEO_GAME = "Q7889"
        // A video game, or an expansion (Wikidata files e.g. Monster Hunter Freedom Unite as one).
        // Also games released as a pair (Pokémon's, their remakes, others), compilations, ROM hacks and mods.
        private val GAME_TYPES = setOf(VIDEO_GAME, "Q209163", "Q116774927", "Q116774997", "Q116809654", "Q16070115", "Q64139617", "Q865493")
        private val VERSION = Regex("""\s+version\b""", RegexOption.IGNORE_CASE)
        private val POKEMON = Regex("""\bpokemon\b""", RegexOption.IGNORE_CASE)
        private val SPACES = Regex("""\s+""")
        private val EDITION = Regex("""[\s:\-–]*\b(deluxe|remastered|remaster|hd|definitive edition|complete edition|game of the year edition|goty edition|goty|director'?s cut|enhanced edition|special edition|anniversary edition)\s*$""", RegexOption.IGNORE_CASE)
        private const val SINGLE = "Q208850"
        private val MULTI = setOf("Q6895044", "Q1758804", "Q1135633") // multiplayer, co-op, split screen

        /**
         * Lighthouse platform -> its Wikidata item, to pick that platform's article and release date. Checked against
         * Wikidata's labels (Dec 2026): PSP and DS were once swapped, which preferred DS articles for PSP games.
         */
        private val PLATFORMS = mapOf(
            "ps1" to "Q10677", "ps2" to "Q10680", "ps3" to "Q10683", "psp" to "Q170325", "xbox360" to "Q48263",
            "gamecube" to "Q182172", "wii" to "Q8079", "switch" to "Q19610114", "nds" to "Q170323", "3ds" to "Q203597",
            "gba" to "Q188642", "gbc" to "Q203992", "n64" to "Q184839", "nes" to "Q172742", "snes" to "Q183259",
            "megadrive" to "Q10676", "mastersystem" to "Q209868", "gamegear" to "Q751719", "dreamcast" to "Q184198",
            "pcengine" to "Q1057377", "atari2600" to "Q206261", "android" to "Q94",
        )

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        /** "Grand Theft Auto: San Andreas" = "Grand Theft Auto: San Andreas"; "Ōkami" = "Okami"; "Pokémon Emerald" = "Pokemon: Emerald Version". */
        private val DISAMBIGUATION = Regex("""\s*\([^)]*\)\s*$""")

        internal fun sameGame(want: String, page: String): Boolean {
            val name = page.replace(DISAMBIGUATION, "") // "Kingdom Hearts (video game)"
            val a = TitleCleaner.sortKey(want.replace(DISAMBIGUATION, ""))
            val b = TitleCleaner.sortKey(name)
            return a == b || GameInfoIndex.looseKey(a) == GameInfoIndex.looseKey(b) ||
                GameInfoIndex.looseKey(foldLongVowels(a)) == GameInfoIndex.looseKey(foldLongVowels(b))
        }

        /** "Ookami" / "Ōkami" (once accents are stripped) / "Okami" -> "okami"; also "ou" -> "o", "uu" -> "u". */
        internal fun foldLongVowels(s: String): String =
            s.replace(Regex("(?i)oo|ou"), "o").replace(Regex("(?i)uu"), "u")

        internal fun ids(claims: JSONObject, property: String): List<String> {
            val a = claims.optJSONArray(property) ?: return emptyList()
            return List(a.length()) { a.optJSONObject(it)?.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optJSONObject("value")?.optString("id").orEmpty() }
                .filter { it.isNotEmpty() }
        }

        /** (year, month) of the release on [platformQid] if Wikidata says, else the earliest release. */
        internal fun releaseDate(claims: JSONObject, platformQid: String?): Pair<Int, Int?>? {
            val a = claims.optJSONArray("P577") ?: return null
            val dates = List(a.length()) { a.optJSONObject(it) }.filterNotNull().mapNotNull { c ->
                val v = c.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optJSONObject("value") ?: return@mapNotNull null
                val m = Regex("""^[+]?(\d{4})-(\d{2})""").find(v.optString("time")) ?: return@mapNotNull null
                val precision = v.optInt("precision", 11) // 9 = year only
                val platforms = c.optJSONObject("qualifiers")?.optJSONArray("P400")?.let { q ->
                    List(q.length()) { q.optJSONObject(it)?.optJSONObject("datavalue")?.optJSONObject("value")?.optString("id").orEmpty() }
                }.orEmpty()
                Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt().takeIf { precision >= 10 && it in 1..12 }, platforms)
            }
            val pick = dates.filter { platformQid != null && platformQid in it.third }.minByOrNull { it.first * 100 + (it.second ?: 0) }
                ?: dates.minByOrNull { it.first * 100 + (it.second ?: 0) } ?: return null
            return pick.first to pick.second
        }
    }
}
