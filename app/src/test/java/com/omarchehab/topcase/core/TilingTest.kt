package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Place.CENTER
import com.omarchehab.topcase.core.Place.LEFT
import com.omarchehab.topcase.core.Place.RIGHT
import com.omarchehab.topcase.core.Width.FULL
import com.omarchehab.topcase.core.Width.HALF
import com.omarchehab.topcase.core.Width.THIRD
import com.omarchehab.topcase.core.Width.TWO_THIRDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** On the 2560x1902 monitor of [WindowPickerTest], where a window fills 38 to 1813 between status bar and taskbar. */
class TilingTest {
    private val w = 2560
    private var narrowest = 0 // of the app in a test, once it was asked for less
    private val tiling = Tiling(w, 1902) { it.right - it.left == narrowest }
    private fun at(left: Int, right: Int, top: Int = 38, bottom: Int = 1813) = DeskWindow(1, "app", left, top, right, bottom)

    /** An app with a narrowest width, pressed as DesktopWindows does it. A refused edge stays where the width allows. */
    private fun press(from: DeskWindow, place: Place, min: Int): DeskWindow {
        var to = tiling.next(from, place)
        var now = from
        while (true) {
            if (to == place.steps[0]) now = when (place) {
                LEFT -> at(0, maxOf(w / 2, min))
                RIGHT -> at(w - maxOf(w / 2, min), w)
                CENTER -> at(0, w)
            } else for (i in 0..3) {
                val e = tiling.edge(now, place, tiling.goal(place, to), i) ?: break
                now = if (e.left) now.copy(left = minOf(e.to, now.right - min)) else now.copy(right = maxOf(e.to, now.left + min))
            }
            if (tiling.stopsShort(now, tiling.goal(place, to))) narrowest = now.right - now.left
            if (!tiling.same(now, from)) return now
            to = tiling.instead(now, place, to) ?: return now
        }
    }

    private fun widths(place: Place, presses: Int, min: Int = 600, from: DeskWindow = at(500, 1900, 300, 1500)): List<Int> {
        var now = from
        return List(presses) { now = press(now, place, min); now.right - now.left }
    }

    @Test fun `the sides go half, third, two thirds and round again`() {
        assertEquals(listOf(1280, 853, 1706, 1280), widths(LEFT, 4))
        assertEquals(listOf(1280, 853, 1706, 1280), widths(RIGHT, 4))
        assertEquals(at(1707, w), press(at(1280, w), RIGHT, 600))
    }

    @Test fun `the center goes full, two thirds, third and round again, in the middle`() {
        var now = at(0, 750)
        val seen = List(4) { press(now, CENTER, 600).also { now = it } }
        assertEquals(listOf(at(0, 2560), at(427, 2133), at(853, 1707), at(0, 2560)), seen)
    }

    @Test fun `a window that is elsewhere starts at the first`() {
        assertEquals(HALF, tiling.next(at(504, 2347, 335, 1705), LEFT))
        assertEquals(HALF, tiling.next(at(0, w), LEFT))
        assertEquals(HALF, tiling.next(at(1280, w), LEFT))
        assertEquals(FULL, tiling.next(at(0, 1280), CENTER))
        assertEquals(FULL, tiling.next(at(853, 1706, 335, 1000), CENTER))
        assertEquals(HALF, tiling.next(at(0, 1480), LEFT)) // sized by hand
    }

    @Test fun `a few px off still counts`() {
        assertEquals(THIRD, tiling.next(at(6, 1262), LEFT))
        assertEquals(TWO_THIRDS, tiling.next(at(0, w, 40, 1800), CENTER))
    }

    @Test fun `pulled narrower by hand, it goes to half first`() {
        assertEquals(HALF, tiling.next(at(0, 1075), LEFT)); assertEquals(HALF, tiling.next(at(w - 1075, w), RIGHT))
        narrowest = 1075; assertEquals(TWO_THIRDS, tiling.next(at(0, 1075), LEFT))
    }

