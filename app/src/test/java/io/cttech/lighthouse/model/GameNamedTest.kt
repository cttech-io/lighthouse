package io.cttech.lighthouse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameNamedTest {
    private val silver = Game(key = "gbc|/a/s.zip", platformId = "gbc", title = "Pokemon: Silver Version")

    @Test fun shownByTheNewNameLookedUpByTheOld() {
        val g = silver.named(mapOf(silver.key to "Silver"))
        assertEquals("Silver", g.title)
        assertEquals("Pokemon: Silver Version", g.lookupTitle)
        assertEquals("Pokemon: Silver Version", g.named(mapOf(silver.key to "Second")).lookupTitle)
    }

    @Test fun othersStay() {
        assertNull(silver.named(mapOf("gbc|/a/other.zip" to "X")).originalTitle)
        assertEquals(silver.title, silver.lookupTitle)
    }
}
