package io.cttech.lighthouse.library

import java.io.File

/** One disc of a game; [label] is "Disc 1". */
data class Disc(val label: String, val file: File)

/**
 * The discs of a game that has no playlist: the library shows them as one card (its first disc), and playing it asks
 * which one. Told from the file names, "Final Fantasy VIII (USA) (Disc 2).chd", as No-Intro and Redump write them.
 */
object Discs {
    private val tag = Regex("""\s*[(\[](?:disc|disk|cd)\s*(\d{1,2}|[a-d])\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    /**
     * Every disc of the game [rom] belongs to, in order; empty when it's the only one, or isn't a disc. Looks beside it,
     * and when each disc has a folder of its own, in those.
     */
    fun of(rom: File): List<Disc> {
        val (game, _) = split(rom.nameWithoutExtension) ?: return emptyList()
        val folder = rom.parentFile ?: return emptyList()
        val folders = listOf(folder) + split(folder.name)?.let { (name, _) ->
            folder.parentFile?.listFiles().orEmpty().filter { it != folder && split(it.name)?.first == name && it.isDirectory }
        }.orEmpty()
        return folders.flatMap { it.list().orEmpty().map { name -> File(it, name) } }
            .filter { it.extension.equals(rom.extension, ignoreCase = true) && !it.name.startsWith(".") }
            .mapNotNull { f -> split(f.nameWithoutExtension)?.takeIf { it.first == game }?.let { it.second to f } }
            // Two files for one disc (a revision, say): the one the card stands for, else the first.
            .groupBy({ it.first }, { it.second })
            .map { (number, files) -> Disc("Disc ${number.uppercase()}", files.firstOrNull { it == rom } ?: files.minBy { it.name.lowercase() }) }
            .sortedWith(compareBy({ it.label.length }, { it.label }))
            .takeIf { it.size > 1 }.orEmpty()
    }

    /** The name before the disc tag (region included, so a USA game isn't offered a Japanese disc) and the disc's number. */
    private fun split(name: String): Pair<String, String>? = tag.find(name)?.let { name.substring(0, it.range.first).trim().lowercase() to it.groupValues[1].trimStart('0').lowercase() }
}