    @Test fun `an app that stops short of a third goes on from there`() {
        assertEquals(listOf(1280, 1000, 1706, 1280), widths(LEFT, 4, min = 1000))
        assertEquals(listOf(1280, 1000, 1706, 1280), widths(RIGHT, 4, min = 1000))
    }

    @Test fun `an app that can't get below half skips the third`() {
        for (min in listOf(1200, 1280)) assertEquals(listOf(1280, 1706, 1280), widths(LEFT, 3, min = min).map { if (it < 1300) 1280 else it })
        assertEquals(listOf(1500, 1706, 1500, 1706), widths(LEFT, 4, min = 1500))
    }

    @Test fun `every narrowest width gets round, on the screen and in the middle`() {
        for (place in Place.entries) for (min in 400..2400 step 20) {
            var now = at(500, 1900, 300, 1500)
            val seen = List(8) { press(now, place, min).also { now = it } }
            for (s in seen) {
                assertTrue("$place $min $s", s.left >= 0 && s.right <= w && s.right - s.left >= min)
                if (place == CENTER) assertTrue("$place $min $s", kotlin.math.abs(s.left + s.right - w) <= 52)
            }
            val widest = if (place == CENTER) w else 1706
            if (min < 1600) assertTrue("$place $min $seen", seen.takeLast(3).any { it.right - it.left >= widest })
        }
    }

    @Test fun `a narrow limit in the center stays in the middle`() {
        assertEquals(at(707, 1853), press(at(427, 2133), CENTER, 1000))
        assertEquals(FULL, tiling.next(at(707, 1853), CENTER))
    }

    @Test fun `an app that won't move is left alone`() {
        assertNull(tiling.instead(at(0, w), LEFT, HALF))
        assertNull(tiling.instead(at(0, w), CENTER, TWO_THIRDS))
        assertNull(tiling.instead(at(504, 2347, 335, 1705), LEFT, HALF))
    }

    @Test fun `a window against the moving edge counts as joined`() {
        val left = at(0, 1280)
        assertTrue(tiling.isJoined(left, listOf(left, at(1280, w).copy(id = 2)), LEFT))
        assertFalse(tiling.isJoined(left, listOf(left, at(0, w).copy(id = 2)), LEFT))
        assertFalse(tiling.isJoined(left, listOf(left), LEFT))
        assertTrue(tiling.isJoined(at(1280, w), listOf(left.copy(id = 2)), RIGHT))
    }

    @Test fun `a side takes the room its neighbor leaves`() {
        val here = at(0, w)
        fun beside(left: Int, right: Int, place: Place) = tiling.next(here, place, listOf(here, at(left, right).copy(id = 2)))
        assertEquals(THIRD, beside(0, 1706, RIGHT)); assertEquals(THIRD, beside(853, w, LEFT))
        assertEquals(TWO_THIRDS, beside(0, 853, RIGHT)); assertEquals(HALF, beside(0, 1280, RIGHT))
        assertEquals(HALF, beside(0, 1706, LEFT)) // it is at this side itself
        assertEquals(TWO_THIRDS, beside(0, 1706, CENTER)) // the center goes on as ever
        assertEquals(HALF, tiling.next(here, RIGHT, listOf(here, at(0, 1706, 300, 900).copy(id = 2)))) // it floats
        assertEquals(HALF, tiling.next(here, RIGHT, listOf(here, at(0, w).copy(id = 2), at(0, 1706).copy(id = 3)))) // out of sight
    }

    @Test fun `between two windows the center goes full, into the room, and round again`() {
        val full = at(0, w)
        val sides = listOf(at(0, 858).copy(id = 2), at(1706, w).copy(id = 3))
        fun center(from: DeskWindow, presses: Int = 1) = tiling.goal(from, CENTER, sides, presses)
        val room = Tiling.Goal(858, 1706, null)
        assertEquals(FULL, center(at(500, 1900, 300, 1500)).step) // just opened
        assertEquals(room, center(full))
        assertEquals(FULL, center(at(858, 1706)).step)
        assertEquals(room, center(at(500, 1900, 300, 1500), 2))
        assertEquals(FULL, center(full, 2).step)
        val uneven = listOf(at(0, 1280).copy(id = 2), at(1920, w).copy(id = 3))
        assertEquals(Tiling.Goal(1280, 1920, null), tiling.goal(full, CENTER, uneven))
    }

