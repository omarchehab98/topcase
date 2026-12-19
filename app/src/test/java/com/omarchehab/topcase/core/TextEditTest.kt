package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TextEditTest {
    private fun check(text: String, caret: Int, e: TextEdit) {
        assertEquals(text, e.text); assertEquals(caret, e.start); assertEquals(caret, e.end)
    }

    @Test fun `inserts at the caret`() = check("abXc", 3, TextEdit("abc", 2).insert("X"))
    @Test fun `insert replaces a selection, even a backwards one`() = check("aXd", 2, TextEdit("abcd", 3, 1).insert("X"))
    @Test fun `backspace deletes before the caret`() = check("ac", 1, TextEdit("abc", 2).backspace())
    @Test fun `backspace deletes a selection`() = check("", 0, TextEdit("abc", 0, 3).backspace())
    @Test fun `backspace at the start does nothing`() = check("abc", 0, TextEdit("abc", 0).backspace())
    @Test fun `backspace removes a whole emoji`() = check("a", 1, TextEdit("a\uD83D\uDE00").backspace())
    @Test fun `positions outside the text are clamped`() = check("abcX", 4, TextEdit("abc", 99).insert("X"))

    @Test fun `held backspace empties the field and stops`() {
        var e = TextEdit("hello")
        repeat(20) { e = e.backspace() }
        check("", 0, e)
    }
}
