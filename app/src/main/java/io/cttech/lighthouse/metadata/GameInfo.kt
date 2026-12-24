package io.cttech.lighthouse.metadata

import io.cttech.lighthouse.library.TitleCleaner
import java.io.BufferedReader
import java.io.Writer

/** What the libretro database knows about one game. [name] is its No-Intro / Redump name, e.g. "Advance Wars (USA)". */
data class GameInfo(
    val name: String,
    val romName: String? = null,
    val serial: String? = null,
    val region: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val month: Int? = null,
    val developer: String? = null,
    val publisher: String? = null,
    /** Most players at once. */
    val players: Int? = null,
    val franchise: String? = null,
    val description: String? = null,
    /** Where it came from: [SOURCE_LIBRETRO], [SOURCE_STEAM] or [SOURCE_WIKIPEDIA] (for the credit line). */
    val source: String = SOURCE_LIBRETRO,
) {
    /** True when there's something to show beyond the name. */
    val hasDetails: Boolean
        get() = listOf(genre, developer, publisher, franchise, description).any { !it.isNullOrBlank() } || year != null || players != null

    /** Fills in what this entry lacks from [other] (the same game under another region's name). */
    fun fillFrom(other: GameInfo) = copy(
        genre = genre ?: other.genre,
        year = year ?: other.year,
        month = if (year == null) other.month else month,
        developer = developer ?: other.developer,
        publisher = publisher ?: other.publisher,
        players = players ?: other.players,
        franchise = franchise ?: other.franchise,
        description = description ?: other.description,
    )

    /** True when the description is missing or was cut short ("…exploration..."), so another source's is worth having. */
    val needsDescription: Boolean get() = description == null || description.isTruncated()

    /**
     * This entry with [other]'s description (and anything else this one lacks), credited to both sources;
     * null if [other] has no description to give.
     */
    fun withDescriptionFrom(other: GameInfo?): GameInfo? {
        val text = other?.description ?: return null
        return copy(description = text, source = "$source,${other.source}").fillFrom(other)
    }

    /** This entry with the description the user wrote for the game, in place of any other. */
    fun withOwnDescription(text: String) = copy(description = text, source = "$source,$SOURCE_OWN")

    /** "1 player", "Up to 4 players". */
    val playersText: String? get() = players?.takeIf { it > 0 }?.let { if (it == 1) "1 player" else "Up to $it players" }

    fun toLine(): String = listOf(
        name, romName, serial, region, genre, year?.toString(), month?.toString(), developer, publisher,
        players?.toString(), franchise, description, source,
    ).joinToString("\t") { escape(it.orEmpty()) }

    companion object {
        // A release name in a region tag: "Grand Theft Auto - Vice City Stories (USA) (v1.03)".
        private val NAME_LIKE = Regex(
            """^[^.!?]{1,200}\((?:[^)]*\b(?:USA|Europe|Japan|World|Asia|Korea|China|Taiwan|Australia|Germany|France|Spain|Italy|UK|Brazil|Canada|Netherlands|Sweden|Russia)\b[^)]*)\)(?:\s*[(\[][^)\]]*[)\]])*\s*$""",
        )

        /**
         * The libretro database's "description" is often just the game's release name (almost every PSP entry, many
         * GBA, SNES and DS ones), or a cut-off first line ("STORY:"). Neither is a description: drop it, so the details
         * page fetches a real one instead.
         * Checked on reading too, so databases downloaded before this check are cleaned as well.
         */
        internal fun realDescription(name: String, description: String?): String? =
            description?.trim()?.takeIf { it.length >= MIN_DESCRIPTION && !it.endsWith(":") && it != name && !NAME_LIKE.matches(it) }

        // Shorter "descriptions" in the database are the first line of a longer text, cut off ("STORY:", "PLOT:",
        // "The PSX game includes:", "16, May 1886"), so Wikipedia's is better.
        private const val MIN_DESCRIPTION = 40

        const val SOURCE_LIBRETRO = "libretro"
        const val SOURCE_STEAM = "steam"
        const val SOURCE_WIKIPEDIA = "wikipedia"
        /** The description was written by the user; alone, nothing else is known about the game. */
        const val SOURCE_OWN = "own"

        /** The credit line for a [source], e.g. "libretro,wikipedia" (facts from the first, description from the last). */
        fun credit(source: String): String {
            val parts = source.split(',')
            val facts = when (parts.first()) {
                SOURCE_OWN -> return "Description added by you"
                SOURCE_STEAM -> "Steam store"
                SOURCE_WIKIPEDIA -> "Wikipedia (CC BY-SA 4.0) and Wikidata"
                else -> "libretro database (CC BY-SA 4.0)"
            }
            return "Game info: $facts" + when {
                SOURCE_OWN in parts -> ". Description added by you"
                SOURCE_WIKIPEDIA in parts.drop(1) -> ", description from Wikipedia (CC BY-SA 4.0)"
                else -> ""
            }
        }

        /** From one .rdb record; null when it has no name or nothing worth showing. */
        fun fromRecord(r: Map<String, Any>): GameInfo? {
            fun s(k: String) = (r[k] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            fun n(k: String) = (r[k] as? Long)?.toInt()?.takeIf { it > 0 }
            val name = s("name") ?: return null
            return GameInfo(
                name = name,
                romName = s("rom_name"),
                serial = s("serial"),
                region = s("region"),
                genre = s("genre"),
                year = n("releaseyear")?.takeIf { it in 1950..2100 },
                month = n("releasemonth")?.takeIf { it in 1..12 },
                developer = s("developer"),
                publisher = s("publisher"),
                players = n("users")?.takeIf { it <= 64 },
                franchise = s("franchise"),
                description = realDescription(name, s("description")),
            ).takeIf { it.hasDetails }
        }

        fun fromLine(line: String): GameInfo? {
            val f = line.split('\t').map(::unescape)
            if (f.size < 12 || f[0].isEmpty()) return null
            fun o(i: Int) = f[i].ifEmpty { null }
            return GameInfo(
                name = f[0], romName = o(1), serial = o(2), region = o(3), genre = o(4),
                year = o(5)?.toIntOrNull(), month = o(6)?.toIntOrNull(), developer = o(7), publisher = o(8),
                players = o(9)?.toIntOrNull(), franchise = o(10), description = realDescription(f[0], o(11)),
                source = f.getOrNull(12)?.ifEmpty { null } ?: SOURCE_LIBRETRO,
            )
        }

        internal fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "").replace("\n", "\\n")

        internal fun unescape(s: String): String {
            if ('\\' !in s) return s
            val out = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (s[i + 1]) { 't' -> out.append('\t'); 'n' -> out.append('\n'); else -> out.append(s[i + 1]) }
                    i += 2
                } else { out.append(c); i++ }
            }
            return out.toString()
        }
    }
}

