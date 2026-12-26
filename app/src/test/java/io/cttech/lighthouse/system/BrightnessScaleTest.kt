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
        assertTrue("$presses presses up", presses in 60..100)
        while (raw > 1) { val next = BrightnessScale.step(raw, up = false); assertTrue("$raw -> $next", next < raw); raw = next }
        assertEquals(255, BrightnessScale.step(255, up = true))
        assertEquals(1, BrightnessScale.step(1, up = false))
    }

    @Test fun aPressIsSmallAndHoldingIsQuick() {
        for (raw in 1..254) {
            val next = BrightnessScale.step(raw, up = true)
            // As small as it can be stored, or about 1%.
            assertTrue("$raw -> $next", next == raw + 1 || BrightnessScale.position(next) - BrightnessScale.position(raw) < 0.021f)
        }
        var raw = 1
        var repeats = 0
        while (raw < 255) { raw = BrightnessScale.step(raw, up = true, held = true); repeats++ }
        assertTrue("$repeats repeats", repeats <= 34)
        while (raw > 1) { val next = BrightnessScale.step(raw, up = false, held = true); assertTrue(next < raw); raw = next }
    }

    @Test fun everyValueCanBeSteppedFrom() {
        for (raw in 2..254) {
            assertTrue(BrightnessScale.step(raw, up = true) > raw)
            assertTrue(BrightnessScale.step(raw, up = false) < raw)
        }
    }
}
