package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Focus.Event.*
import com.omarchehab.topcase.core.Focus.Need
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules that hold whoever has input focus. */
class FocusTest {
    private val events = listOf(Taken, Gone) + Need.entries.flatMap { listOf(Needed(it), Done(it)) }
    private val all = generateSequence(setOf(Focus())) { seen -> (seen + seen.flatMap { s -> events.map(s::on) }).takeIf { it.size > seen.size } }.last()

    @Test fun `it yields only to a monitor, and never while something needs it`() {
        assertEquals(2 * 16, all.size)
        for (f in all) assertEquals("$f", f.monitor && f.needs.isEmpty(), f.yields)
    }

    @Test fun `what borrows it gives it back`() {
        for (f in all.filter { it.yields }) for (n in Need.entries) { assertFalse(f.on(Needed(n)).yields); assertEquals(f, f.on(Needed(n)).on(Done(n))) }
    }

    @Test fun `it goes back once the last need is over`() {
        for (f in all.filter { it.monitor }) assertTrue(f.needs.fold(f) { g, n -> g.on(Done(n)) }.yields)
    }

    @Test fun `a click on the monitor ends all but the way back`() { for (f in all) assertEquals(Need.BACK in f.needs, !f.on(Taken).yields) }

    @Test fun `without a monitor nothing yields`() { for (f in all) for (e in events - Taken) assertFalse(f.on(Gone).on(e).yields) }
}
