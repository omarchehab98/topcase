package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Screen.Event.Beside
import com.omarchehab.topcase.core.Screen.Event.Closed
import com.omarchehab.topcase.core.Screen.Event.Opened
import com.omarchehab.topcase.core.Screen.Event.Read
import com.omarchehab.topcase.core.Screen.Event.Show
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTest {
    private val events = Panel.entries.map(::Show) + listOf(Read(true), Read(false)) +
        Find.entries.flatMap { listOf(Opened(it, true), Opened(it, false), Closed(it)) } + Gear.entries.map(::Beside)

    /** Every screen there can be: whatever is reached from the first by any presses in any order. */
    private val all = generateSequence(setOf(Screen())) { seen -> (seen + seen.flatMap { s -> events.map(s::on) }).takeIf { it.size > seen.size } }.last()

    @Test fun `there are twenty screens for each gear with Topcase's keyboard, ten without, and no impossible one`() {
        assertEquals(Gear.entries.count { it.keys } * 2 * 2 * (1 + 2 * 2) + Gear.entries.count { !it.keys } * 2 * (1 + 2 * 2), all.size)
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

    @Test fun `the switch does what it shows, and a list stays`() {
        for (s in all.filter { it.gear.keys }) for (p in Panel.entries) s.on(Show(p)).let { assertEquals("$s $p", p == Panel.KEYBOARD, it.keys); assertEquals(s.open, it.open) }
    }

    @Test fun `keys that came for a search go with it`() {
        val s = Screen(Panel.DOCK).on(Opened(Find.APPS, true))
        for (way in listOf(listOf(), listOf(Panel.DOCK), listOf(Panel.DOCK, Panel.KEYBOARD))) assertEquals(Screen(Panel.DOCK), way.fold(s) { t, p -> t.on(Show(p)) }.on(Closed(Find.APPS)))
        assertEquals("the Dock was asked for", Panel.DOCK, Screen(Panel.KEYBOARD).on(Opened(Find.APPS, true)).on(Show(Panel.DOCK)).on(Closed(Find.APPS)).panel)
    }

    @Test fun `the keys are up for the keyboard and for a search`() {
        for (s in all) assertEquals("$s", s.gear.keys && (s.searching || s.open == null && s.panel == Panel.KEYBOARD), s.keys)
    }

    @Test fun `a list gets what is typed exactly while it is open and searching, on Topcase's keys or real ones`() {
        for (s in all) { assertEquals("$s", s.open != null && s.searching, s.into != null); if (s.into != null) assertEquals(s.open, s.into) }
        for (s in all.filter { it.gear.keys }) assertEquals("$s", s.open != null && s.keys, s.into != null)
    }

    @Test fun `there is a wave only where the panels change places, and always for the switch`() {
        for (s in all) for (e in events) {
            if (s.waves(e)) assertTrue("$s $e", s.on(e).keys != s.keys)
            if (e is Show) assertEquals("$s $e", s.on(e).keys != s.keys, s.waves(e))
        }
    }

    @Test fun `an icon picked up from a list has no wave under it`() {
        for (s in all) s.open?.let { assertFalse("$s", s.waves(Opened(it, false))) }
    }

    @Test fun `what comes or goes changes the panel and nothing else`() {
        for (s in all) for (g in Gear.entries) assertEquals(s.copy(gear = g, panel = s.on(Beside(g)).panel), s.on(Beside(g)))
    }

    @Test fun `a real keyboard keeps Topcase's away, the Dock stays and a list searches with the real keys`() {
        for (s in all.filter { !it.gear.keys }) {
            assertFalse("$s", s.keys)
            for (e in events.filter { it !is Beside || !it.gear.keys }) assertFalse("$s $e", s.on(e).keys)
        }
        for (s in all) for (g in Gear.entries.filter { !it.keys }) assertEquals("$s $g", s.copy(panel = Panel.DOCK, gear = g), s.on(Beside(g)))
    }

    @Test fun `the switch shows only where it can go`() {
        for (s in all) assertEquals("$s", s.gear.keys, s.switches)
    }

    @Test fun `the hand has the last word until something comes that has another answer`() {
        for (s in all.filter { it.gear.keys }) for (p in Panel.entries) for (g in Gear.entries.filter { it.panel == s.gear.panel && it.keys }) s.copy(open = null, searching = false).on(Show(p)).let { assertEquals("$s $g", p, it.on(Beside(g)).panel) }
    }

    @Test fun `what leaves takes nothing along`() {
        val less = listOf(Gear.BOTH to Gear.KEYBOARD, Gear.BOTH to Gear.MOUSE, Gear.BOTH to Gear.NONE, Gear.KEYBOARD to Gear.NONE, Gear.MOUSE to Gear.NONE)
        for (s in all) for ((from, to) in less) if (s.gear == from) assertEquals("$s $to", s.panel, s.on(Beside(to)).panel)
    }

    @Test fun `the row is the same three in every view`() {
        for (s in all) for (listening in listOf(true, false)) {
            val row = s.row(listening)
            assertEquals(3, row.size)
            assertEquals(Screen.Button.CLIPBOARD, row[0])
            assertEquals(s.panel.other.label, row[1].label)
            assertTrue(row[2] == if (listening) Screen.Button.STOP else Screen.Button.DICTATE)
        }
    }
}
