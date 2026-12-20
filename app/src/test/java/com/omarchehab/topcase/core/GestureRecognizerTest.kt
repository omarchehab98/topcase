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

    @Test fun threeFingersSpreadTheWindowsOnce() {
        for ((to, open) in listOf(200f to true, 800f to false)) {
            val r = GestureRecognizer()
            feed(r, PadFrame(PadPhase.DOWN, 1, 100f, 500f, 0), PadFrame(PadPhase.DOWN, 2, 100f, 500f, 10), PadFrame(PadPhase.DOWN, 3, 100f, 500f, 20))
            assertEquals(listOf(GestureAction.Spread(open)), feed(r, PadFrame(PadPhase.MOVE, 3, 100f, 500f + (to - 500f) / 3, 40), PadFrame(PadPhase.MOVE, 3, 100f, to, 60),
                PadFrame(PadPhase.MOVE, 3, 100f, 500f, 80), PadFrame(PadPhase.UP, 3, 100f, 500f, 90), PadFrame(PadPhase.UP, 1, 100f, 500f, 100)))
        }
    }

    @Test fun threeFingersDoNothingElse() {
        for (reader in listOf(true, false)) {
            val r = GestureRecognizer().apply { this.reader = reader }
            val landed = feed(r, PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.DOWN, 2, 100f, 100f, 10), PadFrame(PadPhase.DOWN, 3, 100f, 100f, 20))
            assertEquals("what two fingers caught is let go", listOf(GestureAction.Catch, GestureAction.ScrollEnd), landed)
            assertEquals(emptyList<GestureAction>(), feed(r, PadFrame(PadPhase.MOVE, 3, 100f, 200f, 60), PadFrame(PadPhase.UP, 3, 100f, 200f, 70),
                PadFrame(PadPhase.MOVE, 2, 100f, 500f, 90), PadFrame(PadPhase.UP, 2, 100f, 500f, 95), PadFrame(PadPhase.UP, 1, 100f, 500f, 100)))
            assertTrue("and the next touch is as ever", feed(r, PadFrame(PadPhase.DOWN, 1, 100f, 100f, 900), PadFrame(PadPhase.UP, 1, 100f, 100f, 950)).any { it == GestureAction.LeftClick })
        }
    }

    @Test fun twoFingerTapIsRightClick() {
        val out = feed(
            GestureRecognizer(),
            PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0),
            PadFrame(PadPhase.DOWN, 2, 100f, 100f, 10),
            PadFrame(PadPhase.UP, 0, 101f, 101f, 60),
        )
        assertEquals(listOf(GestureAction.Catch, GestureAction.RightClick), out)
    }

    private fun held(r: GestureRecognizer) = feed(r, PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.UP, 1, 100f, 100f, 60), PadFrame(PadPhase.DOWN, 1, 105f, 100f, 160))

    @Test fun aFingerLandingInADragPullsOn() {
        val r = GestureRecognizer(); held(r); feed(r, PadFrame(PadPhase.MOVE, 1, 900f, 100f, 300))
        val out = feed(r, PadFrame(PadPhase.DOWN, 2, 900f, 100f, 400, 200f, 300f), PadFrame(PadPhase.MOVE, 2, 900f, 100f, 410, 200f, 300f),
            PadFrame(PadPhase.MOVE, 2, 900f, 100f, 420, 230f, 302f), PadFrame(PadPhase.UP, 2, 900f, 100f, 500, 230f, 302f),
            PadFrame(PadPhase.MOVE, 1, 230f, 302f, 510), PadFrame(PadPhase.MOVE, 1, 240f, 302f, 520), PadFrame(PadPhase.UP, 1, 240f, 302f, 530))
        assertEquals(listOf(GestureAction.DragMove(30f, 2f), GestureAction.DragMove(10f, 0f), GestureAction.DragEnd), out)
    }

    @Test fun aTapThenAFingerAtRestHoldsOn() {
        val r = GestureRecognizer(); assertEquals(listOf(GestureAction.LeftClick), held(r)); assertTrue(r.mayHold)
        assertEquals(listOf(GestureAction.DragStart, GestureAction.DragMove(0f, 0f)), r.onRest()); assertFalse(r.mayHold); assertTrue(r.onRest().isEmpty())
        assertEquals(listOf(GestureAction.DragMove(3f, 0f), GestureAction.DragEnd), feed(r, PadFrame(PadPhase.MOVE, 1, 108f, 100f, 700), PadFrame(PadPhase.UP, 1, 108f, 100f, 900)))
        feed(r, PadFrame(PadPhase.DOWN, 1, 500f, 500f, 5000)); assertFalse(r.mayHold); assertTrue(r.onRest().isEmpty()) // no tap before it
    }

    @Test fun aTouchTakenAwayAsksForNothing() {
        val r = GestureRecognizer()
        assertTrue(feed(r, PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.UP, 1, 100f, 100f, 80, cancelled = true)).isEmpty())
        held(r); r.onRest(); assertEquals(listOf(GestureAction.DragEnd), feed(r, PadFrame(PadPhase.UP, 2, 105f, 100f, 400, cancelled = true)))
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

    private fun reader() = GestureRecognizer().apply { reader = true }
    private fun f(phase: PadPhase, n: Int, y: Float, ms: Long) = PadFrame(phase, n, 100f, y, ms)

    @Test fun inReaderModeOneFingerScrollsLikeTwo() {
        fun moves(n: Int) = arrayOf(f(PadPhase.MOVE, n, 90f, 16), f(PadPhase.MOVE, n, 50f, 32), f(PadPhase.MOVE, n, 0f, 48), f(PadPhase.UP, n, 0f, 56))
        val one = feed(reader(), f(PadPhase.DOWN, 1, 100f, 0), *moves(1))
        val two = feed(GestureRecognizer(), f(PadPhase.DOWN, 1, 100f, 0), f(PadPhase.DOWN, 2, 100f, 0), *moves(2))
        assertEquals(GestureAction.Catch, one.first())
        assertTrue(one.last() is GestureAction.Flick); assertEquals(two.last(), one.last())
        fun far(l: List<GestureAction>) = l.filterIsInstance<GestureAction.Scroll>().sumOf { it.dy.toDouble() }
        assertEquals(far(two), far(one), 0.01)
        assertEquals(GestureAction.ScrollEnd, feed(reader(), f(PadPhase.DOWN, 1, 100f, 0), f(PadPhase.MOVE, 1, 50f, 30), f(PadPhase.UP, 1, 50f, 400)).last())
    }

    @Test fun inReaderModeTwoFingersMoveThePointer() {
        val out = feed(reader(), f(PadPhase.DOWN, 1, 100f, 0), f(PadPhase.DOWN, 2, 100f, 20), f(PadPhase.MOVE, 2, 140f, 40), f(PadPhase.MOVE, 2, 160f, 50), f(PadPhase.UP, 2, 160f, 60))
        assertEquals(listOf(GestureAction.Catch, GestureAction.ScrollEnd, GestureAction.Move(0f, 40f), GestureAction.Move(0f, 20f)), out)
    }

    @Test fun inReaderModeASecondFingerEndsTheScroll() {
        val out = feed(reader(), f(PadPhase.DOWN, 1, 100f, 0), f(PadPhase.MOVE, 1, 140f, 20), f(PadPhase.DOWN, 2, 140f, 40), f(PadPhase.MOVE, 2, 150f, 50), f(PadPhase.UP, 2, 150f, 60))
        assertEquals(listOf(GestureAction.Catch, GestureAction.Scroll(0f, 40f), GestureAction.ScrollEnd, GestureAction.Move(0f, 10f)), out)
    }

    @Test fun inReaderModeTapsStayTaps() {
        val r = reader()
        assertEquals(listOf(GestureAction.Catch, GestureAction.LeftClick), feed(r, f(PadPhase.DOWN, 1, 100f, 0), f(PadPhase.MOVE, 1, 106f, 40), f(PadPhase.UP, 1, 106f, 60)))
        // Scrolling right after a tap scrolls.
        assertTrue(feed(r, f(PadPhase.DOWN, 1, 100f, 160), f(PadPhase.MOVE, 1, 150f, 180)).last() is GestureAction.Scroll)
        assertEquals(listOf(GestureAction.Catch, GestureAction.RightClick), feed(reader(), f(PadPhase.DOWN, 1, 100f, 0), f(PadPhase.DOWN, 2, 100f, 20), f(PadPhase.MOVE, 2, 120f, 40), f(PadPhase.UP, 2, 120f, 60)))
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

    @Test fun aStrokeAwayFromTheLastTapMovesThePointer() {
        val out = feed(GestureRecognizer(), PadFrame(PadPhase.DOWN, 1, 100f, 100f, 0), PadFrame(PadPhase.UP, 1, 100f, 100f, 62),
            PadFrame(PadPhase.DOWN, 1, 450f, 100f, 250), PadFrame(PadPhase.MOVE, 1, 490f, 100f, 270))
        assertEquals(listOf(GestureAction.LeftClick, GestureAction.Move(40f, 0f)), out)
    }
}
