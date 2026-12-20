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

    private val acts = mapOf<String, Draft.() -> Unit>(
        "type" to { use(); change(TextEdit(text + "a")) }, "say" to { say("b", false) }, "leave" to { leave() }, "send" to { send() },
        "look" to { look() }, "stay" to { stay() }, "clear" to { clear() },
    )

    /** After any five things in any order. */
    private fun each(check: (List<String>, Draft) -> Unit) {
        fun go(done: List<String>) {
            check(done, Draft().also { d -> done.forEach { acts.getValue(it)(d) } })
            if (done.size < 5) acts.keys.forEach { go(done + it) }
        }
        go(emptyList())
    }

    @Test fun `an empty draft has no keys and goes nowhere`() = each { did, d -> if (d.isEmpty) assertFalse("$did", d.inUse || d.onItsWay) }

    @Test fun `looking for a field takes the keys from nobody`() = each { did, d -> val was = d.inUse; d.look(); assertEquals("$did", was, d.inUse) }

    @Test fun `the last words after a click don't take the keys`() = each { did, d -> if (d.onItsWay) { val was = d.inUse; d.say("c", true); assertEquals("$did", was, d.inUse) } }

    @Test fun `it stops looking in the end and is still there`() = each { did, d -> val was = d.text; if (d.send()) { while (!d.look()) Unit; assertFalse("$did", d.onItsWay); assertEquals(was, d.text) } }

    @Test fun `it is given whole, spaced from what is there`() {
        assertEquals("", d.between("a", "b"))
        d.change(TextEdit("two\n"))
        assertEquals("two\n", d.between("", "")); assertEquals(" two\n", d.between("one", "three")); assertEquals("two\n", d.between("one ", ""))
        d.change(TextEdit("two"))
        assertEquals(" two ", d.between("one", "three")); assertEquals("two", d.between("(", ")"))
    }
}
