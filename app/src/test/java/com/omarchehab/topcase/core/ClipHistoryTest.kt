package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun `the oldest go when all together are too large`() {
        val h = ClipHistory(maxBytes = 10)
        h.add("1234"); h.add("5678"); assertEquals(2, h.items.size)
        h.add("abc"); assertEquals(listOf("abc", "5678"), h.items)
        h.add("ééééé"); assertEquals(listOf("ééééé"), h.items) // two bytes each
    }

    @Test fun `one too large on its own isn't kept, and costs no other its place`() {
        val h = ClipHistory(maxBytes = 10)
        h.add("1234"); h.add("12345678901"); h.add("€€€€"); assertEquals(listOf("1234"), h.items)
        h.add("1234567890"); assertEquals(listOf("1234567890"), h.items)
        val large = "x".repeat(20_000_001); ClipHistory().run { add("a"); add(large); assertEquals(listOf("a"), items); add(large.drop(1)); assertEquals(1, items.size) }
    }

    @Test fun `a search finds every word, newest first`() {
        val h = ClipHistory(); for (c in listOf("Flight 117, seat 14C", "lemon cake", "Flight 22 to Rome")) h.add(c)
        assertEquals(listOf("Flight 22 to Rome", "Flight 117, seat 14C"), h.find("flight")); assertEquals(listOf("Flight 117, seat 14C"), h.find(" SEAT fli "))
        assertEquals(3, h.find("").size); assertTrue(h.find("train").isEmpty())
    }
}
