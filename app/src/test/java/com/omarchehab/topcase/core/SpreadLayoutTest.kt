package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpreadLayoutTest {
    private fun of(w: List<Pane>) = SpreadLayout.of(w, 2560f, 1440f, 60f, 48f)
    private val full = Pane(0f, 0f, 2560f, 1400f)

    @Test fun `all are in sight and apart, in their own shape`() {
        for (n in 1..12) {
            val from = List(n) { if (it % 3 == 0) full else Pane(it * 100f, it * 50f, it * 100f + 700f, it * 50f + 900f) }
            val to = of(from)
            assertEquals(n, to.size)
            for ((i, b) in to.withIndex()) {
                assertTrue("$n $b", b.left >= 0 && b.top >= 0 && b.right <= 2560 && b.bottom + 48 <= 1440)
                assertEquals(from[i].width / from[i].height, b.width / b.height, 0.01f)
                for (o in to.drop(i + 1)) assertTrue("$n: $b $o", b.right <= o.left || o.right <= b.left || b.bottom + 48 <= o.top || o.bottom + 48 <= b.top)
            }
        }
    }

    @Test fun `left stays left, and one alone steps back in the middle`() {
        val to = of(listOf(Pane(1280f, 0f, 2560f, 1400f), Pane(0f, 0f, 1280f, 1400f)))
        assertTrue(to[1].right < to[0].left)
        of(listOf(full)).single().let { assertEquals(1280f, it.x, 1f); assertTrue(it.width < 1600) }
    }
}
