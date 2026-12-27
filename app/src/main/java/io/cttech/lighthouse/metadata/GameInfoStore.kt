package io.cttech.lighthouse.metadata

import android.content.Context
import android.util.Log
import io.cttech.lighthouse.covers.LookupFailed
import io.cttech.lighthouse.library.PlatformCatalog
import io.cttech.lighthouse.library.TitleCleaner
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.system.readIdText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Where a game's info comes from first. Whatever it doesn't know is looked up on Wikipedia. */
enum class InfoSource { Libretro, Steam, Wikipedia }

/**
 * Game info (genre, year, developer, description…) for the details page. Nothing is bundled and nothing is
 * fetched unless the user asks (the details page's Get game info) or turns on automatic game info.
 * - ROMs: the libretro database (CC BY-SA 4.0), one platform at a time. The platform's .rdb comes from
 *   libretro-database on GitHub, is read once, and only the entries with something to show are kept, as
 *   filesDir/gameinfo/<platform>.tsv.gz. Lookups after that are offline.
 * - Android games, Moonlight and DroidDeck / GameNative games: the Steam store, one game at a time.
 * - Anything those don't know (libretro has no details for some big PS2 games; some mobile games aren't on
 *   Steam; Xbox 360 has no libretro data at all): Wikipedia and Wikidata, one game at a time.
 * Per-game answers, "not found" included, are cached in filesDir/gameinfo/online.tsv so a game is asked about once.
 */
