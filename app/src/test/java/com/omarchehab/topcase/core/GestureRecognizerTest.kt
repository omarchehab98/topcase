package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureRecognizerTest {

    private fun feed(r: GestureRecognizer, vararg frames: PadFrame): List<GestureAction> =
        frames.flatMap { r.onFrame(it) }

    @Test fun singleTapIsLeftClick() {
        val out = feed(
            GestureRecognizer(),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0),
            PadFrame(PadPhase.UP, 1, 102f, 101f, 80),
        )
        assertEquals(listOf(GestureAction.LeftClick), out)
    }

    @Test fun oneFingerDragEmitsMoveNotClick() {
        val out = feed(
            GestureRecognizer(),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0),
            PadFrame(PadPhase.MOVE, 1, 140f, 100f, 16),
            PadFrame(PadPhase.UP, 1, 140f, 100f, 40),
        )
        assertTrue(out.any { it is GestureAction.Move })
        assertFalse(out.contains(GestureAction.LeftClick))
    }

    @Test fun aStillSlowTapClicks() {
        val out = feed(GestureRecognizer(), PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.MOVE, 1, 106f, 100f, 200), PadFrame(PadPhase.UP, 1, 106f, 100f, 312))
        assertEquals(listOf(GestureAction.LeftClick), out)
    }

    @Test fun aDoubleTapIsTwoClicksEvenWithAnEmptyMove() {
        val out = feed(GestureRecognizer(), PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.UP, 1, 100f, 100f, 62),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 180), PadFrame(PadPhase.MOVE, 1, 101f, 100f, 200), PadFrame(PadPhase.UP, 1, 101f, 100f, 238))
        assertEquals(listOf(GestureAction.LeftClick, GestureAction.LeftClick), out)
    }

    @Test fun aDragLosesNothingToItsSlop() {
        val out = feed(GestureRecognizer(), PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.UP, 1, 100f, 100f, 62),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 180), PadFrame(PadPhase.MOVE, 1, 104f, 100f, 200), PadFrame(PadPhase.MOVE, 1, 110f, 100f, 210))
        assertEquals(listOf(GestureAction.LeftClick, GestureAction.DragStart, GestureAction.DragMove(10f, 0f)), out)
    }

    @Test fun anUnsteadyTwoFingerTapStillRightClicks() {
        val out = feed(GestureRecognizer(), PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.DOWN, 2, 100f, 100f, 40),
            PadFrame(PadPhase.MOVE, 2, 100f, 125f, 150), PadFrame(PadPhase.UP, 2, 100f, 125f, 320))
        assertEquals(GestureAction.RightClick, out.last())
    }

    @Test fun twoFingerTapIsRightClick() {
        val out = feed(
            GestureRecognizer(),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0),
            PadFrame(PadPhase.DOWN, 2, 100f, 100f, 10),
            PadFrame(PadPhase.UP, 0, 101f, 101f, 60),
        )
        assertEquals(listOf(GestureAction.TwoFingers, GestureAction.RightClick), out)
    }

    @Test fun twoFingerDragIsScroll() {
        val out = feed(
            GestureRecognizer(),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0),
            PadFrame(PadPhase.DOWN, 2, 100f, 100f, 10),
            PadFrame(PadPhase.MOVE, 2, 100f, 130f, 26),
        )
        assertTrue(out.any { it is GestureAction.Scroll })
    }

    @Test fun framesBeforeDownAreIgnored() {
        val r = GestureRecognizer()
        assertTrue(r.onFrame(PadFrame(PadPhase.MOVE, 1, 10f, 10f, 0)).isEmpty())
        assertTrue(r.onFrame(PadFrame(PadPhase.UP, 1, 10f, 10f, 10)).isEmpty())
    }

    @Test fun tapThenHoldDragEmitsDragSequence() {
        val out = feed(
            GestureRecognizer(),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0),
            PadFrame(PadPhase.UP, 1, 100f, 100f, 60),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 120),
            PadFrame(PadPhase.MOVE, 1, 150f, 100f, 140),
            PadFrame(PadPhase.UP, 1, 150f, 100f, 180),
        )
        assertTrue(out.contains(GestureAction.DragStart))
        assertTrue(out.any { it is GestureAction.DragMove })
        assertTrue(out.contains(GestureAction.DragEnd))
    }
}