/**
 * One platform's entries, looked up by a game's file name and title. Order of trust: the exact file name
 * (No-Intro / Redump sets match it), then a disc serial in the file name (SLUS-20062), then the cleaned title,
 * preferring the file's own region. Whatever the match lacks is filled in from the same game's other regions.
 */
class GameInfoIndex(entries: List<GameInfo>) {
    private val byName = HashMap<String, GameInfo>()
    private val byRomName = HashMap<String, GameInfo>()
    private val bySerial = HashMap<String, GameInfo>()
    private val byTitle = HashMap<String, MutableList<GameInfo>>()
    private val byLoose = HashMap<String, MutableList<GameInfo>>()

    val size = entries.size

    init {
        for (e in entries) {
            byName.putIfAbsent(e.name.lowercase(), e)
            // Hacks and translations list the original ROM's file name, so they mustn't claim it.
            if (!isOddity(e.name)) e.romName?.let { byRomName.putIfAbsent(it.substringBeforeLast('.').lowercase(), e) }
            e.serial?.let { s -> SERIAL.find(s.uppercase())?.let { bySerial.putIfAbsent(serialKey(it), e) } }
            byTitle.getOrPut(titleKey(e.name)) { mutableListOf() } += e
            byLoose.getOrPut(looseKey(titleKey(e.name))) { mutableListOf() } += e
        }
    }

