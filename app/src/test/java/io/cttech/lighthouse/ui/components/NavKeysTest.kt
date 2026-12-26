package io.cttech.lighthouse.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavKeysTest {
    @Test fun onlyFocusThatFollowsTheDpadCounts() {
        val keys = NavKeys()
        assertFalse(keys.isMoving(1_000)) // just started
        keys.pressed(dpad = true, at = 1_000)
        assertTrue(keys.isMoving(1_016))
        assertTrue(keys.isMoving(1_200)) // a list had to scroll first
        assertFalse(keys.isMoving(2_000)) // something else moved it
    }

    @Test fun anotherButtonEndsTheMove() {
        val keys = NavKeys()
        keys.pressed(dpad = true, at = 1_000)
        keys.pressed(dpad = false, at = 1_050) // A straight after: the panel it opens takes focus
        assertFalse(keys.isMoving(1_080))
    }

    @Test fun holdingDoesNotBuzz() {
        val keys = NavKeys()
        val ticks = (0 until 40).count { keys.claimTick(5_000 + it * 50L) } // held for two seconds
        assertEquals(20, ticks)
    }
}
