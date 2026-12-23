package io.cttech.lighthouse.metadata

import io.cttech.lighthouse.covers.LookupFailed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** "No answer" must never read as "not found": that's remembered, and the game would never be asked about again. */
class LookupFailedTest {
    private val rateLimited: (String) -> ByteArray? = { throw LookupFailed("HTTP 429") }
    private val signInPage: (String) -> ByteArray? = { "<html>Sign in to Wi-Fi</html>".toByteArray() }

    @Test fun steam() {
        assertThrows(LookupFailed::class.java) { SteamStore(rateLimited).search("Celeste") }
        assertThrows(LookupFailed::class.java) { SteamStore(signInPage).search("Celeste") }
        assertThrows(LookupFailed::class.java) { SteamStore { "null".toByteArray() }.details(504230) }
        assertEquals(emptyList<SteamStore.Hit>(), SteamStore { """{"total":0,"items":[]}""".toByteArray() }.search("Celeste"))
        assertNull(SteamStore { """{"504230":{"success":false}}""".toByteArray() }.details(504230))
    }

    @Test fun wikipedia() {
        assertThrows(LookupFailed::class.java) { Wikipedia(rateLimited).find("Okami", "ps2") }
        assertThrows(LookupFailed::class.java) { Wikipedia(signInPage).find("Okami", "ps2") }
        assertNull(Wikipedia { """{"query":{"search":[]}}""".toByteArray() }.find("Okami", "ps2"))
    }
}
