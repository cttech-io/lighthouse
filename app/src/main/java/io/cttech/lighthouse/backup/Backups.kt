package io.cttech.lighthouse.backup

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import io.cttech.lighthouse.BuildConfig
import io.cttech.lighthouse.art.ArtStore
import io.cttech.lighthouse.data.db.CollectionEntity
import io.cttech.lighthouse.data.db.CollectionItemEntity
import io.cttech.lighthouse.data.db.CoverEntity
import io.cttech.lighthouse.data.db.FavouriteEntity
import io.cttech.lighthouse.data.db.HiddenEntity
import io.cttech.lighthouse.data.db.LibraryDao
import io.cttech.lighthouse.data.db.PlayEntity
import io.cttech.lighthouse.data.db.SessionEntity
import io.cttech.lighthouse.data.db.SourceEntity
import io.cttech.lighthouse.metadata.GameInfoStore
import io.cttech.lighthouse.system.AppSettings
import io.cttech.lighthouse.theme.Wallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Backup and restore: one zip in Lighthouse/backups/ on internal storage with everything the user set up (see
 * [BackupData]), and their own wallpaper. Copy it to an SD card or another device and restore it there: games are
 * matched by platform and file name ([KeyMatcher]), so it doesn't matter where the games sit on the new device.
 *
 * Backups are listed from Lighthouse/backups/ on every storage volume and from Download/.
 */
