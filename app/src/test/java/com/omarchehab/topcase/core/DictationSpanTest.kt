package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationSpanTest {
    private fun r(text: String, caret: Int) = DictationSpan.Rendered(text, caret)

    @Test fun `into an empty field`() = assertEquals(r("hello", 5), DictationSpan("", 0).render("hello"))

    @Test fun `later guesses replace earlier ones`() {
        val span = DictationSpan("Hi", 2)
        assertEquals(r("Hi wreck", 8), span.render("wreck"))
        assertEquals(r("Hi recognize", 12), span.render("recognize"))
    }

    @Test fun `inserts at the caret and keeps what follows`() =
        assertEquals(r("one two three", 7), DictationSpan("one three", 3).render("two"))

    @Test fun `separates words when the caret touches the next word`() =
        assertEquals(r("one two three", 7), DictationSpan("one three", 4).render("two"))

    @Test fun `no extra space after whitespace or before punctuation`() {
        assertEquals(r("a b", 3), DictationSpan("a ", 2).render(" b "))
        assertEquals(r("a, b", 4), DictationSpan("a", 1).render(", b"))
    }

    @Test fun `empty guess restores the field and a bad caret is clamped`() {
        assertEquals(r("abc", 3), DictationSpan("abc", 99).render(" "))
        assertEquals(r("x abc", 1), DictationSpan("abc", -1).render("x"))
    }

    @Test fun aRevisionTouchesOnlyWhatChanged() {
        assertEquals(Revision(0, " world"), Revision.of("hello", "hello world"))
        assertEquals(Revision(2, "ir"), Revision.of("over there", "over their"))
        assertEquals(Revision(0, ""), Revision.of("same", "same"))
        assertEquals(Revision(2, "\uD83D\uDE02"), Revision.of("\uD83D\uDE00", "\uD83D\uDE02")) // a pair goes whole
    }
}
