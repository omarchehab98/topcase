package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Drag.*
import com.omarchehab.topcase.core.Drag.Event.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules that hold in everything up to six events can lead to. */
class DragTest {
    private val points = listOf(Point(10f, 10f), Point(20.4f, 30f))
    private val events = points.flatMap { listOf(Grab(it), To(it), Drop(it)) } + Done + Taken
    private val all = generateSequence(setOf<Drag>(Off)) { seen -> seen + seen.flatMap { s -> events.map(s::on) } }.elementAt(6)
    private val held = all.filterIsInstance<Held>()

    @Test fun `nothing happens before something is picked up`() { for (e in events) if (e !is Grab) assertEquals(Off, Off.on(e)) }

    @Test fun `a piece goes somewhere and starts where the last one ended`() {
        for (s in held) { assertNotEquals(s.piece.from, s.piece.to); (s.on(Done) as? Held)?.let { assertEquals(s.piece.to, it.piece.from) } }
    }

    @Test fun `moving never sends a second piece`() { for (s in held) for (p in points) assertSame(s.piece, (s.on(To(p)) as Held).piece) }

    @Test fun `it lifts only to drop`() { for (s in held) if (s.piece.lift) assertTrue(s.drops) }

    @Test fun `once let go it is over in two pieces, whatever the pointer does`() {
        for (s in held) for (p in points) for (q in points) assertEquals(Off, s.on(Drop(p)).on(To(q)).on(Done).on(To(q)).on(Done))
    }

    @Test fun `taken away it is held again by a movement, and let go of without a tap`() {
        for (s in held.filter { !it.drops }) for (p in points) {
            val was = s.on(Taken) as Ready
            assertEquals(false, was.taps); assertEquals(s.piece.to, (was.on(To(p)) as Held).piece.from); assertEquals(Off, was.on(Drop(p)))
        }
    }
}