class Backups(
    private val context: Context,
    private val dao: LibraryDao,
    private val settings: AppSettings,
    private val gameInfo: GameInfoStore,
    private val storageRoots: () -> List<File>,
    private val hasStorageAccess: () -> Boolean,
    private val art: ArtStore = ArtStore(context),
) {
    private val coversDir = File(context.filesDir, "covers")
    private val wallpapers = Wallpapers(context)
    private val lock = Mutex()

    /** A backup file found on the device, with its header read. */
    data class Found(
        val file: File, val createdAt: Long, val device: String, val appVersion: String, val summary: String, val automatic: Boolean,
        /** Made by a newer Lighthouse, in a format this one can't read. */
        val newer: Boolean = false,
    ) {
        /** Saved by Lighthouse itself just before a restore replaced the setup. */
        val beforeRestore: Boolean get() = file.name.endsWith("-$BEFORE_RESTORE.zip")

        /** " · weekly", " · before a restore", or nothing for one you made. */
        val kindLabel: String get() = when { automatic -> " · weekly"; beforeRestore -> " · before a restore"; else -> "" }
    }

    /** What a restore did. [missing]: games in the backup that aren't on this device (their data is kept for later). */
    data class Restored(
        val games: Int, val missing: Int,
        /** Parts that couldn't be restored ("game info"); everything else was. */
        val failed: List<String> = emptyList(),
    )

    /** The current setup couldn't be saved first, so the restore didn't start. */
    class SafetyBackupFailed(cause: Throwable) : Exception("your current setup couldn't be backed up first (${cause.message ?: cause.javaClass.simpleName}). Is the storage full?", cause)

    /** Where new backups go: Lighthouse/backups/ on internal storage, or Lighthouse's own folder without storage access. */
    fun folder(): File =
        if (hasStorageAccess()) File(Environment.getExternalStorageDirectory(), "Lighthouse/backups")
        else File(context.getExternalFilesDir(null) ?: context.filesDir, "backups")

    /** Saves a backup now and returns its file. [kind] goes in the name: "auto", "before-restore", or null for one you asked for. */
    suspend fun backUp(kind: String? = null): File = withContext(Dispatchers.IO) {
        lock.withLock { write(kind) }
    }

    private suspend fun write(kind: String?): File {
        val now = System.currentTimeMillis()
        val covers = dao.covers()
        val data = BackupData(
            appVersion = BuildConfig.VERSION_NAME,
            createdAt = now,
            device = listOf(Build.MANUFACTURER, Build.MODEL).distinct().joinToString(" ").trim(),
            settings = settings.exportForBackup(),
            favourites = dao.favourites().map { BackupData.Favourite(it.gameKey, it.addedAt) },
            plays = dao.plays().map { BackupData.Play(it.gameKey, it.lastPlayedAt, it.launchCount) },
            sessions = dao.sessions().map { BackupData.Session(it.gameKey, it.packageName, it.startedAt, it.endedAt, it.playedMs) },
            covers = covers.map { c ->
                val file = File(c.path).takeIf { c.path.isNotEmpty() && it.isFile }
                BackupData.Cover(c.gameKey, file?.name, c.source, c.updatedAt)
            },
            hidden = dao.hiddenItems().map { BackupData.Hidden(it.gameKey, it.hiddenAt) },
            collections = dao.collectionItems().groupBy { it.collectionId }.let { items ->
                dao.collections().map { c -> BackupData.Collection(c.id, c.name, c.createdAt, items[c.id].orEmpty().map { BackupData.Collection.Item(it.gameKey, it.addedAt) }) }
            },
            folders = dao.sources().filter { !it.autoDetected || it.ignored }.map { BackupData.Folder(it.platformId, it.path, it.autoDetected, it.ignored) },
            typedNames = gameInfo.typedNames(),
            descriptions = gameInfo.ownDescriptions(),
        )
        val dir = folder().apply { mkdirs() }
        val name = "Lighthouse-backup-${SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(Date(now))}${kind?.let { "-$it" }.orEmpty()}.zip"
        val out = File(dir, name)
        val partial = File(dir, "$name.part")
        // Left by a backup that was cut off (Lighthouse killed halfway).
        dir.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith(".zip.part") }?.forEach { it.delete() }
        try {
            writeZip(partial, data, covers, art.backupFiles())
            // Written in full before it gets its real name, so a backup that's listed is never half written.
            if (!partial.renameTo(out)) error("Couldn't save $out")
        } finally {
            partial.delete()
        }
        settings.markBackedUp(now)
        if (kind == AUTO) prune(dir)
        return out
    }

    private fun writeZip(to: File, data: BackupData, covers: List<CoverEntity>, artFiles: Map<String, File>) {
        ZipOutputStream(to.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(data.toJson().toString(1).toByteArray()); zip.closeEntry()
            for (c in covers) {
                val f = File(c.path).takeIf { c.path.isNotEmpty() && it.isFile } ?: continue
                zip.putNextEntry(ZipEntry("covers/${f.name}")); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
            for (f in gameInfo.backupFiles()) {
                zip.putNextEntry(ZipEntry("gameinfo/${f.name}")); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
            for ((path, f) in artFiles) {
                if (!f.isFile) continue // replaced meanwhile by a newer look
                zip.putNextEntry(ZipEntry("$ART$path")); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
            wallpapers.file(settings.wallpaperFile)?.let { f ->
                zip.putNextEntry(ZipEntry("$WALLPAPER${f.name}")); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
    }

    /** Automatic backups: the newest [KEEP_AUTO] stay; ones you made yourself are never deleted. */
    private fun prune(dir: File) {
        dir.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith("-$AUTO.zip") }.orEmpty()
            .sortedByDescending { it.name }.drop(KEEP_AUTO).forEach { it.delete() }
    }

    /** Weekly automatic backup, if it's on and due. Called when Lighthouse comes back to the front. */
    suspend fun backUpIfDue(): Unit = withContext(Dispatchers.IO) {
        lock.withLock { // checked inside: two quick returns to Lighthouse make one backup
            val now = System.currentTimeMillis()
            if (!settings.autoBackup || now - settings.lastBackupAt < WEEK || now - lastFailedAt < RETRY_AFTER) return@withLock
            runCatching { write(AUTO) }.onFailure { lastFailedAt = now; Log.w(TAG, "automatic backup failed", it) }
        }
    }

    /** When the weekly backup last failed: it isn't tried again on every return to Lighthouse. */
    private var lastFailedAt = 0L

    /** Every backup on the device, newest first. */
    suspend fun list(): List<Found> = withContext(Dispatchers.IO) {
        val dirs = storageRoots().flatMap { listOf(File(it, "Lighthouse/backups"), File(it, Environment.DIRECTORY_DOWNLOADS)) } + folder()
        dirs.distinctBy { it.absolutePath }
            .flatMap { d -> d.listFiles { f -> f.isFile && f.name.startsWith(PREFIX) && f.name.endsWith(".zip") }.orEmpty().toList() }
            .distinctBy { it.canonicalPath }
            .mapNotNull { f ->
                val auto = f.name.endsWith("-$AUTO.zip")
                try {
                    read(f).let { d -> Found(f, d.createdAt, d.device, d.appVersion, d.summary(), auto) }
                } catch (e: NewerBackup) {
                    Found(f, f.lastModified(), "", e.appVersion, "Made by Lighthouse ${e.appVersion}: update Lighthouse to restore it", auto, newer = true)
                } catch (e: Exception) {
                    Log.w(TAG, "unreadable backup ${f.name}", e); null
                }
            }
            .sortedByDescending { it.createdAt }
    }

    private fun read(file: File): BackupData = ZipFile(file).use { zip ->
        val entry = zip.getEntry(MANIFEST) ?: error("not a Lighthouse backup")
        val data = BackupData.fromJson(JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() }))
        if (data.format > BackupData.FORMAT) throw NewerBackup(data.appVersion)
        data
    }

    /** The backup is from a newer Lighthouse than this one: update first. */
    class NewerBackup(val appVersion: String) : Exception("made by Lighthouse $appVersion")

    /**
     * Replaces this device's settings, favourites, collections, hidden items, play time, emulator choices, covers and
     * game info with [file]'s. A backup of the current state is saved first ("before-restore"), so a restore can be
     * undone. Lighthouse should restart afterwards (RestartActivity) so everything is read again.
     */
    suspend fun restore(file: File): Restored = withContext(Dispatchers.IO) {
        lock.withLock {
            val data = read(file)
            // Nothing to lose on a fresh install (restoring from setup): no backup of an empty setup cluttering the list.
            val builtUp = dao.favourites().isNotEmpty() || dao.plays().isNotEmpty() || dao.collections().isNotEmpty() || dao.hiddenItems().isNotEmpty()
            if (builtUp) runCatching { write(BEFORE_RESTORE) }.onFailure { throw SafetyBackupFailed(it) }
            val matcher = KeyMatcher(dao.allGames().map { it.key })
            val key = matcher::map

            // Cover images first: a restore that stops here leaves only unused files behind.
            coversDir.mkdirs()
            val images = HashMap<String, String>()
            ZipFile(file).use { zip ->
                for (c in data.covers) {
                    val name = c.file?.substringAfterLast('/')?.takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: continue
                    val entry = zip.getEntry("covers/$name") ?: continue
                    val out = File(coversDir, name)
                    zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                    images[name] = out.absolutePath
                }
            }
            dao.restore(
                favourites = data.favourites.map { FavouriteEntity(key(it.game), it.addedAt) },
                plays = data.plays.map { PlayEntity(key(it.game), it.lastPlayedAt, it.launchCount) },
                sessions = data.sessions.map { SessionEntity(gameKey = key(it.game), packageName = it.packageName, startedAt = it.startedAt, endedAt = it.endedAt ?: it.startedAt, playedMs = it.playedMs) },
                covers = data.covers.mapNotNull { c ->
                    val path = if (c.file == null) "" else images[c.file.substringAfterLast('/')] ?: return@mapNotNull null
                    CoverEntity(key(c.game), path, c.source, c.updatedAt)
                },
                hidden = data.hidden.map { HiddenEntity(key(it.game), it.hiddenAt) },
                collections = data.collections.map { CollectionEntity(it.id, it.name, it.createdAt) },
                items = data.collections.flatMap { c -> c.items.map { CollectionItemEntity(c.id, key(it.game), it.addedAt) } },
            )
            // Images no cover uses any more (the ones replaced by the restore).
            val used = dao.covers().map { it.path }.toSet()
            coversDir.listFiles()?.filter { it.absolutePath !in used }?.forEach { it.delete() }

            // The library is replaced from here on, so one part failing doesn't stop the rest; it's named afterwards.
            val failed = mutableListOf<String>()
            suspend fun part(name: String, restore: suspend () -> Unit) {
                runCatching { restore() }.onFailure { Log.w(TAG, "restoring $name failed", it); failed += name }
            }
            part("folders") { restoreFolders(data.folders) }
            part("game info") {
                ZipFile(file).use { zip ->
                    val files = zip.entries().asSequence().filter { it.name.startsWith("gameinfo/") && !it.isDirectory }
                        .associate { e -> e.name.substringAfterLast('/') to { zip.getInputStream(e) } }
                    gameInfo.restore(data.typedNames, files, data.descriptions, key)
                }
            }
            part("game art") {
                ZipFile(file).use { zip ->
                    val files = zip.entries().asSequence().filter { it.name.startsWith(ART) && !it.isDirectory }
                        .associate { e -> e.name.removePrefix(ART) to { zip.getInputStream(e) } }
                    // None in it (from before 0.6.0): what this device has already found stays.
                    if (files.isNotEmpty()) art.restore(files, key)
                }
            }
            part("wallpaper") { restoreWallpaper(file) }
            part("settings") { settings.importFromBackup(data.settings, key) }

            val games = data.gameKeys()
            Restored(games.size, matcher.unmatched(games).size, failed)
        }
    }

    /** The backup's own wallpaper replaces this device's (none in it: none here either; the setting says the same). */
    private fun restoreWallpaper(file: File) {
        var kept: String? = null
        ZipFile(file).use { zip ->
            val entry = zip.entries().asSequence().firstOrNull { it.name.startsWith(WALLPAPER) && !it.isDirectory } ?: return@use
            val name = entry.name.substringAfterLast('/').takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: return@use
            wallpapers.dir.mkdirs()
            zip.getInputStream(entry).use { input -> File(wallpapers.dir, name).outputStream().use { input.copyTo(it) } }
            kept = name
        }
        wallpapers.keepOnly(kept)
    }

    /** Folders added by hand or removed from detection, wherever they are on this device's storage. Existing ones stay. */
    private suspend fun restoreFolders(folders: List<BackupData.Folder>) {
        val roots = storageRoots().map { it.absolutePath }
        for (f in folders) {
            val path = relocateFolder(f.path, roots) { File(it).isDirectory } ?: continue
            val existing = dao.sourceByPath(path)
            if (existing == null) dao.insertSources(listOf(SourceEntity(platformId = f.platformId, path = path, autoDetected = f.autoDetected, ignored = f.ignored)))
            else if (f.ignored && !existing.ignored) dao.updateSource(existing.copy(ignored = true))
        }
    }

    companion object {
        private const val TAG = "LighthouseBackup"
        private const val MANIFEST = "backup.json"
        private const val WALLPAPER = "wallpaper/"
        private const val ART = "art/"
        private const val PREFIX = "Lighthouse-backup-"
        const val AUTO = "auto"
        const val BEFORE_RESTORE = "before-restore"
        private const val KEEP_AUTO = 4
        private const val RETRY_AFTER = 6L * 60 * 60 * 1000
        private const val WEEK = 7L * 24 * 60 * 60 * 1000
    }
}
