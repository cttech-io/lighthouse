package io.cttech.lighthouse.metadata

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WikipediaTest {
    @Test fun sameGameIgnoresDisambiguationAccentsAndFiller() {
        assertTrue(Wikipedia.sameGame("Kingdom Hearts", "Kingdom Hearts (video game)"))
        assertTrue(Wikipedia.sameGame("Okami", "Ōkami"))
        assertTrue(Wikipedia.sameGame("Pokemon: Emerald Version", "Pokémon Emerald"))
        assertFalse(Wikipedia.sameGame("Grand Theft Auto: San Andreas", "Grand Theft Auto (video game)"))
    }

    private val claims = JSONObject(
        """{"P577":[
            {"mainsnak":{"datavalue":{"value":{"time":"+2005-06-07T00:00:00Z","precision":11}}},"qualifiers":{"P400":[{"datavalue":{"value":{"id":"Q1406"}}}]}},
            {"mainsnak":{"datavalue":{"value":{"time":"+2004-10-26T00:00:00Z","precision":11}}},"qualifiers":{"P400":[{"datavalue":{"value":{"id":"Q10680"}}}]}},
            {"mainsnak":{"datavalue":{"value":{"time":"+2008-00-00T00:00:00Z","precision":9}}},"qualifiers":{"P400":[{"datavalue":{"value":{"id":"Q48263"}}}]}}
        ],"P178":[{"mainsnak":{"datavalue":{"value":{"id":"Q94893"}}}}]}""",
    )

    @Test fun releaseDateForThePlatformElseEarliest() {
        assertEquals(2004 to 10, Wikipedia.releaseDate(claims, "Q10680"))
        assertEquals(2008 to null, Wikipedia.releaseDate(claims, "Q48263")) // year precision: no month
        assertEquals(2004 to 10, Wikipedia.releaseDate(claims, null))
    }

    @Test fun claimIds() = assertEquals(listOf("Q94893"), Wikipedia.ids(claims, "P178"))

    @Test fun findPutsItTogether() {
        val responses = mapOf(
            "list=search" to """{"query":{"search":[{"title":"Grand Theft Auto (video game)"},{"title":"Grand Theft Auto: San Andreas"}]}}""",
            "page/summary/Grand_Theft_Auto%3A_San_Andreas" to """{"wikibase_item":"Q83265","extract":"Grand Theft Auto: San Andreas is a 2004 action-adventure game."}""",
            "props=claims" to """{"entities":{"Q83265":{"claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"Q7889"}}}}],
                "P136":[{"mainsnak":{"datavalue":{"value":{"id":"Q343568"}}}}],"P178":[{"mainsnak":{"datavalue":{"value":{"id":"Q94893"}}}}],
                "P577":[{"mainsnak":{"datavalue":{"value":{"time":"+2004-10-26T00:00:00Z","precision":11}}}}]}}}}""",
            "props=labels" to """{"entities":{"Q343568":{"labels":{"en":{"value":"action-adventure game"}}},"Q94893":{"labels":{"mul":{"value":"Rockstar North"}}}}}""",
        )
        val w = Wikipedia { url -> responses.entries.firstOrNull { url.contains(it.key) }?.value?.toByteArray() }
        val info = w.find("Grand Theft Auto: San Andreas", "ps2")!!
        assertEquals("Action-adventure game", info.genre)
        assertEquals("Rockstar North", info.developer)
        assertEquals(2004, info.year)
        assertEquals(GameInfo.SOURCE_WIKIPEDIA, info.source)
        assertEquals("Grand Theft Auto: San Andreas is a 2004 action-adventure game.", info.description)
    }

    /** Wikipedia's answers for FireRed (Dec 2026): the search finds the pair's article, whose name isn't the game's. */
    private fun fireRed(type: String) = Wikipedia { url ->
        when {
            url.contains("list=search") -> """{"query":{"search":[{"title":"Pokémon FireRed and LeafGreen"},{"title":"Pokémon Emerald"}]}}"""
            url.contains("redirects=1") -> """{"query":{"redirects":[{"from":"Pokémon FireRed","to":"Pokémon FireRed and LeafGreen"},
                {"from":"Pokemon FireRed Version","to":"Pokémon FireRed and LeafGreen"}],
                "pages":{"-1":{"title":"Pokemon: FireRed Version","missing":""},"5":{"title":"Pokémon FireRed and LeafGreen"}}}}"""
            url.contains("summary/Pok%C3%A9mon_FireRed_and_LeafGreen") -> """{"wikibase_item":"Q609063","extract":"Two 2004 remakes."}"""
            url.contains("props=claims") -> """{"entities":{"Q609063":{"claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"$type"}}}}]}}}}"""
            url.contains("props=labels") -> """{"entities":{}}"""
            else -> null
        }?.toByteArray()
    }

    @Test fun aPairsSharedArticleIsFoundByItsRedirect() {
        val info = fireRed("Q116774997").find("Pokemon: FireRed Version", "gba")!!
        assertEquals("Two 2004 remakes.", info.description)
        assertNull("a redirect to something that isn't a game", fireRed("Q123").find("Pokemon: FireRed Version", "gba"))
    }

    @Test fun notAVideoGame() {
        val w = Wikipedia { url ->
            when {
                url.contains("list=search") -> """{"query":{"search":[{"title":"Halo"}]}}"""
                url.contains("summary") -> """{"wikibase_item":"Q1","extract":"A ring of light."}"""
                url.contains("props=claims") -> """{"entities":{"Q1":{"claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"Q123"}}}}]}}}}"""
                else -> null
            }?.toByteArray()
        }
        assertNull(w.find("Halo", "xbox360"))
    }
}

class WikipediaTitleTest {
    @Test fun typedArticleTitlesCompareWithoutTheirDisambiguation() {
        assertTrue(Wikipedia.sameGame("Gran Turismo (2009 video game)", "Gran Turismo (2009 video game)"))
        assertTrue(Wikipedia.sameGame("Gran Turismo (2009 video game)", "Gran Turismo (1997 video game)"))
        assertFalse(Wikipedia.sameGame("Gran Turismo (2009 video game)", "Gran Turismo 2"))
    }

    @Test fun anExactArticleTitleIsUsedDirectly() {
        val seen = mutableListOf<String>()
        val w = Wikipedia { url ->
            seen += url
            when {
                url.contains("summary/Gran_Turismo_%282009_video_game%29") ->
                    """{"wikibase_item":"Q1","extract":"Gran Turismo is a 2009 racing game for the PSP."}"""
                url.contains("props=claims") -> """{"entities":{"Q1":{"claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"Q7889"}}}}]}}}}"""
                url.contains("props=labels") -> """{"entities":{}}"""
                else -> null
            }?.toByteArray()
        }
        val info = w.find("Gran Turismo (2009 video game)", "psp")!!
        assertEquals("Gran Turismo is a 2009 racing game for the PSP.", info.description)
        assertTrue("no search needed", seen.none { it.contains("list=search") })
    }
}

class LongVowelTest {
    @Test fun romanisationsMatch() {
        assertTrue(Wikipedia.sameGame("Ookami", "Ōkami"))
        assertTrue(Wikipedia.sameGame("Okami", "Ōkami"))
        assertFalse(Wikipedia.sameGame("Ookami", "Ookami Mio"))
    }
}
