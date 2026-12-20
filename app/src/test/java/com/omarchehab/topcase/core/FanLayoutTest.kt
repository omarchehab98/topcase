package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class FanLayoutTest {
    private fun fan(x: Float, y: Float, bottom: Float = 900f, count: Int = 3) = FanLayout.around(x, y, count, 84f, 32f, 411f, 80f, bottom)
    private fun open(count: Int) = fan(205f, 500f, count = count)
    private fun same(a: Point, b: Point) { assertEquals(a.x, b.x, 0.01f); assertEquals(a.y, b.y, 0.01f) }
    /** Degrees from straight up, to the right. */
    private fun angle(p: Point) = Math.toDegrees(kotlin.math.atan2(p.x - 205.0, 500.0 - p.y))

    @Test fun `one takes the middle of three, and two its ends`() {
        val three = open(3)
        assertEquals(listOf(-50.0, 0.0, 50.0), three.map { Math.round(angle(it)).toDouble() })
        same(three[1], open(1).single())
        same(three[0], open(2)[0]); same(three[2], open(2)[1])
    }

    @Test fun `a fourth fits between the ends, which stay`() {
        val four = open(4)
        same(open(3).first(), four.first()); same(open(3).last(), four.last())
        assertEquals(-50 / 3.0, angle(four[1]), 0.01); assertEquals(50 / 3.0, angle(four[2]), 0.01)
    }

    @Test fun `from five on, the ends are level with the finger`() {
        for (n in 5..6) {
            same(Point(121f, 500f), open(n).first()); same(Point(289f, 500f), open(n).last())
            for ((i, p) in open(n).withIndex()) assertEquals(-90 + i * 180.0 / (n - 1), angle(p), 0.01)
        }
    }

    @Test fun `buttons never touch, wherever the finger lifts`() {
        for (n in 1..6) for (bottom in listOf(350f, 900f)) for (x in 1..410 step 12) for (y in 81..bottom.toInt() step 12) {
            val p = fan(x.toFloat(), y.toFloat(), bottom, n)
            if (n <= 4 || bottom == 900f) assertEquals("$n at $x $y", n, p.size)
            for ((i, a) in p.withIndex()) {
                assertTrue("$n at $x $y", hypot(a.x - x, a.y - y) > 60f)
                for (b in p.drop(i + 1)) assertTrue("$n at $x $y", hypot(a.x - b.x, a.y - b.y) > 56f)
            }
        }
    }

    @Test fun `opens above the finger where there is room`() {
        val p = fan(205f, 500f)
        assertTrue(p.all { it.y < 500f })
        assertTrue(p[0].x < p[1].x && p[1].x < p[2].x)
        for (b in p) assertEquals(84f, hypot(b.x - 205f, b.y - 500f), 0.1f)
        assertTrue(hypot(p[0].x - p[1].x, p[0].y - p[1].y) > 64f)
    }

    @Test fun `turns away from edges and corners, staying clear of the finger`() {
        for (bottom in listOf(350f, 900f)) for (x in 1..410 step 12) for (y in 81..bottom.toInt() step 12) for (b in fan(x.toFloat(), y.toFloat(), bottom).also { assertEquals("$x $y", 3, it.size) }) {
            assertTrue("$x $y", b.x in 32f..379f && b.y in 112f..bottom - 32)
            assertTrue("$x $y", hypot(b.x - x, b.y - y) > 50f)
        }
    }

    @Test fun `reads from left to right, also below a finger at the top`() {
        for (n in 2..4) for (bottom in listOf(350f, 900f)) for (x in 1..410 step 12) for (y in 81..bottom.toInt() step 12) {
            val p = fan(x.toFloat(), y.toFloat(), bottom, n); assertTrue("$n at $x $y", p.first().x <= p.last().x + 1)
        }
        fan(205f, 85f, count = 4).let { p -> assertTrue(p.all { it.y > 85f }); assertEquals(p.sortedBy { it.x }, p) }
    }

    @Test fun `stays away from a trackpad too low for it`() {
        assertTrue(fan(205f, 110f, bottom = 140f).isEmpty())
    }

    @Test fun `is a row beside the finger where the trackpad is low`() {
        for (x in listOf(20f, 300f, 900f)) {
            val p = FanLayout.around(x, 110f, 2, 84f, 32f, 923f, 80f, 150f)
            assertEquals(2, p.size); assertEquals(p[0].y, p[1].y); assertEquals(64f, p[1].x - p[0].x, 0.01f)
            assertTrue(p.all { kotlin.math.abs(it.x - x) >= 84f && it.y in 112f..118f })
        }
    }
}
