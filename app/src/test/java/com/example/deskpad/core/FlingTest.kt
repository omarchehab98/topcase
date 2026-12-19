package com.example.deskpad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlingTest {
    /** Two fingers moving [step] px every 10 ms, lifting [rest] ms after the last move. */
    private fun scroll(step: Float, rest: Long = 5): List<GestureAction> {
        val r = GestureRecognizer()
        r.onFrame(PadFrame(PadPhase.DOWN, 1, 100f, 500f, 0))
        r.onFrame(PadFrame(PadPhase.DOWN, 2, 100f, 500f, 5))
        val out = mutableListOf<GestureAction>()
        for (i in 1..10) out += r.onFrame(PadFrame(PadPhase.MOVE, 2, 100f, 500f + i * step, 5L + i * 10))
        return out + r.onFrame(PadFrame(PadPhase.UP, 2, 100f, 500f + 10 * step, 105 + rest))
    }

    @Test fun `a quick flick flings at finger speed`() {
        val f = scroll(-30f).filterIsInstance<GestureAction.Fling>().single()
        assertEquals(-3000f, f.vy, 1f)
    }

    @Test fun `a slow scroll or a pause before lifting does not fling`() {
        assertFalse(scroll(-2f).any { it is GestureAction.Fling })
        assertFalse(scroll(-30f, rest = 200).any { it is GestureAction.Fling })
    }

    @Test fun `repeated flicks build speed up to a limit`() {
        val b = FlingBooster()
        val speeds = (0..6).map { b.boost(-3000f, it * 400L) }
        assertEquals(-3000f, speeds[0], 0f)
        assertTrue(speeds.zipWithNext().all { (a, c) -> c <= a })
        assertEquals(-18000f, speeds.last(), 0f)
        assertEquals(-24000f, b.boost(-9000f, 2800), 0f)
    }

    @Test fun `reversing or pausing starts over`() {
        val b = FlingBooster()
        b.boost(-3000f, 0); b.boost(-3000f, 300)
        assertEquals(3000f, b.boost(3000f, 600), 0f)
        assertEquals(3000f, b.boost(3000f, 5000), 0f)
    }

    @Test fun `swipe starts at the cursor and moves at the asked speed`() {
        val s = FlingSwipe.at(1000f, -5000f, 1900f)
        assertEquals(FlingSwipe(1000f, 600f, 80), s)
    }

    @Test fun `swipe near an edge stays on screen and keeps its direction`() {
        for (speed in listOf(-20000f, 20000f)) for (y in listOf(1f, 60f, 1840f, 1899f)) {
            val s = FlingSwipe.at(y, speed, 1900f)
            assertTrue("$s", s.fromY in 1f..1899f && s.toY in 1f..1899f)
            assertEquals(speed > 0, s.toY > s.fromY)
            assertTrue(kotlin.math.abs(s.fromY - y) <= 150f)
        }
    }
}
