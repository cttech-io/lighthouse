package io.cttech.lighthouse.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.math.roundToInt

/** A game's artwork besides its cover, as image files on the device. */
data class GameArt(
    /** Wide art made to sit behind things (Steam's or SteamGridDB's "hero"). */
    val background: String? = null,
    /** The title as a transparent picture, trimmed to what's drawn. */
    val logo: String? = null,
    /** How light the logo is, 0 (black) to 1 (white), so it isn't drawn on a background it would vanish into. */
    val logoLightness: Float = 1f,
    val screenshots: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = background == null && logo == null && screenshots.isEmpty()
    /** What to show large: the background, else the game itself. */
    val wide: String? get() = background ?: screenshots.firstOrNull()
    internal val pieces: Int get() = listOfNotNull(background, logo).size + screenshots.size
}

/** Downloaded images, not yet checked or stored. */
class RawArt(val background: ByteArray? = null, val logo: ByteArray? = null, val screenshots: List<ByteArray> = emptyList()) {
    val isEmpty: Boolean get() = background == null && logo == null && screenshots.isEmpty()
}

/**
 * Where [GameArt] is kept: filesDir/art/<folder>/, one folder per game, and `index.tsv` saying whose each is (an empty
 * folder name: looked, nothing found). A folder is never changed once written, so image caches can't show old art.
 */
class ArtStore(context: Context) {
    private val dir = File(context.filesDir, "art")
    private val indexFile = File(dir, INDEX)
    private val lock = Mutex()
    /** Game key -> its folder; "" for none found. Loaded on first use. */
    private var index: MutableMap<String, String>? = null

    private val _art = MutableStateFlow<Map<String, GameArt>>(emptyMap())
    /** Game key -> its artwork, for the games that have any. */
    val art: StateFlow<Map<String, GameArt>> = _art

    /** Call with [lock] held. */
    private fun entries(): MutableMap<String, String> = index ?: readIndex(indexFile.takeIf { it.isFile }?.readText().orEmpty()).also { map ->
        index = map
        _art.value = map.mapNotNull { (key, folder) -> read(folder)?.let { key to it } }.toMap()
    }

    suspend fun load(): Unit = withContext(Dispatchers.IO) { lock.withLock { entries() } }

    /** Every game looked up so far, found or not. */
    suspend fun keys(): Set<String> = withContext(Dispatchers.IO) { lock.withLock { entries().keys.toSet() } }

    /** Stores what was found for a game ("nothing" too, so it isn't asked about again). True when it has artwork now. */
    suspend fun save(key: String, raw: RawArt): Boolean = withContext(Dispatchers.IO) {
        val folder = if (raw.isEmpty) "" else newFolderName()
        val out = File(dir, folder)
        val written = folder.isNotEmpty() && try {
            write(out, raw)
        } catch (e: java.io.IOException) { // the storage is full: what was there stays
            out.deleteRecursively()
            throw e
        }
        if (folder.isNotEmpty() && !written) out.deleteRecursively()
        val found = if (written) read(folder) else null
        lock.withLock {
            val map = entries()
            // A second look that found less (a site was down) doesn't take anything away.
            if ((found?.pieces ?: 0) < (_art.value[key]?.pieces ?: 0)) {
                if (written) out.deleteRecursively()
                return@withLock
            }
            val before = map.put(key, if (found != null) folder else "")
            writeIndex(map)
            _art.update { if (found != null) it + (key to found) else it - key }
            if (!before.isNullOrEmpty()) File(dir, before).deleteRecursively()
        }
        _art.value.containsKey(key)
    }

