package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Saying.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Rules for every order things can happen in. */
class SayingTest {
    private val starts = listOf(Ready, InDraft, Written(DictationSpan("", 0)), Typed("a", ""))

    /** Up to five of: a guess, the last one, silence, a hold. */
    private val orders = generateSequence(listOf(emptyList<Int>())) { all -> all.flatMap { o -> (0..3).map { o + it } } }.take(6).flatten().toList()

    @Test fun `what is heard while it waits is never lost, and comes in order`() {
        for (s in starts) for (o in orders) {
            var w = s.hold(1); val told = mutableListOf<String>(); var open = false
            for ((i, step) in o.withIndex()) when (step) {
                0, 1 -> { if (open) told.removeAt(told.size - 1); told += "w$i"; open = step == 0; w = w.hear("w$i", step == 1) }
                2 -> { open = false; w = w.hear("", true) }
                else -> w = w.hold(2L + i)
            }
            assertEquals("$o", told, w.heard.map { it.words }.filter(String::isNotBlank))
        }
    }

    @Test fun `a hold ends the utterance under way and is never cut short`() {
        for (s in starts) { assertEquals(Waits(5), s.hold(5)); assertEquals(Waits(5), s.hold(5).hold(3)) }
    }
}
