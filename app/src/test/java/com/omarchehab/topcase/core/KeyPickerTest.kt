package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPickerTest {
    // Three rows of letters, 100 x 120 with gaps of 10, and a wide key under them.
    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val keys = rows.flatMapIndexed { r, row ->
        row.mapIndexed { i, c -> (r * 50f + i * 110f).let { KeySpot(it, r * 130f, it + 100f, r * 130f + 120f, c) } }
    } + KeySpot(0f, 390f, 1090f, 510f)

    private fun key(c: Char) = keys.first { it.letter == c }
    private fun pick(x: Float, y: Float, prev: Char? = null, up: Float = 0f) =
        KeyPicker.pick(keys, x, y, up, 60f, prev?.let { p -> { c -> LetterOdds.after(p, c).toFloat() } })?.let { keys[it].letter ?: '_' }

    @Test fun `gaps belong to the nearest key`() {
        assertEquals('q', pick(104f, 60f)); assertEquals('w', pick(106f, 60f))
        assertEquals('_', pick(500f, 520f)); assertNull(pick(500f, 600f))
    }

    @Test fun `touches count as a little higher`() {
        val y = key('t').bottom + 8f // just past the middle of the gap under t
        assertEquals('g', pick(key('t').x + 40f, y)); assertEquals('t', pick(key('t').x + 40f, y, up = 8f))
    }

    @Test fun `near a border the likelier letter wins`() {
        // After t, h is far likelier than g or j.
        val border = (key('g').right + key('h').left) / 2
        assertEquals('g', pick(border - 10f, key('g').y)); assertEquals('h', pick(border - 10f, key('g').y, 't'))
        assertEquals('h', pick(key('j').left + 2f, key('h').y, 't'))
    }

    @Test fun `the middle of a key always types it, whatever the odds`() {
        for (prev in " abcdefghijklmnopqrstuvwxyz") for (k in keys) {
            val w = (k.right - k.left) * (0.5f - KeyPicker.MAX_SHIFT - 0.02f)
            for (dx in listOf(-w, 0f, w)) for (dy in listOf(-28f, 0f, 28f)) {
                assertEquals("$prev ${k.letter} $dx $dy", k.letter ?: '_', pick(k.x + dx, k.y + dy, prev))
            }
        }
    }

    @Test fun `no odds, however strong, take the middle half of a key`() {
        for (k in keys.filter { it.letter != null }) for (dx in listOf(-24f, 24f)) for (dy in listOf(-29f, 0f, 29f)) {
            assertEquals(k.letter, KeyPicker.pick(keys, k.x + dx, k.y + dy, 0f, 60f, { c -> if (c == k.letter) -99f else 99f })?.let { keys[it].letter })
        }
    }

    @Test fun `the likelier letter wins between rows too`() {
        val g = key('g'); val t = key('t'); val x = (g.x + t.x) / 2; val border = (t.bottom + g.top) / 2
        fun at(y: Float, likely: Char?) = KeyPicker.pick(keys, x, y, 0f, 60f, { c -> if (c == likely) 4f else 0f })?.let { keys[it].letter }
        assertEquals('g', at(border + 10f, null)); assertEquals('t', at(border + 10f, 't'))
        assertEquals('t', at(border - 10f, null)); assertEquals('g', at(border - 10f, 'g'))
    }

    @Test fun `backspace reaches up into l, unless l is likely`() {
        val l = key('l'); val back = KeySpot(l.left, l.bottom + 10f, l.right + 60f, l.bottom + 130f, kind = KeySpot.Kind.BACKSPACE)
        val all = keys.filter { it.letter != 'm' && it.letter != null } + back
        fun at(up: Float, odds: Float?) = KeyPicker.pick(all, l.x, l.bottom - up, 0f, 60f, odds?.let { o -> { c -> if (c == 'l') o else 0f } })?.let { all[it].letter ?: '<' }
        assertEquals('<', at(15f, 0f)); assertEquals('l', at(15f, 2f)); assertEquals('l', at(15f, null))
        assertEquals('l', at(30f, -9f)); assertEquals('<', at(-8f, 2f)) // its middle types l, and backspace keeps its own
    }

    @Test fun `inside a word the edge of a digit is the letter's`() {
        val t = key('t'); val five = KeySpot(t.left, t.top - 130f, t.right, t.top - 10f, kind = KeySpot.Kind.DIGIT); val all = keys + five
        fun at(y: Float, midWord: Boolean) = KeyPicker.pick(all, t.x, y, 0f, 60f, { 0f }, midWord)?.let { all[it].letter ?: '5' }
        assertEquals('t', at(five.bottom - 10f, true)); assertEquals('5', at(five.bottom - 10f, false)); assertEquals('5', at(five.bottom - 30f, true))
    }

    @Test fun `odds read as English`() {
        assertTrue(LetterOdds.after('t', 'h') > LetterOdds.after('t', 'g')); assertTrue(LetterOdds.after('q', 'u') > 2)
        assertTrue(LetterOdds.after(' ', 't') > LetterOdds.after(' ', 'z')); assertEquals(LetterOdds.after('t', 'h'), LetterOdds.after('T', 'H'))
        assertEquals(0, LetterOdds.after('1', 'a')); assertEquals(0, LetterOdds.after('a', 'é'))
    }
}
