package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.KeysGoTo.DRAFT
import com.omarchehab.topcase.core.KeysGoTo.FIELD
import com.omarchehab.topcase.core.KeysGoTo.NOTHING
import com.omarchehab.topcase.core.KeysGoTo.TERMINAL
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyRouteTest {
    private val letter = Key.Text("a")
    private val control = setOf(Modifier.CTRL)
    private fun press(code: Int, vararg m: Modifier) = Key.Press(code, m.toSet())
    private fun expect(act: KeyAct, key: Key, to: KeysGoTo, waits: Boolean = to == DRAFT) =
        assertEquals("$key to $to", act, KeyRoute.of(key, to, waits))

    @Test fun `a field takes everything, but paging moves the page`() {
        for (k in listOf(letter, press(AndroidKey.ESCAPE), press(AndroidKey.MOVE_HOME), Key.Shortcut('c', control), Key.Shortcut('v', control), Key.Caret(true)))
            expect(KeyAct.FIELD, k, FIELD)
        expect(KeyAct.PAGE_DOWN, press(AndroidKey.PAGE_DOWN), FIELD)
        expect(KeyAct.FIELD, press(AndroidKey.PAGE_DOWN, Modifier.SHIFT), FIELD)
        expect(KeyAct.FIELD, press(AndroidKey.PAGE_DOWN), TERMINAL)
    }

    @Test fun `a draft in use takes what edits text`() {
        for (code in listOf(AndroidKey.DEL, AndroidKey.ENTER, AndroidKey.DPAD_UP, AndroidKey.MOVE_HOME)) expect(KeyAct.DRAFT, press(code), DRAFT)
        for (k in listOf(letter, Key.Text(" "), Key.Caret(false), Key.Shortcut('A', control), Key.Shortcut('x', control))) expect(KeyAct.DRAFT, k, DRAFT)
        expect(KeyAct.LEAVE_DRAFT, press(AndroidKey.ESCAPE), DRAFT)
        expect(KeyAct.PAGE_UP, press(AndroidKey.PAGE_UP), DRAFT)
        expect(KeyAct.NEXT, press(AndroidKey.TAB), DRAFT)
        expect(KeyAct.NOTHING, Key.Shortcut('t', control), DRAFT)
    }

    @Test fun `without a field keys work the monitor and letters start a draft`() {
        expect(KeyAct.DRAFT, letter, NOTHING)
        expect(KeyAct.DRAFT, Key.Shortcut('v', control), NOTHING)
        val acts = mapOf(
            AndroidKey.ESCAPE to KeyAct.BACK, AndroidKey.PAGE_UP to KeyAct.PAGE_UP, AndroidKey.PAGE_DOWN to KeyAct.PAGE_DOWN,
            AndroidKey.MOVE_HOME to KeyAct.TOP, AndroidKey.MOVE_END to KeyAct.BOTTOM, AndroidKey.DPAD_UP to KeyAct.UP,
            AndroidKey.DPAD_LEFT to KeyAct.LEFT, AndroidKey.TAB to KeyAct.NEXT, AndroidKey.ENTER to KeyAct.PRESS, AndroidKey.DEL to KeyAct.NOTHING,
        )
        for ((code, act) in acts) expect(act, press(code), NOTHING)
        expect(KeyAct.PREVIOUS, press(AndroidKey.TAB, Modifier.SHIFT), NOTHING)
        expect(KeyAct.BACK, press(AndroidKey.DPAD_LEFT, Modifier.ALT), NOTHING)
        expect(KeyAct.TOP, press(AndroidKey.MOVE_HOME, Modifier.CTRL), NOTHING)
        expect(KeyAct.SPACE, Key.Text(" "), NOTHING)
        expect(KeyAct.COPY, Key.Shortcut('c', control), NOTHING)
        for (k in listOf(Key.Caret(true), Key.Shortcut('w', control), Key.Shortcut('x', control), press(AndroidKey.DPAD_UP, Modifier.CTRL))) expect(KeyAct.NOTHING, k, NOTHING)
    }

    @Test fun `a resting draft is resumed only by what the monitor has no use for`() {
        for (k in listOf(letter, Key.Text(" "), press(AndroidKey.DEL), Key.Caret(true), Key.Shortcut('a', control))) expect(KeyAct.DRAFT, k, NOTHING, waits = true)
        expect(KeyAct.BACK, press(AndroidKey.ESCAPE), NOTHING, waits = true)
        expect(KeyAct.PRESS, press(AndroidKey.ENTER), NOTHING, waits = true)
        expect(KeyAct.FIELD, letter, FIELD, waits = true)
    }

    @Test fun `in Termux, Control and V paste, and with Alt it is the plain key`() {
        val both = setOf(Modifier.CTRL, Modifier.ALT)
        assertEquals(Key.Shortcut('v', both), Key.Shortcut('v', control).inTermux)
        assertEquals(Key.Shortcut('v', control), Key.Shortcut('v', both).inTermux)
        for (k in listOf(Key.Shortcut('c', control), Key.Shortcut('v', setOf(Modifier.ALT)))) assertEquals(k, k.inTermux)
    }
}
