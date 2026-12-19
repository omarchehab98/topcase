package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun `in reader mode one finger shines like scrolling and two like moving`() {
        t.reader = true
        f(PadPhase.DOWN, 1, 100f, 0)
        assertEquals(Interaction.MOVE, f(PadPhase.MOVE, 1, 110f, 20))
        assertEquals(Interaction.SCROLL, f(PadPhase.MOVE, 1, 140f, 40)); f(PadPhase.UP, 1, 140f, 60); assertFalse(t.movedPointer)
        f(PadPhase.DOWN, 1, 100f, 2000); f(PadPhase.DOWN, 2, 100f, 2010)
        assertEquals(Interaction.MOVE, f(PadPhase.MOVE, 2, 200f, 2030)); f(PadPhase.UP, 2, 200f, 2040); assertTrue(t.movedPointer)
    }

    @Test fun `only what moves the pointer counts as moving it`() {
        f(PadPhase.DOWN, 1, 100f, 0); f(PadPhase.MOVE, 1, 150f, 20); f(PadPhase.UP, 1, 150f, 40); assertTrue(t.movedPointer)
        f(PadPhase.DOWN, 1, 100f, 1000); f(PadPhase.UP, 1, 100f, 1900); assertFalse(t.movedPointer) // a rest
        f(PadPhase.DOWN, 1, 100f, 3000); f(PadPhase.MOVE, 1, 150f, 3020); f(PadPhase.DOWN, 2, 150f, 3030); f(PadPhase.MOVE, 2, 200f, 3050); f(PadPhase.UP, 2, 200f, 3060)
        assertFalse(t.movedPointer)
    }

    @Test fun `tap then press and slide is a drag`() {
        f(PadPhase.DOWN, 1, 100f, 0); f(PadPhase.UP, 1, 100f, 60)
        f(PadPhase.DOWN, 1, 100f, 160)
        assertEquals(Interaction.DRAG, f(PadPhase.MOVE, 1, 150f, 180))
        assertEquals(Interaction.DRAG, f(PadPhase.UP, 1, 150f, 220))
    }
}
