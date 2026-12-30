package io.cttech.lighthouse.covers

import android.util.Log
import io.cttech.lighthouse.library.TitleCleaner
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import io.cttech.lighthouse.library.romName
import io.cttech.lighthouse.system.readBounded

private const val TAG = "LighthouseCovers"
private const val UA = "Lighthouse/0.1 (+https://github.com/cttech-io/lighthouse)"

/** Tiny HTTP GET; null on any failure (covers are best-effort). */
internal fun httpGet(url: String, headers: Map<String, String> = emptyMap()): ByteArray? = runCatching {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8_000
    c.readTimeout = 15_000
    c.setRequestProperty("User-Agent", UA)
    headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
    try {
        if (c.responseCode != 200) null else c.inputStream.use { it.readBounded() }
    } finally {
        c.disconnect()
    }
}.onFailure { Log.w(TAG, "GET failed: ${url.substringBefore('?')}: ${it.message}") }.getOrNull()

/** A lookup got no answer (no connection, a timeout, a rate limit, a server error): try again later. Not "not found". */
class LookupFailed(message: String) : java.io.IOException(message)

/** Like [httpGet], but only a real "no such page" is null; anything else that isn't an answer throws [LookupFailed]. */
internal fun httpGetOrFail(url: String): ByteArray? {
    val short = url.substringBefore('?')
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8_000
    c.readTimeout = 15_000
    c.setRequestProperty("User-Agent", UA)
    try {
        return when (val code = c.responseCode) {
            200 -> c.inputStream.use { it.readBounded() }
            404, 410 -> null
            else -> throw LookupFailed("$short: HTTP $code")
        }
    } catch (e: LookupFailed) {
        throw e
    } catch (e: java.io.IOException) {
        throw LookupFailed("$short: ${e.message}")
    } finally {
        c.disconnect()
    }
}

/**
 * SteamGridDB 600×900 grids. Needs the user's own API key. [get] is the HTTP call (swapped in tests).
 * Every response goes through [data]: anything that isn't the expected JSON (a captive portal, a proxy page,
 * an API change) counts as "nothing found" rather than an exception, so it can never crash the app.
 */
class SteamGridDb(
    private val apiKey: String,
    private val get: (url: String, headers: Map<String, String>) -> ByteArray? = ::httpGet,
) {
    private val base = "https://www.steamgriddb.com/api/v2"
    private val auth = mapOf("Authorization" to "Bearer $apiKey")

    fun forSteamApp(appId: Int): ByteArray? = firstGrid("$base/grids/steam/$appId")

    data class SearchHit(val id: Int, val name: String, val year: Int?)
    data class Grid(val url: String, val thumb: String, val style: String)

    /** Game search for the cover picker. */
    fun search(term: String): List<SearchHit> =
        objects(data("$base/search/autocomplete/${enc(term)}")).mapNotNull { o ->
            val id = o.optInt("id", -1).takeIf { it > 0 } ?: return@mapNotNull null
            val name = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val year = o.optLong("release_date", 0).takeIf { it > 0 }?.let {
                java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneOffset.UTC).year
            }
            SearchHit(id, name, year)
        }

    /** All static 600×900 grids for a SteamGridDB game id (or a Steam app id), best-scored first. */
    fun grids(gameId: Int? = null, steamAppId: Int? = null): List<Grid> {
        val endpoint = when {
            steamAppId != null -> "$base/grids/steam/$steamAppId"
            gameId != null -> "$base/grids/game/$gameId"
            else -> return emptyList()
        }
        return objects(data("$endpoint$GRID_QUERY")).mapNotNull { o ->
            val url = o.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Grid(url, o.optString("thumb").ifBlank { url }, o.optString("style"))
        }
    }

    /** One cheap authenticated call; false for a wrong key or no network. */
    fun isValid(): Boolean =
        get("$base/search/autocomplete/zelda", auth)?.let { runCatching { JSONObject(String(it)).optBoolean("success") }.getOrNull() } == true

    /** Title search; only accepts a result whose name actually matches, to avoid wrong art (e.g. ROM hacks). */
    fun forTitle(title: String): ByteArray? = gameIdFor(title)?.let { firstGrid("$base/grids/game/$it") }

    /** SteamGridDB's id for the game with this name; see [forTitle]. */
    fun gameIdFor(title: String): Int? {
        val want = TitleCleaner.sortKey(title)
        for (r in objects(data("$base/search/autocomplete/${enc(title)}")).take(5)) {
            val id = r.optInt("id", -1).takeIf { it > 0 } ?: continue
            val name = TitleCleaner.sortKey(r.optString("name").replace(Regex("""\s*\((Program|Emulator)\)"""), ""))
            if (name.isEmpty()) continue
            if (name == want || name.startsWith(want) || want.startsWith(name) && name.length >= want.length * 0.7) {
                return id
            }
        }
        return null
    }

    /** Wide art to go behind things, best-scored first. */
    fun hero(gameId: Int? = null, steamAppId: Int? = null): ByteArray? = firstOf("heroes", gameId, steamAppId)

    /** The game's title as a transparent picture. */
    fun logo(gameId: Int? = null, steamAppId: Int? = null): ByteArray? = firstOf("logos", gameId, steamAppId)

    private fun firstOf(kind: String, gameId: Int?, steamAppId: Int?): ByteArray? = when {
        steamAppId != null -> first("$base/$kind/steam/$steamAppId$ART_QUERY")
        gameId != null -> first("$base/$kind/game/$gameId$ART_QUERY")
        else -> null
    }

    private fun firstGrid(endpoint: String): ByteArray? = first("$endpoint$GRID_QUERY")

    private fun first(url: String): ByteArray? =
        objects(data(url)).firstNotNullOfOrNull { o -> o.optString("url").takeIf { it.isNotBlank() } }
            ?.let { get(it, emptyMap()) }

    /** The response's "data" array; null when the request failed or the body isn't the expected JSON. */
    private fun data(url: String): JSONArray? =
        get(url, auth)?.let { body -> runCatching { JSONObject(String(body)).optJSONArray("data") }.getOrNull() }

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else List(array.length()) { array.optJSONObject(it) }.filterNotNull()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private companion object {
        const val GRID_QUERY = "?dimensions=600x900&types=static&nsfw=false&humor=false"
        const val ART_QUERY = "?types=static&nsfw=false&humor=false"
    }
}