    /** [fileName] is the ROM's file name, extension included (null for apps); [title] the name Lighthouse shows. */
    fun find(fileName: String?, title: String): GameInfo? {
        val base = fileName?.substringBeforeLast('.')
        val exact = base?.let { byName[it.lowercase()] ?: byRomName[it.lowercase()] }
            ?: base?.let { b -> SERIAL.findAll(b.uppercase()).firstNotNullOfOrNull { m -> bySerial[serialKey(m)] } }
        val regions = base?.let(::regionsOf).orEmpty()
        val key = exact?.let { titleKey(it.name) }
        val siblings = key?.let { byTitle[it] }
            ?: base?.let { byTitle[titleKey(it)] }
            ?: byTitle[TitleCleaner.sortKey(title)]
            ?: base?.let { byLoose[looseKey(titleKey(it))] }
            ?: byLoose[looseKey(TitleCleaner.sortKey(title))]
            ?: return exact
        val ranked = siblings.sortedWith(
            compareBy({ if (isOddity(it.name)) 1 else 0 }, { -regionScore(it, regions) }, { if (it.description == null) 1 else 0 }),
        )
        val primary = exact ?: ranked.first()
        return ranked.fold(primary) { acc, e -> if (e === primary) acc else acc.fillFrom(e) }
    }

    companion object {
        // "SLUS-20062", "SLUS_200.62", "BLUS30001": PlayStation serials as dumpers often put them in file names.
        private val SERIAL = Regex("""\b([A-Z]{4})[-_ ]?(\d{3})\.?(\d{2})(?!\d)""")
        private val ODDITY = Regex("""[(\[](Hack|Beta|Proto|Demo|Kiosk|Sample|Pirate|Unl|Aftermarket|Virtual Console|T[-+]|Translat)""", RegexOption.IGNORE_CASE)
        private val REGIONS = listOf("World", "USA", "Europe", "Japan", "Australia", "Korea", "China", "Asia", "Germany", "France", "Spain", "Italy", "UK", "Brazil")

        private val FILLER = setOf("and", "the", "a", "an", "version", "edition")

        /**
         * Last resort: "Ratchet and Clank" = "Ratchet & Clank", "Pokemon Emerald" = "Pokemon - Emerald Version",
         * "Megaman X" = "Mega Man X". Drops filler words, then the spaces.
         */
        fun looseKey(key: String): String = key.split(' ').filter { it.isNotEmpty() && it !in FILLER }.joinToString("").ifEmpty { key }

        /** Same game, any region or version: what the title-based lookup compares. */
        fun titleKey(name: String): String = TitleCleaner.sortKey(TitleCleaner.clean("$name.x"))

        private fun serialKey(m: MatchResult) = m.groupValues.drop(1).joinToString("")

        /** Hacks, betas, demos and re-releases: used only when nothing else has the title. */
        private fun isOddity(name: String) = ODDITY.containsMatchIn(name)

        /** Regions named in a file's tags, e.g. "(USA, Europe)". */
        internal fun regionsOf(fileName: String): List<String> =
            Regex("""\(([^)]*)\)""").findAll(fileName).flatMap { m -> m.groupValues[1].split(',').map { it.trim() } }
                .filter { it in REGIONS }.toList()

        private fun regionScore(e: GameInfo, wanted: List<String>): Int {
            val r = e.region ?: Regex("""\(([^)]*)\)""").find(e.name)?.groupValues?.get(1).orEmpty()
            return when {
                wanted.any { r.contains(it) } -> 3
                r.contains("World") || r.contains("USA") -> 2
                r.contains("Europe") -> 1
                else -> 0
            }
        }

        fun write(entries: Sequence<GameInfo>, out: Writer): Int {
            var n = 0
            entries.forEach { out.write(it.toLine()); out.write("\n"); n++ }
            return n
        }

        fun read(reader: BufferedReader): GameInfoIndex = GameInfoIndex(reader.lineSequence().mapNotNull(GameInfo::fromLine).toList())
    }
}
