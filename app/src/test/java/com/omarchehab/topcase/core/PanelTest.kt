package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelTest {
    @Test fun `one or the other`() {
        for (p in Panel.entries) { assertEquals(p, p.other.other); assertEquals(p, Panel.of(p.saved)) }
    }

    @Test fun `what was saved when there were three still opens`() {
        assertEquals(listOf(Panel.DOCK, Panel.DOCK, Panel.KEYBOARD, Panel.DOCK), listOf(0, 1, 2, 9).map(Panel::of))
    }
}
