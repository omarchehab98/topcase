package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Orders.Event.*
import com.omarchehab.topcase.core.Orders.Order
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Rules that hold in everything up to five events can lead to. */
class OrdersTest {
    private val events = listOf(Open("a"), Open("b"), Press(Place.LEFT), Press(Place.RIGHT), Opened("a"), Done, Quit("a"), Quit("b"), Touched)
    private val all = generateSequence(setOf(Orders())) { seen -> seen + seen.flatMap { s -> events.map(s::on) } }.elementAt(5)

    @Test fun `icon, left, icon, right all happen, in that order`() {
        val o = listOf(Open("a"), Press(Place.LEFT), Open("b"), Press(Place.RIGHT)).fold(Orders()) { s, e -> s.on(e) }
        assertEquals(listOf(Order.Open("a"), Order.Put(Place.LEFT), Order.Open("b"), Order.Put(Place.RIGHT)), o.todo)
    }

    @Test fun `asking for more drops nothing asked before another app`() {
        for (s in all) { assertEquals(s.todo + Order.Open("c"), s.on(Open("c")).todo); if (s.todo.lastOrNull() !is Order.Put) assertEquals(s.todo + Order.Put(Place.CENTER), s.on(Press(Place.CENTER)).todo) }
    }

    @Test fun `presses of one button add up, and another button takes their place`() {
        for (s in all) for (n in 1..3) {
            val o = (1..n).fold(s.on(Press(Place.CENTER))) { t, _ -> t.on(Press(Place.LEFT)) }
            assertEquals(Order.Put(Place.LEFT, n), o.todo.last())
        }
        for (s in all) assertFalse("$s", s.todo.zipWithNext().any { (a, b) -> a is Order.Put && b is Order.Put })
    }

    @Test fun `a touch or an app that quits changes nothing asked for`() { for (s in all) for (e in listOf(Touched, Quit("a"))) assertEquals(s.todo, s.on(e).todo) }

    @Test fun `a window button is for the app opened last, once`() {
        for (s in all) { assertEquals("c", s.on(Opened("c")).opened); assertEquals(null, s.on(Done).opened); assertEquals(null, s.on(Opened("c")).on(Quit("c")).opened) }
    }
}
