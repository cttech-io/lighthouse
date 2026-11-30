package io.cttech.lighthouse.metadata

import android.content.Context
import android.util.Log
import io.cttech.lighthouse.model.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Game info (genre, year, developer, description…) from the libretro database (CC BY-SA 4.0), one platform at a
 * time. Nothing is bundled and nothing is fetched until the user asks (the details page's Download button): the
 * platform's .rdb comes from libretro-database on GitHub, is read once, and only the entries with something to
 * show are kept, as filesDir/gameinfo/<platform>.tsv.gz. Lookups after that are offline.
 */
class GameInfoStore(context: Context) {
    private val dir = File(context.filesDir, "gameinfo")
    private val lock = Mutex()
    /** The last two platforms looked up; PS1's index is a few MB in memory, so no more than that. */
    private val cache = object : LinkedHashMap<String, GameInfoIndex>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GameInfoIndex>?) = size > 2
    }

    fun supports(platformId: String) = SYSTEMS.containsKey(platformId)

    fun isDownloaded(platformId: String) = file(platformId).isFile

    /** Downloaded platforms with their size on disk and when they were fetched. */
    fun downloaded(): List<Downloaded> =
        dir.listFiles { f -> f.name.endsWith(SUFFIX) }.orEmpty()
            .map { Downloaded(it.name.removeSuffix(SUFFIX), it.length(), it.lastModified()) }
            .sortedBy { io.cttech.lighthouse.library.PlatformCatalog.order(it.platformId) }

    data class Downloaded(val platformId: String, val bytes: Long, val at: Long)

    /** Approximate download size, for the button ("about 6 MB"). */
    fun downloadSizeMb(platformId: String): Int = SYSTEMS[platformId].orEmpty().sumOf { SIZES_MB[it] ?: 2 }

    /**
     * Fetches (or refreshes) a platform's database. [onProgress] gets 0..1, or -1 when the size isn't known.
     * False on any failure; an older copy is kept in that case.
     */
    suspend fun download(platformId: String, onProgress: (Float) -> Unit = {}): Boolean = withContext(Dispatchers.IO) {
        val systems = SYSTEMS[platformId] ?: return@withContext false
        dir.mkdirs()
        val tmp = File(dir, "$platformId.tmp")
        val ok = runCatching {
            var kept = 0
            GZIPOutputStream(tmp.outputStream()).bufferedWriter().use { out ->
                systems.forEachIndexed { i, system ->
                    val rdb = File(dir, "download.rdb")
                    try {
                        if (!fetch(url(system), rdb) { p -> onProgress(if (p < 0) -1f else (i + p) / systems.size) }) error("download failed: $system")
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
        if (ok && tmp.renameTo(file(platformId))) {
            lock.withLock { cache.remove(platformId) }
            true
        } else {
            tmp.delete()
            false
        }
    }

    /** The game's entry, or null (platform not downloaded, not in the database, or not a ROM). */
    suspend fun find(game: Game): GameInfo? = withContext(Dispatchers.IO) {
        if (!isDownloaded(game.platformId) || game.packageName != null) return@withContext null
        val index = lock.withLock {
            cache[game.platformId] ?: runCatching {
                GZIPInputStream(file(game.platformId).inputStream()).bufferedReader().use(GameInfoIndex::read)
            }.onFailure { Log.w(TAG, "read ${game.platformId} failed", it) }.getOrNull()?.also { cache[game.platformId] = it }
        } ?: return@withContext null
        index.find(game.path?.let { File(it).name }, game.title)
    }

    suspend fun delete(platformId: String) = withContext(Dispatchers.IO) {
        lock.withLock { cache.remove(platformId) }
        file(platformId).delete()
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        lock.withLock { cache.clear() }
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun file(platformId: String) = File(dir, "$platformId$SUFFIX")

    private fun fetch(url: String, to: File, onProgress: (Float) -> Unit): Boolean {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "Lighthouse (+https://github.com/cttech-io/lighthouse)")
        try {
            if (c.responseCode != 200) return false
            val total = c.contentLengthLong
            if (total > MAX_BYTES) return false
            var done = 0L
            c.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > MAX_BYTES) return false
                        out.write(buf, 0, n)
                        onProgress(if (total > 0) (done.toFloat() / total).coerceAtMost(1f) else -1f)
                    }
                }
            }
            return true
        } finally {
            c.disconnect()
        }
    }

    companion object {
        private const val TAG = "LighthouseGameInfo"
        private const val SUFFIX = ".tsv.gz"
        private const val MAX_BYTES = 32L * 1024 * 1024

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
