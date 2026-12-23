package io.cttech.lighthouse.theme

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import io.cttech.lighthouse.system.readBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The user's own wallpaper (Settings → Appearance → Your touches). Whatever they pick, from the photo picker or from
 * Lighthouse/wallpapers/ on their storage, is copied into Lighthouse's own files, so it stays when the card is taken
 * out and goes into backups. Only one is kept; the setting holds its file name ([AppSettings.wallpaperFile]).
 */
class Wallpapers(private val context: Context) {
    val dir = File(context.filesDir, DIR)

    /** The wallpaper called [name] in Lighthouse's files, if it's still there. */
    fun file(name: String?): File? = name?.takeIf { it.isNotEmpty() }?.let { File(dir, it) }?.takeIf { it.isFile }

    /** Images in Lighthouse/wallpapers/ on any storage volume, for choosing with the controller. */
    fun found(storageRoots: List<File>): List<File> = storageRoots.flatMap { root ->
        File(root, "Lighthouse/wallpapers").listFiles { f -> f.isFile && f.extension.lowercase() in EXTENSIONS }.orEmpty().toList()
    }.sortedBy { it.name.lowercase() }

    /** Copies the picked image in; returns its file name, or null if it isn't an image (or is over 20 MB). */
    suspend fun import(uri: Uri): String? = withContext(Dispatchers.IO) {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBounded() } }.getOrNull()
        val ext = context.contentResolver.getType(uri)?.substringAfter("image/", "")?.takeIf { it in EXTENSIONS }
        save(bytes ?: return@withContext null, ext ?: "img")
    }

    suspend fun import(file: File): String? = withContext(Dispatchers.IO) {
        save(runCatching { file.readBounded() }.getOrNull() ?: return@withContext null, file.extension.lowercase())
    }

    private fun save(bytes: ByteArray, ext: String): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // A new name each time, so image caches never show the previous picture.
        val name = "wallpaper-${System.currentTimeMillis()}.$ext"
        val saved = runCatching { dir.mkdirs(); File(dir, name).writeBytes(bytes) }
            .onFailure { Log.w(TAG, "couldn't save the wallpaper", it); File(dir, name).delete() } // the storage is full, say
        if (saved.isFailure) return null
        keepOnly(name)
        return name
    }

    /** Deletes every wallpaper but [name] (null: all of them). */
    fun keepOnly(name: String?) {
        dir.listFiles()?.filter { it.name != name }?.forEach { it.delete() }
    }

    /**
     * Writes [theme] (the current theme with the user's touches) as a theme of their own in Lighthouse/themes/ under
     * [root], with every background it uses copied beside it. Returns the new theme's id, or null if it couldn't.
     */
    suspend fun saveAsTheme(theme: LhTheme, name: String, root: File, taken: Set<String>): String? = withContext(Dispatchers.IO) {
        runCatching {
            val (id, shownName) = newThemeId(name, taken)
            val folder = File(root, "Lighthouse/themes/$id").apply { mkdirs() }
            val files = HashMap<String, String>()
            for (model in theme.backgrounds.values.distinct()) {
                val asset = model.removePrefix(ASSET_PREFIX).takeIf { it != model }
                // Theme images keep their names (unique within a theme); the user's own wallpaper is just "wallpaper".
                val fileName = if (File(model).parentFile == dir) "wallpaper.${File(model).extension}" else model.substringAfterLast('/')
                val input = if (asset != null) context.assets.open(asset) else File(model).inputStream()
                input.use { i -> File(folder, fileName).outputStream().use { i.copyTo(it) } }
                files[model] = fileName
            }
            File(folder, "theme.json").writeText(themeJson(theme, id, shownName, files).toString(2))
            id
        }.onFailure { Log.w(TAG, "couldn't save theme $name", it) }.getOrNull()
    }

    companion object {
        private const val TAG = "LighthouseWallpaper"
        const val DIR = "wallpaper"
        private const val ASSET_PREFIX = "file:///android_asset/"
        val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    }
}
