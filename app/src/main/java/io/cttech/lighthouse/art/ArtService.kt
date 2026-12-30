package io.cttech.lighthouse.art

import android.util.Log
import io.cttech.lighthouse.covers.CoverJob
import io.cttech.lighthouse.covers.LibretroThumbnails
import io.cttech.lighthouse.covers.LookupFailed
import io.cttech.lighthouse.covers.SteamGridDb
import io.cttech.lighthouse.covers.httpGetOrFail
import io.cttech.lighthouse.metadata.GameInfoStore
import io.cttech.lighthouse.metadata.InfoSource
import io.cttech.lighthouse.metadata.SteamStore
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.system.AppSettings
import io.cttech.lighthouse.system.ArtMode
import io.cttech.lighthouse.system.readIdText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Finds backgrounds, logos and screenshots, only when the user has said so (Settings → Covers, or the question the first
 * time Showcase is used). ROMs: libretro's logos and screenshots. PC games and Android games: Steam. With a SteamGridDB
 * key, its backgrounds and logos fill in what those lack.
 */
class ArtService(
    private val store: ArtStore,
    private val settings: AppSettings,
    private val gameInfo: GameInfoStore,
    /** The library's games, those the user is likeliest to look at first. */
    private val games: suspend () -> List<Game>,
    private val hasNetwork: () -> Boolean,
    private val steam: SteamStore = SteamStore(),
    private val get: (String) -> ByteArray? = ::httpGetOrFail,
) {
    private val _job = MutableStateFlow<CoverJob?>(null)
    val job: StateFlow<CoverJob?> = _job
    private val running = Mutex()

    /** After a scan: artwork for games that haven't been looked up yet. */
    suspend fun checkNewGames() { if (settings.artMode == ArtMode.Always) findMissing(retry = false) }

    /** [retry]: ask again about games that lack a background or a logo, not only about new ones. */
    suspend fun findMissing(retry: Boolean): Unit = withContext(Dispatchers.IO) {
        if (!running.tryLock()) return@withContext
        try {
            val looked = store.keys()
            val have = store.art.value
            val todo = games().filter(::wanted).filter { g ->
                g.key !in looked || (retry && have[g.key].let { it?.background == null || it.logo == null })
            }
            if (todo.isEmpty()) {
                if (retry) _job.value = CoverJob("Game art", 0, 0, 0, false)
                return@withContext
            }
            if (!hasNetwork()) {
                if (retry) _job.value = CoverJob("Game art: Lighthouse has no network access", 0, 0, 0, false)
                return@withContext
            }
            var found = 0
            var failures = 0
            var done = 0
            for (g in todo) {
                _job.value = CoverJob("Finding game art", done, todo.size, found, true)
                try {
                    val raw = fetch(g)
                    if (raw != null && store.save(g.key, raw)) found++
                    failures = 0
                } catch (e: LookupFailed) {
                    // No answer isn't "nothing found": left for the next scan. Several in a row: offline, or a rate limit.
                    Log.w(TAG, "art for ${g.title}: no answer (${e.message})")
                    if (++failures >= MAX_FAILURES) break
                } catch (e: java.io.IOException) {
                    Log.w(TAG, "storing art failed", e)
                    break
                }
                done++
                delay(150)
            }
            _job.value = CoverJob("Game art", todo.size, todo.size, found, false)
            Log.i(TAG, "art: $found of ${todo.size} found")
        } finally {
            running.unlock()
        }
    }

    private fun wanted(g: Game) = g.packageName == null || g.isGame

    /** Null when the game can't be looked up now (its card is out). */
    private suspend fun fetch(g: Game): RawArt? {
        val sgdb = settings.steamGridDbKey.takeIf { it.isNotBlank() }?.let { SteamGridDb(it) }
        val path = g.path
        if (path != null && g.packageName == null && LibretroThumbnails.supports(g.platformId)) {
            val id = sgdb?.gameIdFor(g.lookupTitle)
            fun libretro(folder: String) = LibretroThumbnails.image(g.platformId, path, folder, get)
            return RawArt(
                background = id?.let { sgdb.hero(gameId = it) },
                logo = libretro(LibretroThumbnails.LOGOS) ?: id?.let { sgdb.logo(gameId = it) },
                screenshots = listOfNotNull(libretro(LibretroThumbnails.SNAPS), libretro(LibretroThumbnails.TITLES)),
            )
        }
        if (path != null && path.endsWith(".steam", ignoreCase = true) && !File(path).isFile) return null
        val appId = steamAppId(g)
        val id = if (appId == null) sgdb?.gameIdFor(g.lookupTitle) else null
        if (appId == null && id == null) return RawArt()
        return RawArt(
            background = appId?.let { get("$STEAM_CDN/$it/library_hero.jpg") } ?: sgdb?.hero(gameId = id, steamAppId = appId),
            logo = appId?.let { get("$STEAM_CDN/$it/logo.png") } ?: sgdb?.logo(gameId = id, steamAppId = appId),
            screenshots = appId?.let { steam.screenshots(it) }.orEmpty().take(ArtStore.MAX_SCREENSHOTS).mapNotNull(get),
        )
    }

    /** From the game's file, else the store page its info came from, else a search by name. */
    private suspend fun steamAppId(g: Game): Int? {
        g.path?.takeIf { it.endsWith(".steam", ignoreCase = true) }?.let { p ->
            return runCatching { File(p).readIdText()?.toInt() }.getOrNull()
        }
        if (gameInfo.sourceFor(g) != InfoSource.Steam) return null
        gameInfo.find(g)?.serial?.removePrefix("steam:")?.toIntOrNull()?.let { return it }
        return steam.findAppId(gameInfo.typedName(g) ?: g.lookupTitle)
    }

    private companion object {
        const val TAG = "LighthouseArt"
        const val STEAM_CDN = "https://cdn.cloudflare.steamstatic.com/steam/apps"
        const val MAX_FAILURES = 5
    }
}
