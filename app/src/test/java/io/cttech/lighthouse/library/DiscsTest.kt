package io.cttech.lighthouse.library

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiscsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun touch(path: String): File = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText("x") }
    private fun discs(rom: File) = Discs.of(rom).map { it.label to it.file.name }

    @Test fun discsBesideEachOther() {
        val first = touch("PS1/Final Fantasy VIII (USA) (Disc 1).chd")
        listOf("Final Fantasy VIII (USA) (Disc 3).chd", "Final Fantasy VIII (USA) (Disc 2) (Rev 1).chd", "Final Fantasy VIII (Japan) (Disc 4).chd",
            "Final Fantasy IX (USA) (Disc 2).chd", "Final Fantasy VIII (USA) (Disc 2) (Rev 1).png", "Crash (USA).chd").forEach { touch("PS1/$it") }
        assertEquals(
            listOf("Disc 1" to first.name, "Disc 2" to "Final Fantasy VIII (USA) (Disc 2) (Rev 1).chd", "Disc 3" to "Final Fantasy VIII (USA) (Disc 3).chd"),
            discs(first),
        )
    }

    @Test fun aFolderPerDisc() {
        val first = touch("PS1/Riven (Disc 1)/Riven (Disc 1).cue")
        touch("PS1/Riven (Disc 1)/Riven (Disc 1).bin")
        touch("PS1/Riven (Disc 2)/Riven (Disc 2).cue")
        touch("PS1/Myst (Disc 2)/Myst (Disc 2).cue")
        assertEquals(listOf("Disc 1", "Disc 2"), discs(first).map { it.first })
    }

    @Test fun tenComesAfterNine() {
        val roms = (1..11).map { touch("PS1/Big (Disc %02d).chd".format(it)) }
        assertEquals((1..11).map { "Disc $it" }, discs(roms[0]).map { it.first })
    }

    @Test fun lettersAndOtherWords() {
        val a = touch("PS1/Game [CD A].chd"); touch("PS1/Game [CD B].chd")
        assertEquals(listOf("Disc A", "Disc B"), discs(a).map { it.first })
        val one = touch("GC/Resident Evil 4 (USA) (Disc 1 of 2).rvz"); touch("GC/Resident Evil 4 (USA) (Disc 2 of 2).rvz")
        assertEquals(listOf("Disc 1", "Disc 2"), discs(one).map { it.first })
    }

    @Test fun nothingToAsk() {
        assertEquals(emptyList<Any>(), discs(touch("PS1/Crash (USA).chd")))
        assertEquals(emptyList<Any>(), discs(touch("PS1/Lonely (USA) (Disc 1).chd")))
        touch("PS1/Final Fantasy VII (Disc 1).chd"); touch("PS1/Final Fantasy VII (Disc 2).chd")
        assertEquals(emptyList<Any>(), discs(touch("PS1/Final Fantasy VII.m3u"))) // the playlist has them all
        assertEquals(emptyList<Any>(), discs(File(tmp.root, "gone/Game (Disc 1).chd")))
    }
}
