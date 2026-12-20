package com.omarchehab.topcase.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftStateTest {
    private val s = ShiftState()

    @Test fun `one tap is for one letter`() {
        s.tap(1000); assertTrue(s.on); s.used(); assertFalse(s.on)
        s.tap(5000); s.tap(9000); assertFalse(s.on)
    }

    @Test fun `two quick taps lock it until the next tap`() {
        s.tap(1000); s.tap(1200); s.used(); s.auto(false); assertTrue(s.on); assertTrue(s.locked)
        s.tap(5000); assertFalse(s.on); assertFalse(s.locked)
    }

    @Test fun `a new sentence turns it on, and a tap declines`() {
        s.auto(true); assertTrue(s.on); s.tap(1000); assertFalse(s.on)
        s.auto(true); s.tap(5000); s.tap(5200); assertTrue(s.locked)
    }

    @Test fun `a press counts for Enter whatever it did, until the next key, and the field doesn't undo it`() {
        s.auto(true); s.tap(1000); assertFalse(s.on); assertTrue(s.touched); s.auto(true); assertFalse(s.on); s.used(); assertFalse(s.touched)
        s.auto(false); s.tap(5000); s.auto(false); assertTrue(s.on); assertTrue(s.touched)
        s.tap(5200); assertTrue(s.locked && s.touched); s.used(); assertTrue(s.locked); assertFalse(s.touched) // in capitals, Enter sends
    }

    @Test fun `a capital it offers by itself is not a Shift for shortcuts`() {
        s.auto(true); assertFalse(s.chosen)
        s.reset(); s.auto(false); s.tap(1000); assertTrue(s.chosen)
        s.reset(); s.tap(5000); s.tap(5200); s.auto(true); assertTrue(s.chosen)
    }
}
