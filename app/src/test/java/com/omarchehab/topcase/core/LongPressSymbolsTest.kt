package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LongPressSymbolsTest {
    @Test fun `matches Gboard row by row`() {
        fun row(s: String) = s.map { LongPressSymbols.of(it) }.joinToString("")
        assertEquals("%\\|=[]<>{}", row("qwertyuiop"))
        assertEquals("@#\$_&-+()", row("asdfghjkl"))
        assertEquals("*\"':;!?", row("zxcvbnm"))
    }

    @Test fun `digits have none`() = assertNull(LongPressSymbols.of('1'))
}
