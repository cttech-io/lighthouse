package io.cttech.lighthouse.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SliderTicksTest {
    private fun held(levels: Int, by: Int): Int {
        var level = 0
        var ticks = 0
        while (level < levels) {
            val next = (level + by).coerceAtMost(levels)
            if (SliderTicks.ticks(level / levels.toFloat(), next / levels.toFloat(), levels, press = false)) ticks++
            level = next
        }
        return ticks
    }

    @Test fun aPressTicksOnlyWhenItChangedSomething() {
        assertTrue(SliderTicks.ticks(0.50f, 0.51f, 255, press = true))
        assertFalse(SliderTicks.ticks(1f, 1f, 255, press = true))
        assertFalse(SliderTicks.ticks(0f, 0f, 15, press = false))
    }

    @Test fun holdingTicksPerLevelOrPerTenth() {
        assertEquals(15, held(15, by = 1))
        assertEquals(10, held(100, by = 3))
        assertEquals(10, held(150, by = 4))
    }

    @Test fun reachingAnEndTicks() {
        assertTrue(SliderTicks.ticks(0.99f, 1f, 255, press = false))
        assertTrue(SliderTicks.ticks(0.02f, 0f, 255, press = false))
        assertFalse(SliderTicks.ticks(0.04f, 0.02f, 255, press = false))
    }
}
