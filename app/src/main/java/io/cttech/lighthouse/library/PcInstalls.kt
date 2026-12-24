package io.cttech.lighthouse.library

import java.io.File

/**
 * Which storage GameNative's Steam games are installed on. Lighthouse lists them by their shortcut files, which are
 * usually on internal storage and only hold a Steam app id, so the shortcut is still there when the card with the game
 * isn't. GameNative keeps an appmanifest_<id>.acf per installed game in <storage>/GameNative/Steam/steamapps.
 * Its Epic, GOG and Amazon games have no such file and are left alone.
 */
internal object PcInstalls {
    private val manifest = Regex("""appmanifest_(\d+)\.acf""")
    private val installDir = Regex(""""installdir"\s+"([^"]+)"""")

    /** Steam app ids of the games installed on [root]; null when it can't be read, which doesn't mean none. */
    fun steamIds(root: File): Set<String>? {
        if (root.list() == null) return null
        val apps = File(root, "GameNative/Steam/steamapps")
        return apps.list().orEmpty().mapNotNullTo(HashSet()) { name ->
            val id = manifest.matchEntire(name)?.groupValues?.get(1) ?: return@mapNotNullTo null
            // The manifest can outlive the game: its folder has to be there too.
            val dir = runCatching { File(apps, name).takeIf { it.length() < 256 * 1024 }?.readText() }.getOrNull()?.let { installDir.find(it)?.groupValues?.get(1) }
            id.takeIf { dir == null || File(apps, "common/$dir").isDirectory }
        }
    }

    /**
     * Where each shortcut's game is, after a scan. [ids]: shortcut file -> its Steam id. [before]: what was known.
     * [installed]: the games on each storage that's mounted and readable. A game on none of them keeps the card it was
     * last seen on if that card isn't in, and is forgotten if it is (uninstalled, or moved somewhere out of sight).
     */
    fun locate(ids: Map<String, String>, before: Map<String, String>, installed: Map<String, Set<String>>): Map<String, String> =
        ids.mapNotNull { (file, id) ->
            // Internal storage first: a copy there can be played whatever happens to the card.
            val here = installed.keys.sortedByDescending { it.startsWith("/storage/emulated/") }.firstOrNull { id in installed.getValue(it) }
            (here ?: before[file]?.takeIf { it !in installed })?.let { file to it }
        }.toMap()
}
