package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppUseTest {
    private val month = 30 * 86_400_000L

    @Test fun `fades by half a month`() {
        val u = AppUse().opened("a", setOf("mail"), month)
        assertEquals(1.0, u.of("a", month), 0.001); assertEquals(0.5, u.of("a", 2 * month), 0.001); assertEquals(1.0, u.of("a", "mail", month), 0.001)
        assertEquals(1.5, u.opened("a", emptySet(), 2 * month).of("a", 2 * month), 0.001)
        assertEquals(0.0, u.of("b", month), 0.0)
    }

    @Test fun `survives a restart, and forgets an uninstalled app`() {
        val u = AppUse().opened("a/.Main", setOf("smart home"), month).opened("b/.Main", setOf("mail"), month)
        val back = AppUse.load(u.save())
        assertEquals(1.0, back.of("a/.Main", "smart home", month), 0.001); assertEquals(1.0, back.of("b/.Main", month), 0.001)
        val left = back.only(setOf("a/.Main"))
        assertFalse("b/" in left.save()); assertEquals(1.0, left.of("a/.Main", month), 0.001)
        assertEquals("", AppUse.load("").save()); assertEquals("", AppUse.load("damaged\n1 x y").save())
    }
}
