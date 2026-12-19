package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ScrollTouchTest {
    private fun touch() = ScrollTouch().apply { height = 1000f }

    /** Pieces join up, stay on screen, and no touch is pressed and let go without moving (a tap). */
    private fun check(pieces: List<ScrollTouch.Piece>) {
        var at: Float? = null
        var moved = 0f
        for (p in pieces) {
            at?.let { assertEquals(it, p.fromY, 0f) }
            assertTrue("$p", p.fromY in 1f..999f && p.toY in 1f..999f)
            moved = if (at == null) abs(p.toY - p.fromY) else moved + abs(p.toY - p.fromY)
            if (p.lift) assertTrue("tap in $pieces", moved >= ScrollTouch.MIN_SCROLL)
            at = if (p.lift) null else p.toY
        }
    }

    @Test fun `content moves exactly as far as asked, then rests before lifting`() {
        val t = touch(); val out = mutableListOf<ScrollTouch.Piece>()
        repeat(20) { t.move(500f, -10f); t.next()?.let(out::add) }
        t.end()
        while (true) out += t.next() ?: break
        check(out)
        assertEquals(-200f, out.sumOf { (it.toY - it.fromY).toDouble() }.toFloat(), 1f)
        assertEquals(ScrollTouch.Piece(out.last().fromY, out.last().fromY, ScrollTouch.SETTLE_MS, true), out.last())
    }

    @Test fun `resting fingers keep hold`() {
        val t = touch(); t.move(500f, 50f); t.next()
        repeat(5) { assertFalse(t.next()!!.lift) }
    }

    @Test fun `jitter never touches the monitor, nor adds up across gestures`() {
        val t = touch()
        repeat(5) { t.move(500f, 15f); assertNull(t.next()); t.end() }
        assertNull(t.next())
    }

    @Test fun `a flick leaves from where the touch is`() {
        val t = touch(); t.move(500f, 60f); val first = t.next()!!
        t.flick(500f, 3000f)
        val last = t.next()!!
        check(listOf(first, last))
        assertEquals(3f, (last.toY - last.fromY) / last.durationMs, 0.01f)
        assertTrue(last.lift)
        assertNull(t.next())
    }

    @Test fun `without room a flick lets go and flicks from the pointer`() {
        val t = touch(); t.move(900f, 60f); val out = mutableListOf(t.next()!!)
        t.flick(900f, 5000f)
        while (true) out += t.next() ?: break
        check(out)
        assertTrue(out.last().lift && out.last().toY > out.last().fromY)
    }

    @Test fun `at a screen edge it still scrolls and never taps`() {
        for (y in listOf(0f, 1f, 500f, 999f, 1000f)) for (dy in listOf(-30f, 30f)) {
            val t = touch(); val out = mutableListOf<ScrollTouch.Piece>()
            repeat(100) { t.move(y, dy); t.next()?.let(out::add) }
            t.end()
            while (true) out += t.next() ?: break
            check(out)
            assertEquals(100 * dy, out.sumOf { (it.toY - it.fromY).toDouble() }.toFloat(), ScrollTouch.MIN_SCROLL)
        }
    }

    private fun drain(t: ScrollTouch, out: MutableList<ScrollTouch.Piece>) { while (true) out += t.next() ?: break }

    @Test fun `catching stops at once, never taps and ends where it began`() {
        for (y in listOf(1f, 500f, 999f)) for (waits in 0..6) {
            val t = touch(); t.catch(y); val out = mutableListOf(t.next()!!)
            assertEquals(0f, out[0].toY - out[0].fromY, 0f)
            repeat(waits) { out += t.next()!! }
            t.end(); drain(t, out)
            assertTrue(out.any { abs(it.toY - it.fromY) >= t.tapSlop })
            assertEquals(out.first().fromY, out.last().toY, 0f)
            assertEquals(1, out.count { it.lift })
        }
    }

    @Test fun `a tap over before the touch went out still catches`() {
        val t = touch(); t.flick(500f, 3000f); t.next(); t.catch(500f); t.end()
        val out = mutableListOf<ScrollTouch.Piece>(); drain(t, out)
        assertTrue(out.last().lift && out.size >= 4)
        assertNull(t.next())
    }

    @Test fun `caught content can be scrolled or flung on without the wiggle`() {
        val t = touch(); t.catch(500f); val out = mutableListOf(t.next()!!)
        t.move(500f, -60f); out += t.next()!!
        assertEquals(-60f, out[1].toY - out[1].fromY, 0f)
        t.flick(500f, -3000f); drain(t, out)
        assertEquals(3, out.size); assertTrue(out.last().lift)
    }

    @Test fun `after a cancel the next scroll starts afresh`() {
        val t = touch(); t.move(500f, 60f); t.next(); t.cancelled()
        assertNull(t.next())
        t.move(400f, 30f)
        assertEquals(400f, t.next()!!.fromY, 0f)
    }
}
