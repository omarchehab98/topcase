package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollPickerTest {
    private val list = Area(0, 100, 300, 900)
    private val text = Area(300, 100, 1000, 900)
    private val front = Page(Area(0, 0, 1000, 900), focused = true, listOf(list, text))
    private val behind = Page(Area(0, 0, 2000, 1000), focused = false, listOf(Area(0, 0, 2000, 1000)))
    private val bar = Page(Area(0, 0, 1000, 60), focused = false, emptyList())
    private fun at(x: Float, y: Float, vararg pages: Page) = ScrollPicker.at(Point(x, y), pages.toList())

    @Test fun `scrolls what the pointer is on`() {
        assertEquals(Point(50f, 500f), at(50f, 500f, bar, front, behind))
        assertEquals(Point(1500f, 500f), at(1500f, 500f, bar, front, behind))
    }

    @Test fun `on something that doesn't scroll, the largest part of the page in front does`() {
        assertEquals(Point(650f, 500f), at(50f, 30f, bar, front, behind))
        assertEquals(Point(650f, 500f), at(50f, 80f, bar, front, behind))
        assertEquals(Point(650f, 500f), at(1500f, 500f, behind.copy(scrolls = emptyList()), front))
    }

    @Test fun `with nothing known, the pointer's place`() {
        assertEquals(Point(5f, 5f), at(5f, 5f))
        assertEquals(Point(5f, 5f), at(5f, 5f, bar))
    }

    @Test fun `on a header, the window under it scrolls and not the one in use`() {
        val beside = Page(Area(1000, 0, 2000, 900), focused = false, listOf(Area(1000, 100, 2000, 900)))
        assertEquals(Point(1500f, 500f), at(1200f, 30f, front, beside))
        assertEquals(Point(650f, 500f), at(500f, 30f, beside, front))
    }
}
