package io.cttech.lighthouse.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeStepsTest {
    @Test fun aPressIsOnePercentOrOneLevel() {
        assertEquals(1, VolumeSteps.levels(15, 0))
        assertEquals(1, VolumeSteps.levels(30, 0))
        assertEquals(1, VolumeSteps.levels(100, 0))
        assertEquals(2, VolumeSteps.levels(160, 0))
    }

    @Test fun holdingTakesTheSameTimeHoweverManyLevels() {
        for (max in listOf(15, 25, 30, 100, 150)) {
            var level = 0
            var repeats = 0
            while (level < max) level += VolumeSteps.levels(max, ++repeats)
            assertTrue("$max levels: $repeats repeats", repeats in 33..34)
        }
    }

    @Test fun fewLevelsMoveOneAtATime() {
        for (repeat in 1..100) assertTrue(VolumeSteps.levels(15, repeat) in 0..1)
    }
}