/** libretro-thumbnails box art, matched by the original (No-Intro / Redump) file name. No key needed. */
object LibretroThumbnails {
    private val systems = mapOf(
        "gba" to listOf("Nintendo - Game Boy Advance"),
        "gbc" to listOf("Nintendo - Game Boy Color", "Nintendo - Game Boy"),
        "n64" to listOf("Nintendo - Nintendo 64"),
        "nds" to listOf("Nintendo - Nintendo DS"),
        "dreamcast" to listOf("Sega - Dreamcast"),
        "3ds" to listOf("Nintendo - Nintendo 3DS"),
        "gamecube" to listOf("Nintendo - GameCube"),
        "wii" to listOf("Nintendo - Wii"),
        "ps1" to listOf("Sony - PlayStation"),
        "ps2" to listOf("Sony - PlayStation 2"),
        "psp" to listOf("Sony - PlayStation Portable"),
        "ps3" to listOf("Sony - PlayStation 3"),
        "xbox360" to listOf("Microsoft - Xbox 360"),
        "nes" to listOf("Nintendo - Nintendo Entertainment System"),
        "snes" to listOf("Nintendo - Super Nintendo Entertainment System"),
        "megadrive" to listOf("Sega - Mega Drive - Genesis"),
        "mastersystem" to listOf("Sega - Master System - Mark III"),
        "gamegear" to listOf("Sega - Game Gear"),
        "pcengine" to listOf("NEC - PC Engine - TurboGrafx 16"),
        "atari2600" to listOf("Atari - 2600"),
    )
    private val unsafe = Regex("""[&*/:`<>?\\|"]""")

    /** Folders of a system's images: box art (the covers), the title as a picture, the game running, its title screen. */
    private const val BOXARTS = "Named_Boxarts"
    const val LOGOS = "Named_Logos"
    const val SNAPS = "Named_Snaps"
    const val TITLES = "Named_Titles"

    fun supports(platformId: String) = platformId in systems

