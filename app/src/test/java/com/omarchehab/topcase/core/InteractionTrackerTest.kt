package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class InteractionTrackerTest {
    private val t = InteractionTracker()
    private fun f(phase: PadPhase, n: Int, y: Float, ms: Long) = t.onFrame(PadFrame(phase, n, 100f, y, ms))

    @Test fun `a tap is a click and a slide is a move`() {
        assertEquals(Interaction.MOVE, f(PadPhase.DOWN, 1, 100f, 0))
        assertEquals(Interaction.CLICK, f(PadPhase.UP, 1, 100f, 60))
        f(PadPhase.DOWN, 1, 100f, 2000)
        assertEquals(Interaction.MOVE, f(PadPhase.MOVE, 1, 200f, 2050))
        assertEquals(Interaction.MOVE, f(PadPhase.UP, 1, 200f, 2080))
    }

    @Test fun `two fingers scroll, or right click if they only jitter`() {
        f(PadPhase.DOWN, 1, 100f, 0); f(PadPhase.DOWN, 2, 100f, 10)
        assertEquals(Interaction.MOVE, f(PadPhase.MOVE, 2, 102f, 20))
        assertEquals(Interaction.RIGHT_CLICK, f(PadPhase.UP, 2, 102f, 60))
        f(PadPhase.DOWN, 1, 100f, 2000); f(PadPhase.DOWN, 2, 100f, 2010)
        assertEquals(Interaction.SCROLL, f(PadPhase.MOVE, 2, 140f, 2030))
        assertEquals(Interaction.SCROLL, f(PadPhase.UP, 2, 140f, 2040))
    }

    @Test fun `tap then press and slide is a drag`() {
        f(PadPhase.DOWN, 1, 100f, 0); f(PadPhase.UP, 1, 100f, 60)
        f(PadPhase.DOWN, 1, 100f, 160)
        assertEquals(Interaction.DRAG, f(PadPhase.MOVE, 1, 150f, 180))
        assertEquals(Interaction.DRAG, f(PadPhase.UP, 1, 150f, 220))
    }
}
