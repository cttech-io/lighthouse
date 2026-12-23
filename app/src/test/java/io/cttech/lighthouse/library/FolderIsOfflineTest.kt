package io.cttech.lighthouse.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderIsOfflineTest {
    private val internal = listOf("/storage/emulated/0")
    private val card = "/storage/1234-ABCD/Games/PS2"

    @Test fun aCardThatIsOut() = assertTrue(folderIsOffline(card, internal) { true })

    @Test fun aCardThatIsIn() = assertFalse(folderIsOffline(card, internal + "/storage/1234-ABCD") { true })

    @Test fun aCardThatCannotBeRead() = assertTrue(folderIsOffline(card, internal + "/storage/1234-ABCD") { false })

    @Test fun aDeletedFolderOnInternalStorageIsNotOffline() = assertFalse(folderIsOffline("/storage/emulated/0/Games/PS2", internal) { true })
}
