package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.MicWatch.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTest {
    @Test fun `what is said after a click is only the rest`() {
        val u = Utterance()
        assertEquals("call Sam", u.rest("call Sam"))
        u.split(); assertEquals("", u.rest("call Sam")); assertEquals("", u.rest("Call Sam."))
        assertEquals("and buy\nmilk", u.rest("Call Sam and buy\nmilk"))
        u.split(); assertEquals("today", u.rest("Call Sam and buy milk today"))
        u.end(); assertEquals("a new one", u.rest("a new one"))
    }

    @Test fun `ours is the recording that came when we asked`() {
        val w = MicWatch(); val theirs = Recording(7, false)
        w.expect(listOf(theirs)); assertTrue(w.shared)
        assertFalse(w.isDeaf(listOf(theirs)))
        assertFalse(w.isDeaf(listOf(theirs, Recording(8, false))))
        assertTrue(w.isDeaf(listOf(theirs, Recording(8, true))))
        assertFalse("theirs is silent, not ours", w.isDeaf(listOf(Recording(7, true), Recording(8, false))))
    }

    @Test fun `our own last recording isn't another app's`() {
        val w = MicWatch()
        w.expect(emptyList()); w.isDeaf(listOf(Recording(8, false))); assertFalse(w.shared)
        w.expect(listOf(Recording(8, false))); assertFalse(w.shared)
        assertTrue(w.isDeaf(listOf(Recording(8, false), Recording(9, true))))
        w.expect(emptyList()); assertFalse(w.isDeaf(emptyList())); assertFalse(w.shared)
    }

    @Test fun `another app that starts later takes it over`() {
        val w = MicWatch()
        w.expect(emptyList()); w.isDeaf(listOf(Recording(8, false)))
        assertTrue(w.isDeaf(listOf(Recording(8, true), Recording(11, false)))); assertTrue(w.shared)
    }
}
