package io.cttech.lighthouse.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Root.probe with an ordinary shell standing in for su. */
class RootTimeoutTest {
    @Test fun aHangingSuIsGivenUpOn() {
        val started = System.nanoTime()
        assertNull(Root.probe("/bin/sh", "exec sleep 20", timeoutSec = 1))
        assertTrue((System.nanoTime() - started) / 1e9 < 5)
    }

    @Test fun outputAndExitCodeComeBack() {
        assertEquals(true to "hello\n", Root.probe("/bin/sh", "echo hello", timeoutSec = 5))
        assertEquals(false, Root.probe("/bin/sh", "exit 3", timeoutSec = 5)?.first)
    }

    @Test fun moreOutputThanAPipeHolds() {
        assertEquals(500_000, Root.probe("/bin/sh", "head -c 500000 /dev/zero", timeoutSec = 10)?.second?.length)
    }
}