    /**
     * An image from another [folder] than box art, for this ROM. Looked up in the folder's list, so a game without one
     * costs nothing; without the list (GitHub allows 60 an hour) under the file's own name. [get] throws when there's no answer.
     */
    fun image(platformId: String, romPath: String, folder: String, get: (String) -> ByteArray?): ByteArray? {
        val base = File(romPath).romName
        return systems[platformId].orEmpty().firstNotNullOfOrNull { system ->
            val names = names(system, folder)
            if (names.isNotEmpty()) names[titleKey(base)]?.let { bestMatch(base, it) }?.let { fetchImage(rawUrl(system, pathEnc(it), folder), get = get)?.second }
            else fileNames(base).firstNotNullOfOrNull { fetchImage(rawUrl(system, it, folder), get = get)?.second }
        }
    }

    fun forRom(platformId: String, romPath: String): ByteArray? = find(platformId, romPath)?.second

    /** The URL of the box art that exists for this ROM (shown in the cover picker), or null. */
    fun urlForRom(platformId: String, romPath: String): String? = find(platformId, romPath)?.first

    private fun find(platformId: String, romPath: String): Pair<String, ByteArray>? =
        candidateUrls(platformId, romPath).firstNotNullOfOrNull { url -> fetchImage(url) } ?: listed(platformId, romPath)

    /**
     * No box art under the file's exact name: libretro renames its images now and then ("(USA)" became "(USA, Canada)"),
     * so look for the same title in the list of what there is.
     */
    private fun listed(platformId: String, romPath: String): Pair<String, ByteArray>? {
        val base = File(romPath).romName
        return systems[platformId].orEmpty().firstNotNullOfOrNull { system ->
            bestMatch(base, names(system)[titleKey(base)].orEmpty())?.let { fetchImage(gitHubUrl(system, it)) }
        }
    }

    /** Title -> image names, per system. A list is a few hundred KB to download, so once per run; memory can take it back. */
    private val listings = HashMap<String, java.lang.ref.SoftReference<Map<String, List<String>>>>()

    /** Empty (and asked again next time) when the list can't be fetched. */
    private fun names(system: String, folder: String = BOXARTS): Map<String, List<String>> = synchronized(listings) {
        val list = "$system/$folder"
        listings[list]?.get()?.let { return it }
        val json = httpGet("https://api.github.com/repos/libretro-thumbnails/${system.replace(' ', '_')}/git/trees/master:$folder") ?: return emptyMap()
        val byTitle = imageNames(json.decodeToString()).groupBy(::titleKey)
        listings[list] = java.lang.ref.SoftReference(byTitle)
        byTitle
    }

    private val unicodeEscape = Regex("\\\\u([0-9a-fA-F]{4})")

    /**
     * The image names in GitHub's list of a folder, without ".png". Not parsed whole (it's megabytes, for this one field),
     * and without a regular expression, which took Android most of a minute on a list this long.
     */
    internal fun imageNames(json: String): List<String> = buildList {
        val field = "\"path\""
        var at = json.indexOf(field)
        while (at >= 0) {
            val start = json.indexOf('"', at + field.length) + 1
            var end = start
            while (end < json.length && json[end] != '"') end += if (json[end] == '\\') 2 else 1
            if (start == 0 || end >= json.length) break
            val name = json.substring(start, end)
            if (name.endsWith(".png")) {
                val bare = name.removeSuffix(".png")
                add(if ('\\' in bare) bare.replace(unicodeEscape) { it.groupValues[1].toInt(16).toChar().toString() } else bare)
            }
            at = json.indexOf(field, end)
        }
    }

    internal fun titleKey(name: String): String = TitleCleaner.sortKey(TitleCleaner.clean("$name.png"))

    private val tagGroup = Regex("\\(([^)]*)\\)")
    private val notTheGame = Regex("\\b(demo|beta|proto|sample|kiosk|taikenban|trial|virtual console|pirate|unl|aftermarket)\\b", RegexOption.IGNORE_CASE)
    /** Which region's box to show when the file's own has none. */
    private val regions = listOf("World", "USA", "Europe", "Australia", "UK", "Canada", "Japan")

    /** Of [names], all of the same game, the one closest to [base]: its region and other tags, a finished game rather than a demo. */
    internal fun bestMatch(base: String, names: List<String>): String? {
        fun tags(name: String) = tagGroup.findAll(name).flatMap { it.groupValues[1].split(',') }.map { it.trim() }.toSet()
        val wanted = tags(base)
        val wantedRegions = wanted.filter { it in regions }
        return names.minWithOrNull(
            compareBy<String>(
                { if (notTheGame.containsMatchIn(it) && !notTheGame.containsMatchIn(base)) 1 else 0 },
                { n -> if (wantedRegions.isEmpty() || tags(n).any { it in wantedRegions }) 0 else 1 },
                { n -> tags(n).minOfOrNull { t -> regions.indexOf(t).takeIf { it >= 0 } ?: regions.size } ?: regions.size },
                { n -> -tags(n).count { it in wanted } },
                { it.length },
            ),
        )
    }

