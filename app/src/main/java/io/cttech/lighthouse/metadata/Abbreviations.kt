package io.cttech.lighthouse.metadata

/**
 * Short names Android ports and folders often use ("RDR", "GTA SA", "BotW"), spelled out so Steam and Wikipedia
 * can find the game. Only the first word (or the whole name) is replaced: "RDR 2" -> "Red Dead Redemption 2".
 * Anything else can be fixed on the details page with Search by name.
 */
object Abbreviations {
    private val whole = mapOf(
        "gta sa" to "Grand Theft Auto: San Andreas", "gta vc" to "Grand Theft Auto: Vice City",
        "gta iii" to "Grand Theft Auto III", "gta 3" to "Grand Theft Auto III", "gta iv" to "Grand Theft Auto IV",
        "gta 4" to "Grand Theft Auto IV", "gta v" to "Grand Theft Auto V", "gta 5" to "Grand Theft Auto V", "gtav" to "Grand Theft Auto V",
        "gta ctw" to "Grand Theft Auto: Chinatown Wars", "gta lcs" to "Grand Theft Auto: Liberty City Stories",
        "gta vcs" to "Grand Theft Auto: Vice City Stories", "rdr2" to "Red Dead Redemption 2",
        "botw" to "The Legend of Zelda: Breath of the Wild", "totk" to "The Legend of Zelda: Tears of the Kingdom",
        "oot" to "The Legend of Zelda: Ocarina of Time", "mm" to "The Legend of Zelda: Majora's Mask",
        "alttp" to "The Legend of Zelda: A Link to the Past", "tlou" to "The Last of Us", "sm64" to "Super Mario 64",
        "smo" to "Super Mario Odyssey", "mk8" to "Mario Kart 8", "mk8dx" to "Mario Kart 8 Deluxe", "ssbu" to "Super Smash Bros. Ultimate",
        "ssbm" to "Super Smash Bros. Melee", "kh2" to "Kingdom Hearts II", "ffx" to "Final Fantasy X", "ffvii" to "Final Fantasy VII",
        "ff7" to "Final Fantasy VII", "mgs" to "Metal Gear Solid", "mgs2" to "Metal Gear Solid 2: Sons of Liberty",
        "mgs3" to "Metal Gear Solid 3: Snake Eater", "re4" to "Resident Evil 4", "sotc" to "Shadow of the Colossus",
        "hk" to "Hollow Knight", "ror2" to "Risk of Rain 2",
    )
    private val firstWord = mapOf(
        "rdr" to "Red Dead Redemption", "gta" to "Grand Theft Auto", "kh" to "Kingdom Hearts", "ff" to "Final Fantasy",
        "cod" to "Call of Duty", "nfs" to "Need for Speed", "loz" to "The Legend of Zelda", "smb" to "Super Mario Bros.",
    )

    fun expand(title: String): String {
        val t = title.trim()
        val key = t.lowercase().replace(Regex("""[:\-–_.]+"""), " ").replace(Regex("""\s+"""), " ").trim()
        whole[key]?.let { return it }
        val first = key.substringBefore(' ')
        val rest = t.trim().substringAfter(' ', "").trim()
        return firstWord[first]?.let { if (rest.isEmpty()) it else "$it $rest" } ?: t
    }
}
