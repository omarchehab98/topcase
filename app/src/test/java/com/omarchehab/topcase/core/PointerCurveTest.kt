package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PointerCurveTest {
    private fun travel(pxPerFrame: Float, frames: Int = 30): Float {
        val c = PointerCurve()
        return (0 until frames).sumOf { (pxPerFrame * c.gain(pxPerFrame, 0f, 1000L + it * 10)).toDouble() }.toFloat()
    }

    @Test fun `slow is precise and fast reaches further`() {
        assertEquals(30 * PointerCurve.SLOW, travel(1f), 1f)
        assertTrue(travel(20f) > 20 * 30 * 1.4f)
    }

    @Test fun `the jump that starts a movement is not taken for speed`() {
        assertEquals(PointerCurve.SLOW, PointerCurve().gain(40f, 0f, 1000L), 0f)
    }

    @Test fun `gain never drops as speed rises`() {
        val gains = (0..40).map { PointerCurve.at(it / 10f) }
        assertEquals(gains.sorted(), gains)
        assertEquals(PointerCurve.FAST, gains.last(), 0.001f)
    }

    @Test fun `a fast move does not carry over after a pause`() {
        val c = PointerCurve()
        repeat(20) { c.gain(30f, 0f, 1000L + it * 10) }
        assertEquals(PointerCurve.SLOW, c.gain(1f, 0f, 3000L), 0.01f)
    }

    @Test fun `repeated or backward timestamps are harmless`() {
        val c = PointerCurve()
        for (t in listOf(1000L, 1000L, 990L, 1010L)) assertTrue(c.gain(5f, 5f, t) in PointerCurve.SLOW..PointerCurve.FAST)
    }
}
