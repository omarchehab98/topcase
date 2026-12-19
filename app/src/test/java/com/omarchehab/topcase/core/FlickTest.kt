package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlickTest {
    private val MID = 250f + 350f * 0.25f / 0.45f // finger travel at which a flick keeps its speed

    /** Two fingers moving [step] px every 10 ms, lifting [rest] ms after the last move. */
    private fun scroll(step: Float, rest: Long = 5): List<GestureAction> {
        val r = GestureRecognizer()
        r.onFrame(PadFrame(PadPhase.DOWN, 1, 100f, 500f, 0))
        r.onFrame(PadFrame(PadPhase.DOWN, 2, 100f, 500f, 5))
        val out = mutableListOf<GestureAction>()
        for (i in 1..10) out += r.onFrame(PadFrame(PadPhase.MOVE, 2, 100f, 500f + i * step, 5L + i * 10))
        return out + r.onFrame(PadFrame(PadPhase.UP, 2, 100f, 500f + 10 * step, 105 + rest))
    }

    @Test fun `a quick flick flicks at finger speed`() {
        val f = scroll(-30f).filterIsInstance<GestureAction.Flick>().single()
        assertEquals(-3000f, f.vy, 1f)
        assertEquals(300f, f.travel, 1f)
    }

    @Test fun `a slow scroll or a pause before lifting does not flick`() {
        assertFalse(scroll(-2f).any { it is GestureAction.Flick })
        assertEquals(GestureAction.ScrollEnd, scroll(-30f, rest = 200).last())
    }

    @Test fun `repeated flicks build speed up to a limit`() {
        val b = FlickBooster()
        val speeds = (0..6).map { b.boost(-3000f, MID, it * 400L) }
        assertEquals(-3000f, speeds[0], 1f)
        assertTrue(speeds.zipWithNext().all { (a, c) -> c <= a })
        assertEquals(-15000f, speeds.last(), 1f)
        assertEquals(-24000f, b.boost(-9000f, MID, 2800), 0f)
    }

    @Test fun `reversing or pausing starts over`() {
        val b = FlickBooster()
        b.boost(-3000f, MID, 0); b.boost(-3000f, MID, 300)
        assertEquals(3000f, b.boost(3000f, MID, 600), 1f)
        assertEquals(3000f, b.boost(3000f, MID, 5000), 1f)
    }

    @Test fun `a longer flick lands harder than a short one at the same speed`() {
        assertEquals(2250f, FlickBooster().boost(3000f, 100f, 0), 1f)
        assertEquals(3600f, FlickBooster().boost(3000f, 900f, 0), 1f)
    }

    @Test fun `coasting lasts about as long as recorded`() {
        assertTrue(coastMs(5200f, 1.5875f) in 1500L..2000L) // content stopped 1.5 s after the lift
        assertTrue(coastMs(1f, 1.5875f) < 500L)
    }

    @Test fun `swipe starts at the pointer and moves at the asked speed`() {
        val s = FlickSwipe.at(1000f, -5000f, 1900f)
        assertEquals(FlickSwipe(1000f, 600f, 80), s)
    }

    @Test fun `swipe near an edge stays on screen and keeps its direction`() {
        for (speed in listOf(-20000f, 20000f)) for (y in listOf(1f, 60f, 1840f, 1899f)) {
            val s = FlickSwipe.at(y, speed, 1900f)
            assertTrue("$s", s.fromY in 1f..1899f && s.toY in 1f..1899f)
            assertEquals(speed > 0, s.toY > s.fromY)
            assertTrue(kotlin.math.abs(s.fromY - y) <= 150f)
        }
    }
}