    /** The image at [url], following the GitHub copies' links (a duplicate is a tiny file naming another image). */
    private fun fetchImage(url: String, hops: Int = 2, get: (String) -> ByteArray? = { httpGet(it) }): Pair<String, ByteArray>? {
        val bytes = get(url) ?: return null
        if (isImage(bytes)) return url to bytes
        if (hops == 0) return null
        return linkTarget(url, bytes)?.let { fetchImage(it, hops - 1, get) }
    }

    internal fun isImage(b: ByteArray): Boolean = b.size > 8 && (
        (b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte() && b[3] == 'G'.code.toByte()) || // PNG
            (b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) || // JPEG
            (b[0] == 'R'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte() && b[3] == 'F'.code.toByte()) // WebP
        )

    /**
     * libretro-thumbnails stores a duplicate box art as a git symlink, which GitHub serves as text naming the real
     * file ("Donkey Kong Country (USA).png"): the URL of that file in the same folder, or null if [bytes] isn't one.
     */
    internal fun linkTarget(url: String, bytes: ByteArray): String? {
        if (bytes.size > 512) return null
        val name = bytes.decodeToString().trim()
        if (!name.endsWith(".png", ignoreCase = true) || name.any { it == '\n' || it == '\r' }) return null
        var dir = url.substringBeforeLast('/')
        var rest = name
        while (rest.startsWith("../")) { dir = dir.substringBeforeLast('/'); rest = rest.removePrefix("../") }
        return dir + "/" + rest.split('/').joinToString("/") { pathEnc(it) }
    }

    /** Where the box art could be, best guess first. */
    internal fun candidateUrls(platformId: String, romPath: String): List<String> {
        val names = systems[platformId] ?: return emptyList()
        val files = fileNames(File(romPath).romName)
        // libretro's own server first; then the same images in libretro's GitHub repositories, which kept working when
        // thumbnails.libretro.com was emptied (December 2026: every path 404) and so covers found nothing at all.
        return names.flatMap { system -> files.map { "https://thumbnails.libretro.com/${pathEnc(system)}/$BOXARTS/$it.png" } } +
            names.flatMap { system -> files.map { rawUrl(system, it) } }
    }

    /** What libretro may call the image of a ROM named [base], best guess first, ready for a URL. */
    private fun fileNames(base: String): List<String> {
        // Exact name first, then without version/revision tags, then with only the first tag group.
        val candidates = linkedSetOf(
            base,
            base.replace(Regex("""\s*\((v|Rev )[^)]*\)"""), ""),
            Regex("""^([^(\[]+\([^)]*\))""").find(base)?.value ?: base,
        )
        return candidates.map { pathEnc(it.replace(unsafe, "_")) }
    }

    private fun rawUrl(system: String, encodedName: String, folder: String = BOXARTS) =
        "https://raw.githubusercontent.com/libretro-thumbnails/${system.replace(' ', '_')}/master/$folder/$encodedName.png"

    private fun gitHubUrl(system: String, name: String) = rawUrl(system, pathEnc(name))

    private fun pathEnc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

/** User-supplied covers: an image beside the ROM, or Lighthouse/covers/<platform>/<name>.<ext> on any volume. */
object ManualCovers {
    private val exts = listOf("png", "jpg", "jpeg", "webp")

    fun find(platformId: String, title: String, locator: String, isApp: Boolean, roots: List<File>): File? {
        if (!isApp) {
            val rom = File(locator)
            exts.firstNotNullOfOrNull { e -> File(rom.parentFile, "${rom.romName}.$e").takeIf { it.isFile } }?.let { return it }
        }
        val names = buildList {
            add(title); add(title.replace(":", " -")); add(title.replace(":", ""))
            if (isApp) add(locator) else add(File(locator).romName)
        }
        for (root in roots) {
            val dir = File(root, "Lighthouse/covers/$platformId")
            if (!dir.isDirectory) continue
            for (n in names) for (e in exts) File(dir, "$n.$e").takeIf { it.isFile }?.let { return it }
        }
        return null
    }
}
