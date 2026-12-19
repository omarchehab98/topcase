package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class FanLayoutTest {
    private fun fan(x: Float, y: Float, bottom: Float = 900f) = FanLayout.around(x, y, 3, 84f, 32f, 411f, 80f, bottom)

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

    @Test fun `stays away from a trackpad too low for it`() {
        assertTrue(fan(205f, 130f, bottom = 180f).isEmpty())
    }
}
