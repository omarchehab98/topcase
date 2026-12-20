package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RealKeyTest {
    private val none = emptySet<Modifier>()
    private fun key(code: Int, char: Char?, plain: Char?, modifiers: Set<Modifier> = none) =
        RealKey.of(code, char?.code ?: 0, plain?.code ?: 0, modifiers, repeat = false)

    @Test fun `what types a character is text, with Shift and AltGr in it already`() {
        assertEquals(Key.Text("a"), key(AndroidKey.A, 'a', 'a'))
        assertEquals(Key.Text("A"), key(AndroidKey.A, 'A', 'a', setOf(Modifier.SHIFT)))
        assertEquals(Key.Text("@"), key(45, '@', 'q', setOf(Modifier.ALT)))
    }

    @Test fun `with Control or Alt it is a shortcut`() {
        assertEquals(Key.Shortcut('c', setOf(Modifier.CTRL)), key(AndroidKey.C, null, 'c', setOf(Modifier.CTRL)))
        assertEquals(Key.Shortcut('a', setOf(Modifier.ALT)), key(AndroidKey.A, null, 'a', setOf(Modifier.ALT)))
    }

    @Test fun `the others are pressed, Enter and Tab too though they have a character`() {
        assertEquals(Key.Press(AndroidKey.ESCAPE), key(AndroidKey.ESCAPE, null, null))
        assertEquals(Key.Press(AndroidKey.ENTER), key(AndroidKey.ENTER, '\n', '\n'))
        assertEquals(Key.Press(AndroidKey.TAB, setOf(Modifier.SHIFT)), key(AndroidKey.TAB, '\t', '\t', setOf(Modifier.SHIFT)))
    }

    @Test fun `volume, a lone Shift and an accent that waits are left to Android`() {
        assertNull(key(24, null, null))
        assertNull(key(AndroidKey.SHIFT_LEFT, null, null, setOf(Modifier.SHIFT)))
        assertNull(RealKey.of(75, 0x300 or Int.MIN_VALUE, 0x300 or Int.MIN_VALUE, none, repeat = false))
    }
}