    /** A game's file moved ([moves]: old key -> new key): its artwork goes along. */
    suspend fun moveKeys(moves: Map<String, String>): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val map = entries()
            var moved = false
            for ((old, new) in moves) {
                val folder = map.remove(old) ?: continue
                moved = true
                if (map[new].isNullOrEmpty()) map[new] = folder else if (folder.isNotEmpty()) File(dir, folder).deleteRecursively()
            }
            if (!moved) return@withLock
            writeIndex(map)
            _art.value = map.mapNotNull { (key, folder) -> read(folder)?.let { key to it } }.toMap()
        }
    }

    suspend fun deleteAll(): Unit = withContext(Dispatchers.IO) {
        lock.withLock { dir.deleteRecursively(); index = HashMap(); _art.value = emptyMap() }
    }

    /** Bytes on the device, for Settings. */
    suspend fun size(): Long = withContext(Dispatchers.IO) { dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    // --- Backup -------------------------------------------------------------------------------------

    /** The index and every image it names, as path in the backup -> file. */
    suspend fun backupFiles(): Map<String, File> = withContext(Dispatchers.IO) {
        lock.withLock {
            val folders = entries().values.filter { it.isNotEmpty() }
            if (!indexFile.isFile) emptyMap()
            else mapOf(INDEX to indexFile) + folders.flatMap { f -> File(dir, f).listFiles().orEmpty().map { "$f/${it.name}" to it } }
        }
    }

    /** Replaces everything here with a backup's [files] (from [backupFiles]), attached to this device's games by [mapKey]. */
    suspend fun restore(files: Map<String, () -> InputStream>, mapKey: (String) -> String): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            dir.deleteRecursively()
            dir.mkdirs()
            for ((path, open) in files) {
                val parts = path.split('/')
                if (parts.size != 2 || !FOLDER.matches(parts[0]) || !IMAGE.matches(parts[1])) continue
                val to = File(File(dir, parts[0]).apply { mkdirs() }, parts[1])
                open().use { input -> to.outputStream().use { input.copyTo(it) } }
            }
            val map = readIndex(files[INDEX]?.invoke()?.use { it.reader().readText() }.orEmpty())
                .filterValues { it.isEmpty() || File(dir, it).isDirectory }.mapKeysTo(HashMap()) { mapKey(it.key) }
            writeIndex(map)
            index = map
            _art.value = map.mapNotNull { (key, folder) -> read(folder)?.let { key to it } }.toMap()
        }
    }

    // --- Files --------------------------------------------------------------------------------------

    private fun writeIndex(map: Map<String, String>) {
        dir.mkdirs()
        val part = File(dir, "$INDEX.part")
        part.bufferedWriter().use { w -> map.forEach { (k, v) -> w.write("$k\t$v\n") } }
        if (!part.renameTo(indexFile)) throw java.io.IOException("couldn't replace $INDEX")
    }

    private fun read(folder: String): GameArt? {
        if (folder.isEmpty()) return null
        return parse(File(dir, folder).listFiles().orEmpty().filter { it.length() > 0 }.map { it.path }).takeUnless { it.isEmpty }
    }

    private fun newFolderName() = java.util.UUID.randomUUID().toString().replace("-", "").take(20)

    /** False when none of the images could be read. */
    private fun write(out: File, raw: RawArt): Boolean {
        out.mkdirs()
        var any = false
        fun put(name: String, format: Bitmap.CompressFormat, quality: Int, image: Bitmap) {
            File(out, name).outputStream().use { if (!image.compress(format, quality, it)) throw java.io.IOException("couldn't write $name") }
            image.recycle()
            any = true
        }
        raw.background?.let { decode(it, BACKGROUND_WIDTH) }?.let { put("background.jpg", Bitmap.CompressFormat.JPEG, 86, it) }
        raw.logo?.let { decode(it, LOGO_WIDTH) }?.let { trimmed(it) }?.let { (image, lightness) ->
            put("logo-${(lightness * 100).roundToInt()}.webp", Bitmap.CompressFormat.WEBP_LOSSLESS, 60, image)
        }
        raw.screenshots.take(MAX_SCREENSHOTS).forEachIndexed { i, bytes ->
            val shot = decode(bytes, SCREENSHOT_WIDTH) ?: return@forEachIndexed
            if (shot.width >= SMALL_SCREEN) put("screenshot-$i.jpg", Bitmap.CompressFormat.JPEG, 84, shot)
            else {
                // An old handheld's screen (240 × 160): whole pixels made bigger here stay crisp; stretched later they blur.
                val times = PIXELS_TO / shot.width.coerceAtLeast(1)
                val big = Bitmap.createScaledBitmap(shot, shot.width * times, shot.height * times, false)
                if (big !== shot) shot.recycle()
                put("screenshot-$i.png", Bitmap.CompressFormat.PNG, 100, big)
            }
        }
        return any
    }

    /** At most [width] wide; never enlarged. Null when it isn't an image. */
    private fun decode(bytes: ByteArray, width: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width) sample *= 2
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        if (image.width <= width) return image
        return Bitmap.createScaledBitmap(image, width, (image.height * width / image.width.toFloat()).roundToInt().coerceAtLeast(1), true)
            .also { if (it !== image) image.recycle() }
    }

    /** Without the empty margin around it, and how light it is; null when there's nothing in it, or no transparency (not a logo). */
    private fun trimmed(image: Bitmap): Pair<Bitmap, Float>? {
        val w = image.width
        val h = image.height
        val pixels = IntArray(w * h).also { image.getPixels(it, 0, w, 0, 0, w, h) }
        val box = LogoBox.of(pixels, w, h) ?: return null
        val cut = Bitmap.createBitmap(image, box.left, box.top, box.width, box.height)
        if (cut !== image) image.recycle()
        return cut to box.lightness
    }

    companion object {
        private const val INDEX = "index.tsv"
        private const val BACKGROUND_WIDTH = 1920
        private const val LOGO_WIDTH = 800
        private const val SCREENSHOT_WIDTH = 1280
        const val MAX_SCREENSHOTS = 4
        /** Narrower than this is an old handheld's own screen, pixel for pixel. */
        private const val SMALL_SCREEN = 321
        private const val PIXELS_TO = 960
        private val FOLDER = Regex("[0-9a-f]{20}")
        private val IMAGE = Regex("[a-z]+(-[0-9]{1,3})?\\.(jpg|png|webp)")
        private val NUMBER = Regex("-([0-9]+)\\.")

        internal fun readIndex(text: String): MutableMap<String, String> = HashMap<String, String>().also { map ->
            text.lineSequence().forEach { line ->
                val parts = line.split('\t', limit = 2)
                if (parts.size == 2 && parts[0].isNotEmpty() && (parts[1].isEmpty() || FOLDER.matches(parts[1]))) map[parts[0]] = parts[1]
            }
        }

        /** What a game's image files are, from their names. */
        internal fun parse(paths: List<String>): GameArt {
            fun name(p: String) = p.substringAfterLast('/')
            fun number(p: String) = NUMBER.find(name(p))?.groupValues?.get(1)?.toInt() ?: 0
            val logo = paths.firstOrNull { name(it).startsWith("logo") }
            return GameArt(
                background = paths.firstOrNull { name(it).startsWith("background") },
                logo = logo,
                logoLightness = logo?.let { number(it) / 100f } ?: 1f,
                screenshots = paths.filter { name(it).startsWith("screenshot") }.sortedBy(::number),
            )
        }
    }
}

/** The part of a transparent picture that's drawn on, and how light that is on average. */
internal data class LogoBox(val left: Int, val top: Int, val width: Int, val height: Int, val lightness: Float) {
    companion object {
        /** [pixels]: ARGB, row by row. Null when it's empty, or solid to its corners (a picture, not a logo). */
        fun of(pixels: IntArray, w: Int, h: Int): LogoBox? {
            var l = w; var t = h; var r = -1; var b = -1
            var light = 0.0
            var weight = 0.0
            for (y in 0 until h) for (x in 0 until w) {
                val p = pixels[y * w + x]
                val a = p ushr 24
                if (a < 24) continue
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
                light += a * (0.2126 * (p shr 16 and 0xFF) + 0.7152 * (p shr 8 and 0xFF) + 0.0722 * (p and 0xFF)) / 255.0
                weight += a
            }
            if (r < 0) return null
            val corners = listOf(0, w - 1, (h - 1) * w, h * w - 1)
            if (corners.all { pixels[it] ushr 24 > 230 }) return null
            return LogoBox(l, t, r - l + 1, b - t + 1, (light / weight).toFloat())
        }
    }
}
