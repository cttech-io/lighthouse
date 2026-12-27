package io.cttech.lighthouse.library

import io.cttech.lighthouse.launch.GameLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Ps3FolderTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String, bytes: ByteArray = byteArrayOf(1)): File =
        File(tmp.root, path).apply { parentFile!!.mkdirs(); writeBytes(bytes) }

    /** A PARAM.SFO with these text values, and one number, as real ones have. */
    private fun sfo(vararg values: Pair<String, String>): ByteArray {
        val all = values.map { (k, v) -> Triple(k, 0x0204, v.toByteArray() + 0) } + Triple("PARENTAL_LEVEL", 0x0404, byteArrayOf(5, 0, 0, 0))
        val keys = ByteArrayOutputStream(); val data = ByteArrayOutputStream()
        val index = ByteBuffer.allocate(all.size * 16).order(ByteOrder.LITTLE_ENDIAN)
        for ((k, format, v) in all) {
            index.putShort(keys.size().toShort()).putShort(format.toShort()).putInt(v.size).putInt(v.size + 4).putInt(data.size())
            keys.write(k.toByteArray() + 0); data.write(v + ByteArray(4))
        }
        val keysAt = 20 + index.capacity()
        val head = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46535000).putInt(0x101).putInt(keysAt).putInt(keysAt + keys.size()).putInt(all.size)
        return head.array() + index.array() + keys.toByteArray() + data.toByteArray()
    }

    private fun disc(dir: String, title: String) {
        file("$dir/PS3_GAME/PARAM.SFO", sfo("CATEGORY" to "DG", "TITLE" to title, "TITLE_ID" to "BCES00006"))
        file("$dir/PS3_GAME/USRDIR/EBOOT.BIN")
    }

    private fun scan() = RomScanner.scan(PlatformCatalog.byId("ps3")!!, listOf(File(tmp.root, "PS3")))
    private fun found() = scan().map { it.title to it.path.removePrefix(tmp.root.path + "/PS3").removePrefix("/") }

    @Test fun aDiscFolderIsOneGameNamedByItsSfo() {
        disc("PS3/BCES00006", "MotorStorm™")
        file("PS3/BCES00006/PS3_DISC.SFB")
        file("PS3/BCES00006/PS3_GAME/USRDIR/movies/intro.iso") // part of the game
        file("PS3/Ico (Europe).iso")
        assertEquals(listOf("Ico" to "Ico (Europe).iso", "MotorStorm" to "BCES00006"), found())
    }

    @Test fun titlesAreTidiedButKeepTheirDots() {
        disc("PS3/a", "Ratchet & Clank®:\nTools of Destruction")
        disc("PS3/b", "Sonic 4 Ep. II")
        assertEquals(listOf("Ratchet & Clank: Tools of Destruction", "Sonic 4 Ep. II"), scan().map { it.title })
    }

    @Test fun lowerCaseFoldersFromACardWork() {
        file("PS3/x/ps3_game/param.sfo", sfo("TITLE" to "MotorStorm"))
        assertEquals(listOf("MotorStorm" to "x"), found())
    }

    @Test fun anUnreadableSfoFallsBackToTheFolder() {
        file("PS3/MotorStorm v1.02 (USA)/PS3_GAME/PARAM.SFO", "not one".toByteArray())
        assertEquals(listOf("MotorStorm v1.02" to "MotorStorm v1.02 (USA)"), found())
        val whole = sfo("TITLE" to "MotorStorm")
        for (n in whole.indices) Ps3Folder.strings(whole.copyOf(n)) // cut short anywhere: no crash
        assertTrue(Ps3Folder.strings(ByteArray(64) { -1 }).isEmpty())
    }

    @Test fun installedGamesCountButUpdatesAndGameDataDoNot() {
        file("PS3/NPEB00001/PARAM.SFO", sfo("CATEGORY" to "HG", "TITLE" to "Flower"))
        file("PS3/NPEB00001/USRDIR/EBOOT.BIN")
        file("PS3/BCES00006/PARAM.SFO", sfo("CATEGORY" to "GD", "TITLE" to "MotorStorm"))
        file("PS3/BCES00006/USRDIR/EBOOT.BIN")
        assertEquals(listOf("Flower" to "NPEB00001"), found())
    }

    @Test fun everyGameOfACollectionIsListed() {
        disc("PS3/Triple", "Disgaea 3")
        file("PS3/Triple/PS3_GM01/PARAM.SFO", sfo("TITLE" to "Disgaea 4"))
        assertEquals(listOf("Disgaea 3" to "Triple", "Disgaea 4" to "Triple/PS3_GM01"), found())
    }

    @Test fun theAddedFolderCanBeTheGame() {
        disc("PS3", "MotorStorm")
        assertEquals(listOf("MotorStorm" to ""), found())
    }

    @Test fun otherPlatformsDoNotLookForThem() {
        file("PS3/x/PS3_GAME/PARAM.SFO", sfo("TITLE" to "MotorStorm"))
        assertTrue(RomScanner.scan(PlatformCatalog.byId("ps2")!!, listOf(tmp.root)).isEmpty())
    }

    @Test fun aFolderIsHandedOverAsAndroidsOwnLink() {
        val base = "content://com.android.externalstorage.documents/document/"
        assertEquals(base + "1234-ABCD%3AGames%2FPS3%2FMotor%20Storm%20%231", GameLauncher.folderLink("/storage/1234-ABCD/Games/PS3/Motor Storm #1"))
        assertEquals(base + "primary%3APS3%2Fx", GameLauncher.folderLink("/storage/emulated/0/PS3/x"))
        assertEquals("/data/x", GameLauncher.folderLink("/data/x"))
    }
}
