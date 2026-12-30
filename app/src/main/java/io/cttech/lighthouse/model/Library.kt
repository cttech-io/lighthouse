package io.cttech.lighthouse.model

import io.cttech.lighthouse.library.PlatformDef

/** UI model for a launchable tile. [key] is stable across rescans and used for favourites and list keys. */
data class Game(
    val key: String,
    val platformId: String,
    val title: String,
    val subtitle: String? = null,
    val year: Int? = null,
    /** Set for Android apps: shows the app icon and launches the package. */
    val packageName: String? = null,
    val path: String? = null,
    /** Normalised 600×900 cover in app storage, if one has been found. */
    val coverPath: String? = null,
    /** Counts towards Continue playing (automatic guess, or the user's override). */
    val isGame: Boolean = true,
    /** Its SD card is out: shown greyed out, and can't be played until the card is back. */
    val offline: Boolean = false,
    /** The name Lighthouse found, when [title] is one the user gave it. */
    val originalTitle: String? = null,
) {
    /** The name to look the game up by: a nickname of the user's wouldn't be found. */
    val lookupTitle: String get() = originalTitle ?: title

    /** With the user's own name for it, if [titles] (game key -> name) has one. */
    fun named(titles: Map<String, String>): Game = titles[key]?.let { copy(title = it, originalTitle = lookupTitle) } ?: this
}

/** A home tab: either a real platform or a virtual view such as Favourites. */
sealed interface HomeTab {
    val key: String
    val label: String

    /** The dashboard: continue playing, favourites, recently added, streaming, platforms. */
    data object Home : HomeTab {
        override val key = "home"
        override val label = "Home"
    }

    data class PlatformTab(val platform: PlatformDef) : HomeTab {
        override val key = "platform:${platform.id}"
        override val label = platform.tabLabel
    }
}

/** How platform tabs show their games. [ListDetails]: names down the left, the focused game's details on the right. */
enum class HomeLayout(val label: String) { Carousel("Carousel"), Grid("Grid"), ListDetails("List"), Showcase("Showcase") }

/** How the HOME page shows its sections. [Showcase]: the focused game's art, logo and info on top, one section at a time below. */
enum class HomePageLayout(val label: String) { Rows("Rows"), Showcase("Showcase") }

/**
 * What the layouts other than Showcase do with the highlighted game's art: nothing, show it behind everything, or open the
 * card into it. Only rows that go sideways have room for a wide card; the others show the backdrop then.
 */
enum class ArtStyle(val label: String) { Off("Off"), Backdrop("Backdrop"), WideCard("Wide card") }

/** One of the user's own shelves; [keys] are its games in the order they were added. */
data class GameCollection(val id: Long, val name: String, val keys: List<String>) {
    /** Its id in the HOME section order (Settings → Home → Home sections). */
    val sectionId: String get() = collectionSectionId(id)
}

fun collectionSectionId(id: Long) = "$COLLECTION_SECTION_PREFIX$id"
const val COLLECTION_SECTION_PREFIX = "collection:"

/** One row on the Home dashboard. [hero] rows use larger covers. */
data class HomeRow(val id: String, val title: String, val items: List<HomeItem>, val hero: Boolean = false)

sealed interface HomeItem {
    val key: String

    data class GameItem(val game: Game) : HomeItem {
        override val key get() = game.key
    }

    /** Shortcut to a platform tab, with its game count. */
    data class PlatformItem(val tabIndex: Int, val platform: PlatformDef, val count: Int) : HomeItem {
        override val key get() = "platform:${platform.id}"
    }
}
