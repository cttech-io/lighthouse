package io.cttech.lighthouse.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

class RetroDbTest {
    /** A tiny MessagePack writer: just what an .rdb uses. */
    private class Pack {
        val out = ByteArrayOutputStream()
        fun str(s: String) = apply { val b = s.toByteArray(); if (b.size < 32) out.write(0xa0 or b.size) else { out.write(0xd9); out.write(b.size) }; out.write(b) }
        fun uint(n: Int) = apply { if (n < 128) out.write(n) else { out.write(0xcd); out.write(n shr 8); out.write(n and 0xff) } }
        fun bin(vararg b: Int) = apply { out.write(0xc4); out.write(b.size); b.forEach(out::write) }
        fun map(n: Int) = apply { out.write(0x80 or n) }
        fun nil() = apply { out.write(0xc0) }
    }

    private fun db(body: Pack.() -> Unit): ByteArray {
        val p = Pack()
        p.out.write("RARCHDB".toByteArray() + byteArrayOf(0) + ByteArray(8))
        p.body()
        return p.out.toByteArray()
    }

    private fun records(bytes: ByteArray) = mutableListOf<Map<String, Any>>().also { list -> RetroDb.read(bytes.inputStream()) { list += it } }

    @Test fun readsStringsAndNumbersAndSkipsBinary() {
        val bytes = db {
            map(4).str("name").str("Advance Wars (USA)").str("crc").bin(0x12, 0x34, 0x56, 0x78).str("releaseyear").uint(2001).str("users").uint(4)
            map(1).str("name").str("Second")
            nil()
            map(1).str("count").uint(2) // trailer after the nil: not a game
        }
        val r = records(bytes)
        assertEquals(2, r.size)
        assertEquals("Advance Wars (USA)", r[0]["name"])
        assertEquals(2001L, r[0]["releaseyear"])
        assertEquals(4L, r[0]["users"])
        assertNull(r[0]["crc"])
        assertEquals("Second", r[1]["name"])
    }

    @Test fun endOfFileWithoutNilIsFine() {
        assertEquals(1, records(db { map(1).str("name").str("Only") }).size)
    }

    @Test(expected = IOException::class) fun aFileCutShortInsideAGameFails() {
        records(db { map(1).str("name").str("Whole"); map(2).str("name").str("Half") })
    }

    @Test(expected = IOException::class) fun rejectsOtherFiles() {
        RetroDb.read("<html>not a database</html>".toByteArray().inputStream()) {}
    }

    @Test fun recordToInfoKeepsOnlyUsefulEntries() {
        assertNull(GameInfo.fromRecord(mapOf("name" to "No details (USA)", "serial" to "ABCD")))
        val info = GameInfo.fromRecord(mapOf("name" to "Game (USA)", "genre" to "Racing", "releaseyear" to 1999L, "users" to 2L))!!
        assertEquals("Racing", info.genre)
        assertEquals(1999, info.year)
        assertEquals("Up to 2 players", info.playersText)
    }

    @Test fun lineRoundTripKeepsTabsAndNewlines() {
        val info = GameInfo("A\tB (USA)", genre = "Action", year = 2004, players = 1, description = "Line one of a description.\nLine two \\ done, and long enough.")
        assertEquals(info, GameInfo.fromLine(info.toLine()))
    }
}

class RealDescriptionTest {
    @Test fun releaseNamesAreNotDescriptions() {
        val name = "Grand Theft Auto - Vice City Stories (USA) (v1.03)"
        assertNull(GameInfo.realDescription(name, name))
        assertNull(GameInfo.realDescription("x", "Contra III - The Alien Wars (USA)"))
        assertNull(GameInfo.realDescription("x", "Toukiden Kiwami - Action Taikenban (Japan) (Demo)"))
        assertNull(GameInfo.realDescription("x", "STORY:")) // a cut-off first line
        assertNull(GameInfo.realDescription("x", "The PSX game includes:"))
        assertNull(GameInfo.fromLine(GameInfo(name, genre = "Action", description = name).toLine())!!.description)
    }

    @Test fun realDescriptionsStay() {
        assertEquals("It's the battle of the bounty hunters! (Demo)", GameInfo.realDescription("x", "It's the battle of the bounty hunters! (Demo)"))
        val prose = "Set in Vice City in 1984, the game follows Vic Vance (USA soldier)."
        assertEquals(prose, GameInfo.realDescription("x", prose))
    }
}

class DescriptionTopUpTest {
    private val steam = GameInfo("Some Game", genre = "Action", year = 2020, developer = "Studio", source = GameInfo.SOURCE_STEAM)
    private val wiki = GameInfo("Some Game", publisher = "Publisher", franchise = "Series", description = "Some Game is a 2020 game.", source = GameInfo.SOURCE_WIKIPEDIA)

    @Test fun steamWithoutDescriptionTakesWikipedias() {
        assertEquals(true, steam.needsDescription)
        val merged = steam.withDescriptionFrom(wiki)!!
        assertEquals("Some Game is a 2020 game.", merged.description)
        assertEquals("Studio", merged.developer) // Steam's own facts stay
        assertEquals("Publisher", merged.publisher) // blanks filled
        assertEquals("steam,wikipedia", merged.source)
    }

    @Test fun nothingToGive() {
        assertNull(steam.withDescriptionFrom(null))
        assertNull(steam.withDescriptionFrom(wiki.copy(description = null)))
        assertEquals(false, wiki.needsDescription)
        assertEquals(true, wiki.copy(description = "Explore a world of discovery...").needsDescription)
    }
}
