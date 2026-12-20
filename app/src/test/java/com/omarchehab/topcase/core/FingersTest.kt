package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FingersTest {
    /** Every way of five frames, while the monitor and the windows in sight change with each. */
    @Test fun `a touch keeps its owner from the first finger to the last`() {
        fun go(fingers: Fingers, down: Int, owner: Fingers.Down?, n: Int) {
            if (n == 5) return
            fun frame(phase: PadPhase, count: Int, cancelled: Boolean = false) {
                val f = PadFrame(phase, count, 0f, 0f, n.toLong(), cancelled = cancelled)
                val touch = fingers.touch(n, n % 2 == 0)
                assertEquals(owner ?: Fingers.Down(n, n % 2 == 0), touch)
                val left = if (cancelled) 0 else if (phase == PadPhase.UP) count - 1 else count
                assertEquals("$f", left > 0, f.leavesFingers)
                go(if (f.leavesFingers) touch else Fingers.Up(n.toLong()), left, touch.takeIf { left > 0 }, n + 1)
            }
            if (down < 3) frame(PadPhase.DOWN, down + 1)
            if (down > 0) { frame(PadPhase.MOVE, down); frame(PadPhase.UP, down); frame(PadPhase.UP, down, cancelled = true) }
        }
        go(Fingers.Up(0), 0, null, 0)
    }
}
