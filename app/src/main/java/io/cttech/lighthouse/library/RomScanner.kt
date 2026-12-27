package io.cttech.lighthouse.library

import io.cttech.lighthouse.launch.RomCompanions
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

data class ScannedRom(
    val title: String,
    val sortKey: String,
    val path: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
)

/** Walks platform folders and returns one entry per game. Pure java.io, so it is unit-testable. */
object RomScanner {
    private const val MAX_DEPTH = 5
    /** Peanuts Native's game file: a Switch game rebuilt to run natively. */
    private const val NATIVE_BUILD = "nup"

    /** Folders that hold emulator support files, never games. Matched as whole words in the folder name. */
    private val skipDirWords = setOf("bios", "firmware", "keys", "mods", "mod", "saves", "save", "states", "cheats", "images", "covers", "update", "updates", "dlc")

    // Not at the very start of the name: "DLC Quest" is a game.
    private val switchUpdate = Regex("""\[v[1-9]\d*]|\bv[1-9]\d{3,}\b|(?<!^)\bupdate\b|(?<!^)\bdlc\b""", RegexOption.IGNORE_CASE)

    /** Tags that make a file a different game from the one it's named after, not another copy of it. */
    private val hackTag = Regex("""[(\[]([^)\]]*\b(?:hack|romhack|randomi[sz]ed|randomi[sz]er|nuzlocke|mod|modded)\b[^)\]]*)[)\]]""", RegexOption.IGNORE_CASE)

    fun scan(platform: PlatformDef, dirs: List<File>): List<ScannedRom> {
        val files = mutableListOf<Found>()
        for (dir in dirs) walk(platform, dir, 0, files)
        // The discs a playlist lists and the tracks a sheet lists are part of that game, not games of their own.
        val parts = files.map { it.file }.filter { it.extension.lowercase() in SHEETS }
            .flatMapTo(HashSet()) { sheet -> runCatching { RomCompanions.of(sheet) }.getOrDefault(emptyList()).map { it.path } }
        val roms = linkedMapOf<Pair<String, String>, ScannedRom>() // title and hack -> the first copy wins, unless a later one is preferred
        for ((f, size, modified, name) in files) {
            if (parts.isNotEmpty() && runCatching { f.canonicalPath }.getOrDefault(f.path) in parts) continue
            val title = TitleCleaner.clean(name)
            val sortKey = TitleCleaner.sortKey(title)
            val key = sortKey to hackTag.find(f.name)?.groupValues?.get(1)?.trim().orEmpty()
            val kept = roms[key]
            if (kept == null || preference(f) > preference(File(kept.path))) roms[key] = ScannedRom(title, sortKey, f.absolutePath, size, modified)
        }
        // A hack beside the game it's made from says which it is, so the two cards can be told apart.
        return roms.map { (key, rom) ->
            val (sortKey, hack) = key
            if (hack.isEmpty() || roms.keys.none { it.first == sortKey && it != key }) rom
            else "${rom.title} ($hack)".let { rom.copy(title = it, sortKey = TitleCleaner.sortKey(it)) }
        }.sortedBy { it.sortKey }
    }

    /**
     * Which of a game's files its card plays: Peanuts Native's build before the dump it was made from, and a playlist
     * before its discs (so every disc can be reached).
     */
    private fun preference(f: File) = when (f.extension.lowercase()) { NATIVE_BUILD -> 2; "m3u" -> 1; else -> 0 }

    private val SHEETS = setOf("m3u", "cue")

    /** [name] is what the title is made from, with a file type at the end. */
    private data class Found(val file: File, val size: Long, val modified: Long, val name: String = file.name)

    private fun walk(platform: PlatformDef, dir: File, depth: Int, out: MutableList<Found>) {
        if (depth > MAX_DEPTH) return
        val entries = dir.listFiles() ?: return
        if (platform.folderGames) Ps3Folder.games(dir, entries)?.let { games ->
            // No size: adding up a game's thousands of files would take longer than the rest of the scan.
            games.mapTo(out) { Found(it.dir, 0, it.dir.lastModified(), "${it.title ?: it.dir.name}.ps3") }
            return
        }
        val names = entries.mapTo(HashSet()) { it.name.lowercase() }
        for (f in entries.sortedBy { it.name.lowercase() }) {
            if (f.name.startsWith(".")) continue
            // One look at each file for all of it: on shared storage each costs milliseconds, and a library has thousands.
            val about = runCatching { Files.readAttributes(f.toPath(), BasicFileAttributes::class.java) }.getOrNull() ?: continue
            if (about.isDirectory) {
                if (!isSkippedDir(f.name)) walk(platform, f, depth + 1, out)
                continue
            }
            val ext = f.extension.lowercase()
            if (ext !in platform.extensions) continue
            // A .nup is always a whole game, its update inside: "[v<version>]" in its name isn't a separate update.
            if (platform.skipUpdatesAndDlc && ext != NATIVE_BUILD && switchUpdate.containsMatchIn(f.name)) continue
            // A .bin with a matching .cue is a track of that disc, not a game of its own.
            if (ext == "bin" && "${f.nameWithoutExtension.lowercase()}.cue" in names) continue
            out += Found(f, about.size(), about.lastModifiedTime().toMillis())
        }
    }

    internal fun isSkippedDir(name: String): Boolean {
        val words = name.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() }
        return words.any { it in skipDirWords }
    }
}
