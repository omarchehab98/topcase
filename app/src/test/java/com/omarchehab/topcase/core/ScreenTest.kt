package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Screen.Event.Closed
import com.omarchehab.topcase.core.Screen.Event.Opened
import com.omarchehab.topcase.core.Screen.Event.Read
import com.omarchehab.topcase.core.Screen.Event.Show
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTest {
    private val events = Panel.entries.map(::Show) + listOf(Read(true), Read(false)) +
        Find.entries.flatMap { listOf(Opened(it, true), Opened(it, false), Closed(it)) }

    /** Every screen there can be: whatever is reached from the first by any presses in any order. */
    private val all = generateSequence(setOf(Screen())) { seen -> (seen + seen.flatMap { s -> events.map(s::on) }).takeIf { it.size > seen.size } }.last()

    @Test fun `there are twenty screens, and no impossible one`() {
        assertEquals(2 * 2 * (1 + 2 * 2), all.size)
        for (s in all) if (s.open == null) assertFalse("$s", s.searching)
    }

    @Test fun `only its own button changes reader mode`() {
        for (s in all) for (e in events) assertEquals("$s $e", if (e is Read) e.on else s.reader, s.on(e).reader)
    }

    @Test fun `reader mode changes nothing else`() {
        for (s in all) for (on in listOf(true, false)) assertEquals(s.copy(reader = on), s.on(Read(on)))
    }

    @Test fun `a list leads back to where it was opened`() {
        for (s in all.filter { it.open == null }) for (list in Find.entries) {
            assertEquals(s, s.on(Opened(list, true)).on(Closed(list)))
            assertEquals(s, s.on(Opened(list, true)).on(Opened(list, false)).on(Closed(list)))
        }
    }

    @Test fun `a list that gave way to another doesn't close it`() {
        val apps = Screen().on(Opened(Find.CLIPS, true)).on(Opened(Find.APPS, true))
        assertEquals(apps, apps.on(Closed(Find.CLIPS)))
    }

    @Test fun `the switch closes a list`() {
        for (s in all) for (p in Panel.entries) s.on(Show(p)).let { assertEquals(p, it.panel); assertNull(it.open) }
    }

    @Test fun `the keys are up for the keyboard and for a search`() {
        for (s in all) assertEquals("$s", s.searching || s.open == null && s.panel == Panel.KEYBOARD, s.keys)
    }

    @Test fun `the row is the same four in every view`() {
        for (s in all) for (listening in listOf(true, false)) {
            val row = s.row(listening)
            assertEquals(4, row.size)
            assertEquals(Screen.Button.CLIPBOARD, row[0])
            assertEquals(if (s.reader) Screen.Button.POINTER else Screen.Button.READER, row[1])
            assertEquals(s.panel.other.label, row[2].label)
            assertTrue(row[3] == if (listening) Screen.Button.STOP else Screen.Button.DICTATE)
        }
    }
}
