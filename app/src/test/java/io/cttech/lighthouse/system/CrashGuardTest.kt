package io.cttech.lighthouse.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashGuardTest {
    @get:Rule val tmp = TemporaryFolder()

    private var now = 1_000_000L
    private var lastExitCrash = true
    private fun guard() = CrashGuard(tmp.root, { lastExitCrash }, { now })

    @Test
    fun twoCrashedStartsInARowOpenRecovery() {
        val g = guard()
        g.started(); g.crashed()
        assertFalse(g.inLoop())
        now += 2_000
        g.started(); g.crashed()
        assertTrue(g.inLoop())
    }

    @Test
    fun aHealthyStartClearsTheCount() {
        val g = guard()
        g.started(); g.crashed()
        now += 2_000
        g.started(); g.healthy()
        now += 2_000
        g.started(); g.crashed()
        assertFalse(g.inLoop())
    }

    @Test
    fun aCrashTheHandlerMissedCountsWhenAndroidRecordedOne() {
        val g = guard()
        g.started() // native crash or ANR: no uncaught exception, the marker stays
        now += 2_000
        g.started()
        now += 2_000
        g.started()
        assertTrue(g.inLoop())
    }

    @Test
    fun beingKilledForMemoryOrARestartDoesNotCount() {
        lastExitCrash = false
        val g = guard()
        repeat(5) { g.started(); now += 2_000 }
        assertFalse(g.inLoop())
    }

    @Test
    fun anOldMarkerIsNotACrashLoop() {
        val g = guard()
        g.started()
        now += CrashGuard.WINDOW_MS + 1
        g.started()
        now += CrashGuard.WINDOW_MS + 1
        g.started()
        assertFalse(g.inLoop())
    }

    @Test
    fun aCrashAfterTheStartWasHealthyDoesNotCount() {
        val g = guard()
        repeat(3) { g.started(); g.healthy(); g.crashed(); now += 2_000 }
        assertFalse(g.inLoop())
    }

    @Test
    fun tryAgainStartsCountingAfresh() {
        val g = guard()
        repeat(2) { g.started(); g.crashed(); now += 2_000 }
        assertTrue(g.inLoop())
        g.reset()
        assertFalse(g.inLoop())
    }
}
