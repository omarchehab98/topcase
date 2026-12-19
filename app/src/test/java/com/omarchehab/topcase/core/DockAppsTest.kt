package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DockAppsTest {
    private val dock = DockApps(listOf("a", "b", "c"))

    @Test fun `opened apps are recent, newest first, unless pinned`() =
        assertEquals(DockApps(listOf("a", "b", "c"), listOf("x", "y")), dock.opened("x").opened("y").opened("a").opened("x"))

    @Test fun `pins where dropped, and moves`() {
        assertEquals(listOf("a", "x", "b", "c"), dock.opened("x").pin("x", 1).pinned)
        assertTrue(dock.opened("x").pin("x", 1).recent.isEmpty())
        assertEquals(listOf("b", "c", "a"), dock.pin("a", 2).pinned); assertEquals(listOf("c", "a", "b"), dock.pin("c", 0).pinned)
        assertEquals(dock, dock.pin("b", 1)); assertEquals(listOf("a", "b", "c", "z"), dock.pin("z", 99).pinned)
    }

    @Test fun `holds six pinned apps`() {
        val six = DockApps(listOf("1", "2", "3", "4", "5", "6"), listOf("x"))
        assertTrue(six.full); assertEquals(six, six.pin("x", 0)); assertEquals(listOf("2", "1", "3", "4", "5", "6"), six.pin("1", 1).pinned)
    }

    @Test fun `unpinned, removed and uninstalled apps are gone`() {
        assertEquals(DockApps(listOf("a", "c"), listOf("x")), dock.opened("x").unpin("b")); assertEquals(dock, dock.pin("x", 1).unpin("x"))
        assertEquals(DockApps(listOf("a", "c")), dock.remove("b")); assertEquals(dock, dock.opened("x").remove("x"))
        assertEquals(DockApps(listOf("c"), listOf("x")), dock.opened("y").opened("x").only(setOf("c", "x")))
    }

    @Test fun `survives saving, also from 0_11`() {
        for (d in listOf(DockApps(), dock, dock.opened("x"), DockApps(recent = listOf("x")))) assertEquals(d, DockApps.load(d.save()))
        assertEquals(dock, DockApps.load("a\nb\nc\n\nb\na")) // there the second list was when pinned apps were used
    }

    @Test fun `centered, and up to a fifth larger when there are few`() {
        assertEquals(1.2f, DockLayout(400f, 1f, 2, 0).scale, 0.001f); assertEquals(1f, DockLayout(400f, 1f, 6, 1).scale, 0.001f)
        val scales = (3..7).map { DockLayout(400f, 1f, it, 0).scale }; assertEquals(scales.sortedDescending().distinct(), scales)
        for (p in 0..6) for (r in 0..DockLayout.recentRoom(395f, p)) {
            val l = DockLayout(395f, 1f, p, r); if (p + r == 0) continue
            assertEquals(395f, l.centers.first() + l.centers.last(), 0.01f); assertTrue(l.centers.first() >= 27f * l.scale - 0.01f)
        }
    }

    @Test fun `a line only between two groups`() {
        assertNull(DockLayout(400f, 1f, 3, 0).divider); assertNull(DockLayout(400f, 1f, 0, 3).divider)
        val l = DockLayout(400f, 1f, 3, 2); assertEquals((l.centers[2] + l.centers[3]) / 2, l.divider!!, 0.01f)
    }

    private val slots = listOf(0f, 100f, 200f, 300f)
    private fun path(r: Reorder, vararg xs: Int) = xs.map { r.moveTo(it.toFloat(), slots) }

    @Test fun `icons make way a third of the way there, in both directions`() {
        assertEquals(listOf(1, 1, 2, 2, 3), path(Reorder(100f, 1), 115, 129, 131, 229, 231))
        assertEquals(listOf(2, 2, 1, 1, 0), path(Reorder(200f, 2), 185, 171, 169, 71, 69))
    }

    @Test fun `turning back swaps back, a wobble doesn't`() {
        assertEquals(listOf(2, 2, 1), path(Reorder(100f, 1), 140, 130, 127)); assertEquals(listOf(1, 1), path(Reorder(100f, 1), 108, 96))
        assertEquals(listOf(3, 0), path(Reorder(0f, 0), 900, -50)) // and fast swipes skip places
    }

    @Test fun `there is always room for a recent app`() {
        assertEquals(1, DockLayout.recentRoom(395f, 6)); assertEquals(3, DockLayout.recentRoom(395f, 3)); assertEquals(3, DockLayout.recentRoom(900f, 6))
    }
}
