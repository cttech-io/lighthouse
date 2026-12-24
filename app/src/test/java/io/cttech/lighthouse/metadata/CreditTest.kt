package io.cttech.lighthouse.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class CreditTest {
    @Test fun creditsEverySource() {
        assertEquals("Game info: Steam store", GameInfo.credit("steam"))
        assertEquals("Game info: libretro database (CC BY-SA 4.0), description from Wikipedia (CC BY-SA 4.0)", GameInfo.credit("libretro,wikipedia"))
        assertEquals("Game info: Wikipedia (CC BY-SA 4.0) and Wikidata", GameInfo.credit("wikipedia"))
        assertEquals("Description added by you", GameInfo.credit("own"))
        assertEquals("Game info: libretro database (CC BY-SA 4.0). Description added by you", GameInfo.credit("libretro,wikipedia,own"))
    }
}
