package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Test

class EnterKeyTest {
    private fun of(text: String, caret: Int = text.length, web: Boolean = false) = EnterKey.of(text, caret, web)

    @Test fun `a message is sent`() {
        for (t in listOf("On my way", "see you @ noon", "mail me at a@b.example", "@Robin yes")) assertEquals(t, EnterKey.SUBMIT, of(t))
    }

    @Test fun `with a name half written it isn't`() {
        for (t in listOf("@ro", "thanks @ro", "one\n@ro")) assertEquals(t, EnterKey.KEY, of(t))
        assertEquals("by where the caret is", EnterKey.KEY, of("hi @ro and all", caret = 6))
        assertEquals(EnterKey.SUBMIT, of("hi @ro and all"))
        assertEquals("nowhere known", EnterKey.SUBMIT, of("hello", caret = -1))
    }

    @Test fun `with nothing to send no button is pressed`() { for (t in listOf("", " ", "\n")) assertEquals(EnterKey.KEY, of(t)) }

    @Test fun `a web page always gets the key`() { for (t in listOf("On my way", "@ro", "")) assertEquals(EnterKey.KEY, of(t, web = true)) }
}
