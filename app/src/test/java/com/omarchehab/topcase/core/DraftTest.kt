package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftTest {
    private val d = Draft()

    @Test fun `guesses are replaced and utterances are joined`() {
        d.say("see", false); d.say("see you", false); d.say("See you", true)
        d.say("at", false); d.say("at seven", true)
        assertEquals("See you at seven", d.text)
    }

    @Test fun `an interrupted utterance is kept`() {
        d.say("first bit", false); d.endUtterance(); d.say("second", true)
        assertEquals("first bit second", d.text)
    }

    @Test fun `silence adds nothing and clear empties it`() {
        d.say("", true); assertTrue(d.isEmpty); assertFalse(d.inUse)
        d.say("hello", false); assertTrue(d.inUse); d.clear(); assertTrue(d.isEmpty); assertFalse(d.inUse)
        d.say("new", true); assertEquals("new", d.text)
    }

    @Test fun `speech goes at the caret or over the selection`() {
        d.change(TextEdit("see you there", 4)); d.say("all of", false); d.say("both of", true)
        assertEquals("see both of you there", d.text); assertEquals(11, d.edit.start)
        d.change(TextEdit("one two three", 4, 7)); d.say("2", true)
        assertEquals("one 2 three", d.text)
    }

    @Test fun `it is given whole, spaced from what is there`() {
        assertEquals("", d.between("a", "b"))
        d.change(TextEdit("two\n"))
        assertEquals("two\n", d.between("", "")); assertEquals(" two\n", d.between("one", "three")); assertEquals("two\n", d.between("one ", ""))
        d.change(TextEdit("two"))
        assertEquals(" two ", d.between("one", "three")); assertEquals("two", d.between("(", ")"))
    }
}
