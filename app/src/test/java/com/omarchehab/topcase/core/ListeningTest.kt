package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Listening.Ending
import com.omarchehab.topcase.core.Listening.Event.*
import com.omarchehab.topcase.core.Listening.Off
import com.omarchehab.topcase.core.Listening.On
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules that hold in every state dictation can get into. */
class ListeningTest {
    private val events = listOf(Start, Stop, Hurry, Done, Cancel, Press(Key.Press(1)), Press(Key.Press(2)))
    private val all = generateSequence(setOf<Listening>(Off)) { seen -> (seen + seen.flatMap { s -> events.map(s::on) }).takeIf { it.size > seen.size } }.last()

    @Test fun `off, on, or ending in six ways`() = assertEquals(2 + 2 * 3, all.size)

    @Test fun `the button does what it shows`() { for (s in all) { assertTrue("$s", s.on(Start).hears); assertFalse("$s", s.on(Stop).hears) } }

    @Test fun `it always ends`() { for (s in all) { assertFalse("$s", s.on(Done) is Ending); assertEquals(Off, s.on(Cancel)) } }

    @Test fun `a key waits until the last words are in, whatever the button does`() {
        for (s in all.filterIsInstance<Ending>()) for (e in listOf(Start, Stop)) assertEquals("$s", s.key, (s.on(e) as Ending).key)
    }

    @Test fun `no key waits behind another`() { for (s in all) assertNull("$s", (s.on(Hurry) as? Ending)?.key) }

    @Test fun `only a start turns it on`() { for (e in events - Start) assertEquals(Off, Off.on(e)) }
}