    @Test fun `without room between two windows the center goes on as ever`() {
        val full = at(0, w)
        fun center(vararg others: DeskWindow) = tiling.goal(full, CENTER, others.mapIndexed { i, o -> o.copy(id = i + 2) }).step
        assertEquals(TWO_THIRDS, center())
        assertEquals(TWO_THIRDS, center(at(0, 853)))
        assertEquals(TWO_THIRDS, center(at(0, 1280), at(1280, w)))
        assertEquals(TWO_THIRDS, center(at(0, w), at(0, 853), at(1707, w))) // one over the whole screen hides them
    }

    @Test fun `the room is filled edge by edge, and too wide an app lies over one side only`() {
        val room = Tiling.Goal(858, 1706, null)
        assertEquals(Tiling.Edge(true, 858), tiling.edge(at(0, w), CENTER, room, 0))
        assertEquals(Tiling.Edge(false, 1706), tiling.edge(at(858, w), CENTER, room, 1))
        assertNull(tiling.edge(at(858, 1706), CENTER, room, 2))
        assertNull(tiling.edge(at(858, 1800), CENTER, room, 2))
    }

    @Test fun `from full screen only the inner edge has to move`() {
        assertTrue(tiling.isAt(at(0, w), RIGHT)); assertTrue(tiling.isAt(at(0, w), LEFT))
        assertFalse(tiling.isAt(at(0, 1280), RIGHT))
        assertEquals(HALF, tiling.instead(at(0, w), RIGHT, TWO_THIRDS)) // it didn't give
    }

    @Test fun `every press counts`() {
        val beside = listOf(at(0, 1706).copy(id = 2))
        assertEquals(listOf(HALF, THIRD, TWO_THIRDS, HALF), (1..4).map { tiling.next(at(500, 1900, 300, 1500), LEFT, presses = it) })
        assertEquals(listOf(THIRD, TWO_THIRDS, HALF), (1..3).map { tiling.next(at(0, w), RIGHT, beside, it) })
        assertEquals(TWO_THIRDS, tiling.next(at(0, 1280), LEFT, presses = 2))
    }

    @Test fun `one in the middle shares the monitor, one over all of it or at a side doesn't`() {
        val side = at(0, 1280); val mid = DeskWindow(2, "b", 853, 38, 1707, 1813)
        assertTrue(tiling.sharesMiddle(side, Place.LEFT, listOf(side, mid))); assertFalse(tiling.sharesMiddle(mid, Place.CENTER, listOf(side, mid)))
        for (r in listOf(0 to 2560, 427 to 2133, 1280 to 2560)) assertFalse(tiling.sharesMiddle(side, Place.LEFT, listOf(side, DeskWindow(2, "b", r.first, 38, r.second, 1813))))
        assertFalse(tiling.sharesMiddle(side, Place.LEFT, listOf(side, DeskWindow(2, "b", 853, 335, 1707, 1500)))) // as Android opens them
    }

    @Test fun `the resize bar is in the gap between two, and nowhere else`() {
        val a = at(0, 1270); val b = at(1290, w).copy(id = 2)
        assertEquals(1280, tiling.seam(a, b, LEFT, 37)); assertEquals(1280, tiling.seam(b, a, RIGHT, 37))
        assertNull(tiling.seam(at(0, 1280), at(1280, w).copy(id = 2), LEFT, 37)) // edge to edge: a touch would be an app's
        assertNull(tiling.seam(at(0, 1300), b, LEFT, 37)); assertNull(tiling.seam(at(0, 853), b, LEFT, 37))
        assertEquals(b, tiling.beside(a, LEFT, listOf(a, at(0, w).copy(id = 3), b)) { it }) // one over the whole screen is beside nothing
        assertNull(tiling.beside(a, CENTER, listOf(a, b)) { it })
    }
}