class GameInfoStore(
    context: Context,
    private val steam: SteamStore = SteamStore(),
    private val wikipedia: Wikipedia = Wikipedia(),
    /** Downloads (url, to, progress 0..1 or -1); false on any failure. Swapped in tests. */
    private val getFile: (String, File, (Float) -> Unit) -> Boolean = ::downloadTo,
) {
    private val dir = File(context.filesDir, "gameinfo")
    private val onlineFile = File(dir, "online.tsv")
    /** Names the user typed for games found under the wrong name or not at all ("RDR" -> "Red Dead Redemption"). */
    private val namesFile = File(dir, "names.tsv")
    private var names: MutableMap<String, String>? = null
    /** Descriptions the user wrote. Can't be downloaded again, so [deleteAll] leaves them. */
    private val descriptionsFile = File(dir, "descriptions.tsv")
    private var descriptions: MutableMap<String, String>? = null
    /** Game key -> what Steam or Wikipedia said, or null for "looked, not found". Loaded on first use. */
    private var online: MutableMap<String, GameInfo?>? = null
    private val lock = Mutex()
    /** One database download at a time. */
    private val downloading = Mutex()
    private val _changes = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Goes up whenever stored game info changes (a download, a lookup, a typed name, a delete), so views can re-read. */
    val changes: kotlinx.coroutines.flow.StateFlow<Int> = _changes
    private fun changed() = _changes.update { it + 1 }
    /** The last two platforms looked up; PS1's index is a few MB in memory, so no more than that. */
    private val cache = object : LinkedHashMap<String, GameInfoIndex>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GameInfoIndex>?) = size > 2
    }

    fun supports(platformId: String) = SYSTEMS.containsKey(platformId)

    fun sourceFor(game: Game): InfoSource = when {
        // Any app can be looked up from its page (a sideloaded port may not say it's a game); see fetchLibrary.
        game.packageName != null -> InfoSource.Steam
        game.platformId in STEAM_PLATFORMS -> InfoSource.Steam
        game.path != null && supports(game.platformId) -> InfoSource.Libretro
        else -> InfoSource.Wikipedia
    }

    /** True when the platform's libretro database still has to be downloaded first (the button shows its size). */
    fun needsDatabase(game: Game) = sourceFor(game) == InfoSource.Libretro && !isDownloaded(game.platformId)

    /** Whether [find] has its answer without going online. */
    suspend fun isReady(game: Game): Boolean = when (sourceFor(game)) {
        InfoSource.Libretro -> isDownloaded(game.platformId) && (fromLibretro(game) != null || onlineEntries().containsKey(game.key))
        else -> onlineEntries().containsKey(game.key)
    }

    /** Gets what [find] needs: the platform's database, then (if it doesn't know the game) Steam and/or Wikipedia. */
    suspend fun fetch(game: Game, onProgress: (Float) -> Unit = {}): Boolean = withContext(Dispatchers.IO) {
        if (needsDatabase(game) && !download(game.platformId, onProgress)) return@withContext false
        val lib = if (sourceFor(game) == InfoSource.Libretro) fromLibretro(game) else null
        if (lib != null && !needsFullDescription(game, lib)) return@withContext true
        fetchOnline(game) == Lookup.Saved
    }

    /** How asking Steam and Wikipedia about a game went. Only [Saved] (found, or really not there) is remembered. */
    private enum class Lookup { Saved, Failed, Offline }

    /**
     * Automatic game info: every libretro platform in [games] that isn't downloaded yet, then every game they
     * don't cover, one at a time and a little apart to go easy on Steam and Wikipedia. Apps and shortcuts only
     * when they count as games, so utilities like a file manager are never looked up.
     */
    suspend fun fetchLibrary(games: List<Game>) = withContext(Dispatchers.IO) {
        games.filter { sourceFor(it) == InfoSource.Libretro }.map { it.platformId }.distinct()
            .filterNot(::isDownloaded).forEach { download(it) }
        var failures = 0
        for (g in games) {
            if (!g.isGame || (isReady(g) && !canTopUp(g))) continue
            // Offline, or several games in a row without an answer (a rate limit): try again after the next scan.
            when (fetchOnline(g)) {
                Lookup.Offline -> break
                Lookup.Failed -> if (++failures >= MAX_FAILURES) break
                Lookup.Saved -> failures = 0
            }
            kotlinx.coroutines.delay(500)
        }
    }

    /** The libretro entry, if the platform is downloaded and has one with details. */
    private suspend fun fromLibretro(game: Game): GameInfo? {
        if (sourceFor(game) != InfoSource.Libretro || !isDownloaded(game.platformId)) return null
        val index = lock.withLock {
            cache[game.platformId] ?: runCatching {
                GZIPInputStream(file(game.platformId).inputStream()).bufferedReader().use(GameInfoIndex::read)
            }.onFailure { Log.w(TAG, "read ${game.platformId} failed", it) }.getOrNull()?.also { cache[game.platformId] = it }
        } ?: return null
        val typed = nameEntries()[game.key]
        // A typed name first; if the database doesn't know it (it may be a Wikipedia title), the file still counts.
        return typed?.let { index.find(null, it) } ?: index.find(game.path?.let { p -> File(p).let { if (it.isDirectory) "${it.name}." else it.name } }, game.lookupTitle)
    }

    /** The libretro entry's description is missing or cut short ("…exploration...") and Wikipedia hasn't been asked. */
    private suspend fun needsFullDescription(game: Game, lib: GameInfo): Boolean =
        (lib.description == null || lib.description.isTruncated()) && !onlineEntries().containsKey(game.key)

    /** True when the details page should offer (or, automatically, fetch) a fuller description from Wikipedia. */
    suspend fun canTopUp(game: Game): Boolean = fromLibretro(game)?.let { needsFullDescription(game, it) } ?: false

    private suspend fun nameEntries(): MutableMap<String, String> = withContext(Dispatchers.IO) {
        lock.withLock {
            names ?: HashMap<String, String>().also { map ->
                runCatching {
                    if (namesFile.isFile) namesFile.forEachLine { line ->
                        val parts = line.split('\t', limit = 2)
                        if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotBlank()) map[parts[0]] = parts[1]
                    }
                }
                names = map
            }
        }
    }

    /** The name the user typed for this game, if any. */
    suspend fun typedName(game: Game): String? = nameEntries()[game.key]

    /**
     * "Search by name" on the details page: remembers [name] for the game (blank forgets it), drops what was
     * found before, and looks it up again under that name. False when offline or there was no answer.
     */
    suspend fun lookUpAs(game: Game, name: String): Boolean = withContext(Dispatchers.IO) {
        val map = nameEntries()
        val online = onlineEntries()
        lock.withLock {
            if (name.isBlank()) map.remove(game.key) else map[game.key] = name.trim()
            online.remove(game.key)
            changed()
            runCatching {
                dir.mkdirs()
                writeNames(map)
            }
        }
        fetch(game)
    }

    private fun writeNames(map: Map<String, String>) = replaceFile(namesFile) { w ->
        map.forEach { (k, v) -> w.write(k); w.write("\t"); w.write(v.replace('\t', ' ').replace('\n', ' ')); w.write("\n") }
    }

    private fun writeOnline(map: Map<String, GameInfo?>) = replaceFile(onlineFile) { w ->
        map.forEach { (k, v) -> w.write(k); w.write("\t"); w.write(v?.toLine().orEmpty()); w.write("\n") }
    }

    /** Written in full beside [file] first, so being killed halfway never loses what was there. Call with [lock] held. */
    private fun replaceFile(file: File, write: (java.io.Writer) -> Unit) {
        dir.mkdirs()
        val part = File(dir, "${file.name}.part")
        try {
            part.bufferedWriter().use(write)
            if (!part.renameTo(file)) throw java.io.IOException("couldn't replace ${file.name}")
        } finally {
            part.delete()
        }
    }

    private suspend fun descriptionEntries(): MutableMap<String, String> = withContext(Dispatchers.IO) {
        lock.withLock {
            descriptions ?: HashMap<String, String>().also { map ->
                if (descriptionsFile.isFile) descriptionsFile.forEachLine { line ->
                    val parts = line.split('\t', limit = 2)
                    if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotBlank()) map[parts[0]] = GameInfo.unescape(parts[1])
                }
                descriptions = map
            }
        }
    }

    private fun writeDescriptions(map: Map<String, String>) = replaceFile(descriptionsFile) { w ->
        map.forEach { (k, v) -> w.write(k); w.write("\t"); w.write(GameInfo.escape(v)); w.write("\n") }
    }

    /** The description the user wrote for this game, if any. */
    suspend fun ownDescription(game: Game): String? = descriptionEntries()[game.key]

    /** Saves the user's own description of [game]; blank removes it. False when it couldn't be saved (nothing changes then). */
    suspend fun setOwnDescription(game: Game, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val map = descriptionEntries()
            lock.withLock {
                val new = HashMap(map)
                val clean = text.trim().take(MAX_OWN_DESCRIPTION)
                if (clean.isEmpty()) new.remove(game.key) else new[game.key] = clean
                writeDescriptions(new)
                descriptions = new
            }
            changed()
        }.onFailure { Log.w(TAG, "saving a description failed", it) }.isSuccess
    }

    /** For a backup: the descriptions the user wrote. */
    suspend fun ownDescriptions(): Map<String, String> = descriptionEntries().toMap()

    /** Every game with a typed name, a description of the user's or an online answer. */
    suspend fun gameKeys(): Set<String> = nameEntries().keys + descriptionEntries().keys + onlineEntries().keys

    /** A game's file moved ([moves]: old key -> new key): its typed name and answers go along. */
    suspend fun moveKeys(moves: Map<String, String>) = withContext(Dispatchers.IO) {
        val names = nameEntries()
        val online = onlineEntries()
        val written = descriptionEntries()
        lock.withLock {
            var writtenMoved = false
            for ((old, new) in moves) written.remove(old)?.let { written.putIfAbsent(new, it); writtenMoved = true }
            if (writtenMoved) writeDescriptions(written)
            var namesMoved = false
            var onlineMoved = false
            for ((old, new) in moves) {
                names.remove(old)?.let { names.putIfAbsent(new, it); namesMoved = true }
                if (online.containsKey(old)) { val info = online.remove(old); if (online[new] == null) online[new] = info; onlineMoved = true }
            }
            if (namesMoved) writeNames(names)
            if (onlineMoved) writeOnline(online)
            if (namesMoved || onlineMoved || writtenMoved) changed()
        }
    }

    private suspend fun onlineEntries(): MutableMap<String, GameInfo?> = withContext(Dispatchers.IO) {
        lock.withLock {
            online ?: HashMap<String, GameInfo?>().also { map ->
                runCatching {
                    if (onlineFile.isFile) onlineFile.forEachLine { line ->
                        val parts = line.split('\t', limit = 2)
                        if (parts.size == 2 && parts[0].isNotEmpty()) map[parts[0]] = parts[1].takeIf { it.isNotEmpty() }?.let(GameInfo::fromLine)
                    }
                }.onFailure { Log.w(TAG, "read online cache failed", it) }
                // Lookups got better since these answers were saved: ask again once for what wasn't found, and for
                // PSP / DS games, whose Wikipedia article was picked with the two platforms mixed up (before 0.3.4).
                // Version 3 (0.3.6): Wikipedia is also searched under libretro's name for the game.
                val version = File(dir, ONLINE_VERSION_FILE)
                // Version 4 (0.4.1): a lookup that got no answer used to be saved as "not found".
                // Version 5 (0.5.0): games released as a pair (Pokemon FireRed) are found under their shared article.
                val saved = runCatching { version.readText().trim() }.getOrNull()
                if (onlineFile.isFile && saved != ONLINE_VERSION) {
                    val mixedUp = (saved?.toIntOrNull() ?: 0) < 3
                    map.entries.removeAll { (key, info) ->
                        info == null || (mixedUp && GameInfo.SOURCE_WIKIPEDIA in info.source && (key.startsWith("psp|") || key.startsWith("nds|")))
                    }
                    runCatching {
                        writeOnline(map)
                        version.writeText(ONLINE_VERSION)
                    }
                } else if (!version.isFile) runCatching { dir.mkdirs(); version.writeText(ONLINE_VERSION) }
                online = map
            }
        }
    }

    /** Steam (for its kinds of game), then Wikipedia. "Not found" is remembered; no answer isn't. */
    private suspend fun fetchOnline(game: Game): Lookup = withContext(Dispatchers.IO) {
        if (!reachable()) return@withContext Lookup.Offline
        val info = try {
            lookUp(game)
        } catch (e: LookupFailed) {
            Log.w(TAG, "online ${game.title}: no answer (${e.message})")
            return@withContext Lookup.Failed
        }
        val map = onlineEntries()
        lock.withLock {
            map[game.key] = info
            changed()
            runCatching { writeOnline(map) }.onFailure { Log.w(TAG, "write online cache failed", it) }
        }
        Log.i(TAG, "online ${game.title}: ${info?.let { "${it.source} ${it.name}" } ?: "not found"}")
        Lookup.Saved
    }

    private suspend fun lookUp(game: Game): GameInfo? {
        val typed = nameEntries()[game.key]
        // The typed name alone; else libretro's name for the game, if it has one (the standard title: "Okami" where
        // the file says "Ookami"), then the name with abbreviations spelled out ("RDR"), then as it is.
        val libretroName = if (typed == null) fromLibretro(game)?.name?.let { TitleCleaner.clean("$it.x") } else null
        val names = if (typed != null) listOf(typed) else listOfNotNull(libretroName, Abbreviations.expand(game.lookupTitle), game.lookupTitle).distinct()
        var info: GameInfo? = null
        if (sourceFor(game) == InfoSource.Steam) {
            val appId = steamAppId(game).takeIf { typed == null }
                ?: names.firstNotNullOfOrNull { n -> SteamStore.searchTerm(n).let { term -> SteamStore.pick(term, steam.search(term))?.appId } }
            info = appId?.let(steam::details)
            // Found on Steam, but its store page has no usable description: Wikipedia's, under Steam's exact name first.
            val found = info
            if (found != null && found.needsDescription) {
                val wiki = (listOf(found.name) + names).distinct().firstNotNullOfOrNull { wikipedia.find(it, game.platformId) }
                found.withDescriptionFrom(wiki)?.let { info = it }
            }
        }
        return info ?: names.firstNotNullOfOrNull { wikipedia.find(it, game.platformId) }
    }

    /** DroidDeck and GameNative's Steam games name their Steam app id in the file. */
    private fun steamAppId(game: Game): Int? = game.path?.takeIf { it.endsWith(".steam", ignoreCase = true) }
        ?.let { runCatching { File(it).readIdText()?.toInt() }.getOrNull() }

    private fun reachable() = runCatching { java.net.InetAddress.getByName("en.wikipedia.org"); true }.getOrDefault(false)

    fun isDownloaded(platformId: String) = file(platformId).isFile

    /** Downloaded platforms (and [ONLINE] for the per-game Steam / Wikipedia lookups), with size and date. */
    fun downloaded(): List<Downloaded> =
        dir.listFiles { f -> f.name.endsWith(SUFFIX) }.orEmpty()
            .map { Downloaded(it.name.removeSuffix(SUFFIX), it.length(), it.lastModified()) }
            .sortedBy { PlatformCatalog.order(it.platformId) } +
            listOfNotNull(onlineFile.takeIf { it.isFile }?.let { Downloaded(ONLINE, it.length(), it.lastModified()) })

    data class Downloaded(val platformId: String, val bytes: Long, val at: Long)

    /** Approximate download size, for the button ("about 6 MB"). */
    fun downloadSizeMb(platformId: String): Int = SYSTEMS[platformId].orEmpty().sumOf { SIZES_MB[it] ?: 2 }

    /**
     * Fetches (or refreshes) a platform's database. [onProgress] gets 0..1, or -1 when the size isn't known.
     * False on any failure; an older copy is kept in that case.
     */
    suspend fun download(platformId: String, onProgress: (Float) -> Unit = {}): Boolean = withContext(Dispatchers.IO) {
        val systems = SYSTEMS[platformId] ?: return@withContext false
        val asked = System.currentTimeMillis()
        downloading.withLock {
            // Someone else (automatic game info, a details page) got it while this call waited.
            if (file(platformId).lastModified() > asked) true else downloadLocked(platformId, systems, onProgress)
        }
    }

    private suspend fun downloadLocked(platformId: String, systems: List<String>, onProgress: (Float) -> Unit): Boolean {
        dir.mkdirs()
        val tmp = File(dir, "$platformId.tmp")
        val ok = runCatching {
            var kept = 0
            GZIPOutputStream(tmp.outputStream()).bufferedWriter().use { out ->
                systems.forEachIndexed { i, system ->
                    val rdb = File(dir, "download.rdb")
                    try {
                        if (!getFile(url(system), rdb) { p -> onProgress(if (p < 0) -1f else (i + p) / systems.size) }) error("download failed: $system")
                        rdb.inputStream().use { input ->
                            RetroDb.read(input) { r -> GameInfo.fromRecord(r)?.let { out.write(it.toLine()); out.write("\n"); kept++ } }
                        }
                    } finally {
                        rdb.delete()
                    }
                }
            }
            Log.i(TAG, "$platformId: kept $kept entries")
            kept > 0
        }.onFailure { Log.w(TAG, "download $platformId failed: ${it.message}") }.getOrDefault(false)
        return if (ok && tmp.renameTo(file(platformId))) {
            lock.withLock { cache.remove(platformId) }
            changed()
            true
        } else {
            tmp.delete()
            false
        }
    }

    /** The game's entry, or null (not fetched yet, or not found anywhere). */
    suspend fun find(game: Game): GameInfo? = withContext(Dispatchers.IO) {
        val lib = fromLibretro(game)
        val online = onlineEntries()[game.key]
        val own = descriptionEntries()[game.key]
        val found = when {
            lib == null -> online
            // Wikipedia's article intro in place of libretro's missing or cut-short description.
            online?.description != null && (lib.description == null || lib.description.isTruncated()) ->
                lib.copy(description = online.description, source = "${GameInfo.SOURCE_LIBRETRO},${online.source}").fillFrom(online)
            else -> lib
        }
        if (own == null) found
        else found?.withOwnDescription(own) ?: GameInfo(name = game.title, description = own, source = GameInfo.SOURCE_OWN)
    }

    suspend fun delete(platformId: String) = withContext(Dispatchers.IO) {
        file(platformId).delete()
        lock.withLock { cache.remove(platformId) }
        changed()
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        lock.withLock {
            dir.listFiles()?.filter { it != descriptionsFile }?.forEach { it.delete() }
            cache.clear(); online = null; names = null
        }
        changed()
    }

    /** For a backup: the names typed with Search by name. */
    suspend fun typedNames(): Map<String, String> = nameEntries().toMap()

    /**
     * For a backup: everything downloaded, so a restored device shows the same game details without going online
     * (automatic game info may be off, and the device may have no network): what Steam and Wikipedia said (and its
     * format version) and every downloaded platform database.
     */
    fun backupFiles(): List<File> =
        listOf(onlineFile, File(dir, ONLINE_VERSION_FILE)).filter { it.isFile } +
            dir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) && f.name.removeSuffix(SUFFIX) in SYSTEMS }.orEmpty().sortedBy { it.name }

    /**
     * Restores a backup's game info: [names] typed, and [files] (by file name, as [backupFiles] named them; each opens
     * the file's contents) with every game key in the Steam / Wikipedia answers moved by [mapKey]. The answers are
     * replaced; platform databases in the backup replace this device's copy, others here are kept. Lighthouse restarts
     * after a restore, but the caches are dropped anyway.
     */
    suspend fun restore(
        names: Map<String, String>,
        files: Map<String, () -> java.io.InputStream>,
        /** Null: the backup is from before descriptions could be written; the ones here are kept. */
        written: Map<String, String>? = null,
        mapKey: (String) -> String,
    ) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (written != null) { descriptions = null; writeDescriptions(written.mapKeys { mapKey(it.key) }) }
            online = null; this@GameInfoStore.names = null; cache.clear()
            dir.mkdirs()
            namesFile.bufferedWriter().use { w ->
                names.forEach { (k, v) -> w.write(mapKey(k)); w.write("\t"); w.write(v.replace('\t', ' ').replace('\n', ' ')); w.write("\n") }
            }
            onlineFile.delete(); File(dir, ONLINE_VERSION_FILE).delete()
            for ((name, open) in files) when {
                name == onlineFile.name -> open().bufferedReader().use { r ->
                    onlineFile.bufferedWriter().use { w ->
                        r.lineSequence().filter { it.isNotEmpty() }.forEach { line ->
                            w.write(mapKey(line.substringBefore('\t'))); if ('\t' in line) { w.write("\t"); w.write(line.substringAfter('\t')) }; w.write("\n")
                        }
                    }
                }
                name == ONLINE_VERSION_FILE -> open().use { input -> File(dir, ONLINE_VERSION_FILE).outputStream().use { input.copyTo(it) } }
                // Only names of platforms Lighthouse knows: nothing from the zip can land anywhere else.
                name.endsWith(SUFFIX) && name.removeSuffix(SUFFIX) in SYSTEMS -> {
                    val platformId = name.removeSuffix(SUFFIX)
                    val tmp = File(dir, "$platformId.tmp")
                    val ok = runCatching {
                        open().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                        // Read through once: a cut-short database would hide the platform's details until deleted by hand.
                        GZIPInputStream(tmp.inputStream()).use { gz -> val buf = ByteArray(64 * 1024); var n = 0L; while (true) { val r = gz.read(buf); if (r < 0) break; n += r }; n > 0 }
                    }.onFailure { Log.w(TAG, "restore $platformId failed", it) }.getOrDefault(false)
                    if (!(ok && tmp.renameTo(file(platformId)))) tmp.delete()
                }
            }
        }
        changed()
    }

    private fun file(platformId: String) = File(dir, "$platformId$SUFFIX")

    companion object {
        private const val ONLINE_VERSION_FILE = "online.version"
        private const val TAG = "LighthouseGameInfo"
        private const val SUFFIX = ".tsv.gz"
        /** [Downloaded.platformId] of the per-game Steam / Wikipedia lookups. */
        const val ONLINE = "online"
        /** Bumped when online lookups improve enough that saved "not found" answers deserve another try. */
        private const val ONLINE_VERSION = "5"
        /** Games in a row without an answer before automatic game info gives up until the next scan. */
        private const val MAX_FAILURES = 3
        /** Characters: several screens of text, and small enough to read all of them at once. */
        const val MAX_OWN_DESCRIPTION = 5_000
        private val STEAM_PLATFORMS = setOf(PlatformCatalog.MOONLIGHT, PlatformCatalog.DROIDDECK, PlatformCatalog.GAMENATIVE, PlatformCatalog.SHORTCUTS)

        /** Lighthouse platform -> libretro database names (several are merged into one file). */
        val SYSTEMS: Map<String, List<String>> = mapOf(
            "gba" to listOf("Nintendo - Game Boy Advance"),
            "gbc" to listOf("Nintendo - Game Boy Color", "Nintendo - Game Boy"),
            "n64" to listOf("Nintendo - Nintendo 64"),
            "nds" to listOf("Nintendo - Nintendo DS"),
            "3ds" to listOf("Nintendo - Nintendo 3DS"),
            "gamecube" to listOf("Nintendo - GameCube"),
            "wii" to listOf("Nintendo - Wii"),
            "switch" to listOf("Nintendo - Nintendo Switch"),
            "nes" to listOf("Nintendo - Nintendo Entertainment System"),
            "snes" to listOf("Nintendo - Super Nintendo Entertainment System"),
            "ps1" to listOf("Sony - PlayStation"),
            "ps2" to listOf("Sony - PlayStation 2"),
            "psp" to listOf("Sony - PlayStation Portable"),
            "ps3" to listOf("Sony - PlayStation 3"),
            "megadrive" to listOf("Sega - Mega Drive - Genesis"),
            "mastersystem" to listOf("Sega - Master System - Mark III"),
            "gamegear" to listOf("Sega - Game Gear"),
            "dreamcast" to listOf("Sega - Dreamcast"),
            "pcengine" to listOf("NEC - PC Engine - TurboGrafx 16"),
            "atari2600" to listOf("Atari - 2600"),
        )

        // Rough .rdb sizes (Nov 2026), only for the "about N MB" on the button.
        private val SIZES_MB = mapOf(
            "Sony - PlayStation" to 8, "Sony - PlayStation 2" to 6, "Nintendo - Nintendo Entertainment System" to 6,
            "Nintendo - Nintendo DS" to 4, "Sony - PlayStation 3" to 3, "Nintendo - Wii" to 3, "Nintendo - Nintendo Switch" to 3,
            "Sony - PlayStation Portable" to 2, "Sega - Mega Drive - Genesis" to 2, "Nintendo - Super Nintendo Entertainment System" to 2,
            "Atari - 2600" to 1, "NEC - PC Engine - TurboGrafx 16" to 1, "Sega - Dreamcast" to 1, "Sega - Game Gear" to 1,
            "Sega - Master System - Mark III" to 1, "Nintendo - Nintendo 64" to 1, "Nintendo - Game Boy Color" to 1,
            "Nintendo - Game Boy" to 1, "Nintendo - Game Boy Advance" to 1, "Nintendo - GameCube" to 1, "Nintendo - Nintendo 3DS" to 1,
        )

        fun url(system: String) =
            "https://raw.githubusercontent.com/libretro/libretro-database/master/rdb/${URLEncoder.encode(system, "UTF-8").replace("+", "%20")}.rdb"
    }
}

/** Ends in "..." or "…": the source cut it short. */
internal fun String.isTruncated() = trimEnd().let { it.endsWith("...") || it.endsWith("…") }

private const val MAX_DOWNLOAD_BYTES = 32L * 1024 * 1024

private fun downloadTo(url: String, to: File, onProgress: (Float) -> Unit): Boolean {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 10_000
    c.readTimeout = 20_000
    c.setRequestProperty("User-Agent", "Lighthouse (+https://github.com/cttech-io/lighthouse)")
    try {
        if (c.responseCode != 200) return false
        val total = c.contentLengthLong
        if (total > MAX_DOWNLOAD_BYTES) return false
        var done = 0L
        c.inputStream.use { input ->
            to.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    done += n
                    if (done > MAX_DOWNLOAD_BYTES) return false
                    out.write(buf, 0, n)
                    onProgress(if (total > 0) (done.toFloat() / total).coerceAtMost(1f) else -1f)
                }
            }
        }
        return total < 0 || done == total // fewer bytes than promised: cut short
    } finally {
        c.disconnect()
    }
}
