package io.cttech.lighthouse.backup

import io.cttech.lighthouse.library.TitleCleaner
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a backup holds, as plain data: everything the user chose or built up (the games list itself is rescanned).
 * Written as `backup.json` inside the backup zip, beside the cover images (`covers/<file>`) and all downloaded game
 * info (`gameinfo/<file>`: the platform databases and the Steam / Wikipedia answers), so details come back without
 * going online.
 *
 * Games are referred to by their key ("platform|locator"), as everywhere else in Lighthouse; [KeyMatcher] maps them
 * onto the games of the device a backup is restored on.
 */
data class BackupData(
    val format: Int = FORMAT,
    val appVersion: String,
    val createdAt: Long,
    val device: String,
    /** SharedPreferences values: String, Boolean, Int, Long, Float or Set<String>. */
    val settings: Map<String, Any>,
    val favourites: List<Favourite>,
    val plays: List<Play>,
    val sessions: List<Session>,
    val covers: List<Cover>,
    val hidden: List<Hidden>,
    val collections: List<Collection>,
    val folders: List<Folder>,
    /** "Search by name" entries: game key -> the name the user typed. */
    val typedNames: Map<String, String>,
    /** Descriptions the user wrote: game key -> text; null in backups from before 0.5.0. */
    val descriptions: Map<String, String>? = null,
) {
    data class Favourite(val game: String, val addedAt: Long)
    data class Play(val game: String, val lastPlayedAt: Long, val launchCount: Int)
    data class Session(val game: String, val packageName: String, val startedAt: Long, val endedAt: Long?, val playedMs: Long?)
    /** [file]: the image's name under covers/ in the zip; null for a cover the user removed (kept so it stays removed). */
    data class Cover(val game: String, val file: String?, val source: String, val updatedAt: Long)
    data class Hidden(val game: String, val hiddenAt: Long)
    data class Collection(val id: Long, val name: String, val createdAt: Long, val items: List<Item>) {
        data class Item(val game: String, val addedAt: Long)
    }
    data class Folder(val platformId: String, val path: String, val autoDetected: Boolean, val ignored: Boolean)

    /** Every game the backup mentions. */
    fun gameKeys(): Set<String> = buildSet {
        favourites.forEach { add(it.game) }
        plays.forEach { add(it.game) }
        sessions.forEach { add(it.game) }
        covers.forEach { add(it.game) }
        hidden.forEach { add(it.game) }
        collections.forEach { c -> c.items.forEach { add(it.game) } }
        addAll(typedNames.keys)
        addAll(descriptions.orEmpty().keys)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("format", format)
        .put("app", appVersion)
        .put("createdAt", createdAt)
        .put("device", device)
        .put("settings", JSONObject().apply { settings.forEach { (k, v) -> put(k, encodeSetting(v)) } })
        .put("favourites", JSONArray(favourites.map { JSONObject().put("game", it.game).put("addedAt", it.addedAt) }))
        .put("plays", JSONArray(plays.map { JSONObject().put("game", it.game).put("lastPlayedAt", it.lastPlayedAt).put("launchCount", it.launchCount) }))
        .put("sessions", JSONArray(sessions.map {
            JSONObject().put("game", it.game).put("package", it.packageName).put("startedAt", it.startedAt)
                .putOpt("endedAt", it.endedAt).putOpt("playedMs", it.playedMs)
        }))
        .put("covers", JSONArray(covers.map {
            JSONObject().put("game", it.game).putOpt("file", it.file).put("source", it.source).put("updatedAt", it.updatedAt)
        }))
        .put("hidden", JSONArray(hidden.map { JSONObject().put("game", it.game).put("hiddenAt", it.hiddenAt) }))
        .put("collections", JSONArray(collections.map { c ->
            JSONObject().put("id", c.id).put("name", c.name).put("createdAt", c.createdAt)
                .put("items", JSONArray(c.items.map { JSONObject().put("game", it.game).put("addedAt", it.addedAt) }))
        }))
        .put("folders", JSONArray(folders.map {
            JSONObject().put("platform", it.platformId).put("path", it.path).put("autoDetected", it.autoDetected).put("ignored", it.ignored)
        }))
        .put("typedNames", JSONObject(typedNames))
        .putOpt("descriptions", descriptions?.let { JSONObject(it) })

    /** A line for the restore list: "12 favourites · 3 collections · 40 h played". */
    fun summary(): String {
        val hours = sessions.sumOf { it.playedMs ?: 0L } / 3_600_000
        return listOfNotNull(
            count(favourites.size, "favourite"),
            count(collections.size, "collection"),
            count(covers.count { it.file != null }, "cover"),
            if (hours > 0) "$hours h played" else null,
        ).joinToString(" · ").ifEmpty { "Settings only" }
    }

    private fun count(n: Int, what: String) = if (n == 0) null else "$n $what${if (n == 1) "" else "s"}"

    companion object {
        /** Bump when the layout changes in a way older versions can't read; they refuse newer backups. */
        const val FORMAT = 1

        fun fromJson(o: JSONObject): BackupData = BackupData(
            format = o.getInt("format"),
            appVersion = o.optString("app"),
            createdAt = o.optLong("createdAt"),
            device = o.optString("device"),
            settings = o.optJSONObject("settings")?.let { s -> s.keys().asSequence().mapNotNull { k -> decodeSetting(s.get(k))?.let { k to it } }.toMap() }.orEmpty(),
            favourites = o.objects("favourites").map { Favourite(it.getString("game"), it.optLong("addedAt")) },
            plays = o.objects("plays").map { Play(it.getString("game"), it.optLong("lastPlayedAt"), it.optInt("launchCount", 1)) },
            sessions = o.objects("sessions").map {
                Session(it.getString("game"), it.optString("package"), it.optLong("startedAt"), it.longOrNull("endedAt"), it.longOrNull("playedMs"))
            },
            covers = o.objects("covers").map { Cover(it.getString("game"), it.stringOrNull("file"), it.optString("source"), it.optLong("updatedAt")) },
            hidden = o.objects("hidden").map { Hidden(it.getString("game"), it.optLong("hiddenAt")) },
            collections = o.objects("collections").map { c ->
                Collection(c.getLong("id"), c.getString("name"), c.optLong("createdAt"), c.objects("items").map { Collection.Item(it.getString("game"), it.optLong("addedAt")) })
            },
            folders = o.objects("folders").map { Folder(it.getString("platform"), it.getString("path"), it.optBoolean("autoDetected"), it.optBoolean("ignored")) },
            typedNames = o.optJSONObject("typedNames")?.let { n -> n.keys().asSequence().associateWith { n.getString(it) } }.orEmpty(),
            descriptions = o.optJSONObject("descriptions")?.let { n -> n.keys().asSequence().associateWith { n.getString(it) } },
        )

        /** Typed, so an Int comes back an Int and not a Long (SharedPreferences cares). */
        private fun encodeSetting(v: Any): JSONObject = when (v) {
            is Boolean -> JSONObject().put("bool", v)
            is Int -> JSONObject().put("int", v)
            is Long -> JSONObject().put("long", v)
            is Float -> JSONObject().put("float", v.toDouble())
            is Set<*> -> JSONObject().put("set", JSONArray(v.map { it.toString() }))
            else -> JSONObject().put("string", v.toString())
        }

        private fun decodeSetting(v: Any): Any? {
            val o = v as? JSONObject ?: return null
            return when {
                o.has("bool") -> o.getBoolean("bool")
                o.has("int") -> o.getInt("int")
                o.has("long") -> o.getLong("long")
                o.has("float") -> o.getDouble("float").toFloat()
                o.has("set") -> o.getJSONArray("set").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                o.has("string") -> o.getString("string")
                else -> null
            }
        }

        private fun JSONObject.objects(name: String): List<JSONObject> =
            optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

        private fun JSONObject.longOrNull(name: String): Long? = if (has(name) && !isNull(name)) getLong(name) else null
        private fun JSONObject.stringOrNull(name: String): String? = if (has(name) && !isNull(name)) getString(name) else null
    }
}

/**
 * Maps the game keys in a backup onto the games on this device. ROMs are found by platform and file name, so a
 * backup still fits after moving games to an SD card or a new device (the card's /storage/XXXX-XXXX changes);
 * when several files share the name, the one whose folders match most closely wins. Apps, PC streams and shortcuts
 * keep their key (a package name, PC id or shortcut id is the same everywhere).
 *
 * A game that isn't on this device keeps its old key: its favourite or play time waits there, harmlessly, and
 * counts in [unmatched].
 */
class KeyMatcher(current: Collection<String>) {
    private val exact = current.toHashSet()
    private val byFile: Map<String, List<String>> = current.filter { isPath(it) }.groupBy { fileKey(it) }

    private val playlists: Map<String, List<String>> =
        current.filter { isPath(it) && it.endsWith(".m3u", ignoreCase = true) }.groupBy { titleKey(it) }

    fun map(old: String): String {
        if (old in exact || !isPath(old)) return old
        // A multi-disc game is listed by its playlist since 0.4.1; before, by its first disc.
        val candidates = byFile[fileKey(old)] ?: playlists[titleKey(old)].orEmpty()
        return candidates.maxByOrNull { sharedTail(locator(it), locator(old)) } ?: old
    }

    /**
     * Where the game [old] is now, or null if it isn't here. For every scan, not just a restore the user asked for, so
     * it's stricter than [map]: a file name many games share ("EBOOT.PBP", "Disc 1.cue") only counts in a folder of the
     * same name.
     */
    fun moved(old: String): String? {
        if (old in exact || !isPath(old)) return null
        val new = map(old).takeIf { it != old } ?: return null
        val generic = GENERIC_NAME.matches(locator(old).substringAfterLast('/').substringBeforeLast('.'))
        return new.takeIf { !generic || sharedTail(locator(it), locator(old)) >= 2 }
    }

    /** Keys from [keys] that don't match a game here. */
    fun unmatched(keys: Collection<String>): List<String> = keys.filter { map(it) !in exact }

    private companion object {
        val GENERIC_NAME = Regex("""[\[( ]*(disc|disk|cd|track|ps3_game|ps3_gm|game|rom|eboot|boot|default|main|image)[ _-]*[\da-d]*[\]) ]*""", RegexOption.IGNORE_CASE)

        fun locator(key: String) = key.substringAfter('|')
        fun isPath(key: String) = locator(key).startsWith("/")
        fun fileKey(key: String) = key.substringBefore('|') + "|" + locator(key).substringAfterLast('/').lowercase()

        fun titleKey(key: String) =
            key.substringBefore('|') + "|" + TitleCleaner.sortKey(TitleCleaner.clean(locator(key).substringAfterLast('/')))

        /** How many path segments, from the end, two paths share ("Games/PS2/x.iso" beats "x.iso"). */
        fun sharedTail(a: String, b: String): Int {
            val x = a.lowercase().split('/').reversed()
            val y = b.lowercase().split('/').reversed()
            return x.zip(y).takeWhile { (p, q) -> p == q }.size
        }
    }
}

/**
 * A folder path from another device, moved onto one of this device's storage volumes: "/storage/1234-ABCD/Games/PS2"
 * becomes "/storage/9876-FEDC/Games/PS2" when only that exists here. Null when it isn't on any of [roots].
 */
fun relocateFolder(path: String, roots: List<String>, exists: (String) -> Boolean): String? {
    if (exists(path)) return path
    val relative = VOLUME.find(path)?.let { path.substring(it.range.last + 1) } ?: return null
    return roots.map { it.trimEnd('/') + relative }.firstOrNull(exists)
}

private val VOLUME = Regex("^/storage/(emulated/\\d+|[^/]+)")
