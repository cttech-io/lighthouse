package io.cttech.lighthouse.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrightnessScaleTest {
    @Test fun endsMatch() {
        assertEquals(1, BrightnessScale.raw(0f))
        assertEquals(255, BrightnessScale.raw(1f))
        assertEquals(0f, BrightnessScale.position(1), 0.001f)
        assertEquals(1f, BrightnessScale.position(255), 0.001f)
    }

    @Test fun everyStoredValueSurvivesTheRoundTrip() {
        for (raw in 1..255) assertEquals(raw, BrightnessScale.raw(BrightnessScale.position(raw)))
    }

    @Test fun everyPressChangesItUntilTheEnd() {
        var raw = 1
        var presses = 0
        while (raw < 255) { val next = BrightnessScale.step(raw, up = true); assertTrue("$raw -> $next", next > raw); raw = next; presses++ }
        assertTrue("$presses presses up", presses in 15..20)
        while (raw > 1) { val next = BrightnessScale.step(raw, up = false); assertTrue("$raw -> $next", next < raw); raw = next }
        assertEquals(255, BrightnessScale.step(255, up = true))
        assertEquals(1, BrightnessScale.step(1, up = false))
    }

    @Test fun everyValueCanBeSteppedFrom() {
        for (raw in 2..254) {
            assertTrue(BrightnessScale.step(raw, up = true) > raw)
            assertTrue(BrightnessScale.step(raw, up = false) < raw)
        }
    }
}
