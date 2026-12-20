package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipHistoryTest {
    @Test fun `newest first, and copying again moves to the front`() {
        val h = ClipHistory()
        listOf("a", "b", "a").forEach(h::add)
        assertEquals(listOf("a", "b"), h.items)
    }

    @Test fun `drops the oldest past the limit and ignores blanks`() {
        val h = ClipHistory(max = 2)
        listOf("a", " ", "b", "c").forEach(h::add)
        assertEquals(listOf("c", "b"), h.items)
    }

    @Test fun `removes an item`() {
        val h = ClipHistory()
        h.add("a"); h.add("b"); h.remove("b")
        assertEquals(listOf("a"), h.items)
    }

    @Test fun `tells of a change, and only of a change`() {
        var told = 0; val h = ClipHistory().apply { onChanged = { told++ } }
        h.add("a"); h.add("a"); h.add(" "); assertEquals(1, told)
        h.add("b"); h.add("a"); assertEquals(3, told); assertEquals(listOf("a", "b"), h.items)
        h.remove("c"); assertEquals(3, told); h.remove("a"); assertEquals(4, told)
    }
}
