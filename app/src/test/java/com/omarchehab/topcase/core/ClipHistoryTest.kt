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
}
