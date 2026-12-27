package io.cttech.lighthouse.library

import io.cttech.lighthouse.system.readBounded
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * PS3 games kept as a folder of files rather than one image. Every one's program is called EBOOT.BIN, so the game is
 * its folder, named by the PARAM.SFO inside:
 * - a disc copy, `<game>/PS3_GAME/PARAM.SFO` (a collection's other games are beside it, in PS3_GM01, PS3_GM02...);
 * - an installed game, `<game>/PARAM.SFO` with `<game>/USRDIR`.
 */
object Ps3Folder {
    /** [title] is null when PARAM.SFO doesn't say. */
    data class Game(val dir: File, val title: String?)

    /** The files a game runs from: big, and nothing in there is another game. */
    const val DATA_DIR = "USRDIR"

    private val otherGame = Regex("PS3_GM\\d{2}")
    private const val MAX_SFO_BYTES = 256 * 1024
    private const val STRING = 0x0204

    /**
     * The games [dir] is, given what's in it. Null when it isn't a game's folder; empty when it only holds a game's
     * update or installed data, which can't be started.
     */
    fun games(dir: File, entries: Array<File>): List<Game>? {
        fun child(name: String) = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        child("PS3_GAME")?.let(::sfoIn)?.let { sfo ->
            // The emulator only knows the others by these exact names.
            val others = entries.filter { otherGame.matches(it.name) }.sortedBy { it.name }
                .mapNotNull { d -> sfoIn(d)?.let { Game(d, titleOf(read(it))) } }
            return listOf(Game(dir, titleOf(read(sfo)))) + others
        }
        if (child(DATA_DIR)?.isDirectory != true) return null
        val sfo = read(child("PARAM.SFO")?.takeIf { it.isFile } ?: return null)
        return if (sfo["CATEGORY"] == "GD") emptyList() else listOf(Game(dir, titleOf(sfo)))
    }

    private fun sfoIn(dir: File): File? = dir.listFiles()?.firstOrNull { it.name.equals("PARAM.SFO", ignoreCase = true) && it.isFile }

    private fun titleOf(sfo: Map<String, String>): String? =
        sfo["TITLE"]?.replace(Regex("[™®©]"), "")?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null }

    private fun read(file: File): Map<String, String> =
        runCatching { file.readBounded(MAX_SFO_BYTES)?.let(::strings) }.getOrNull().orEmpty()

    /** The text values of a PARAM.SFO; empty for anything that isn't one, or is cut short. */
    internal fun strings(bytes: ByteArray): Map<String, String> = runCatching {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (b.getInt(0) != 0x46535000) return emptyMap() // "\0PSF"
        val keys = b.getInt(8)
        val data = b.getInt(12)
        (0 until b.getInt(16)).mapNotNull { i ->
            val entry = 20 + i * 16
            if (b.getShort(entry + 2).toInt() != STRING) return@mapNotNull null
            bytes.text(keys + (b.getShort(entry).toInt() and 0xFFFF), bytes.size) to bytes.text(data + b.getInt(entry + 12), b.getInt(entry + 4))
        }.toMap()
    }.getOrDefault(emptyMap())

    /** Text from [start] to the first zero byte, at most [max] bytes. */
    private fun ByteArray.text(start: Int, max: Int): String {
        val limit = minOf(size.toLong(), start.toLong() + max).toInt()
        var end = start
        while (end < limit && this[end] != 0.toByte()) end++
        return String(this, start, end - start, Charsets.UTF_8)
    }
}

/** What a game's file is called, without its type. A folder has no type: "Disc v1.02" is all name. */
val File.romName: String get() = if (isDirectory) name else nameWithoutExtension
