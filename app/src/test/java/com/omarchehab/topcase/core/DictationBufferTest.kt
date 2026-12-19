package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationBufferTest {
    private val b = DictationBuffer()

    @Test fun `guesses are replaced and utterances are joined`() {
        b.add("see", false); b.add("see you", false); b.add("See you", true)
        b.add("at", false); b.add("at seven", true)
        assertEquals("See you at seven", b.text)
    }

    @Test fun `an interrupted utterance is kept`() {
        b.add("first bit", false); b.endUtterance(); b.add("second", true)
        assertEquals("first bit second", b.text)
    }

    @Test fun `silence adds nothing and clear empties it`() {
        b.add("", true); assertTrue(b.isEmpty)
        b.add("hello", false); b.clear(); assertTrue(b.isEmpty)
        b.add("new", true); assertEquals("new", b.text)
    }
}
