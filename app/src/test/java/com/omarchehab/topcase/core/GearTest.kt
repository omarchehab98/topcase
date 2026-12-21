package com.omarchehab.topcase.core

import com.omarchehab.topcase.core.Gear.Device
import org.junit.Assert.assertEquals
import org.junit.Test

class GearTest {
    private val phone = Device(external = false, letters = true, points = true)
    private val headset = Device(external = true, letters = false, points = false)
    private val keyboard = Device(external = true, letters = true, points = false)
    private val mouse = Device(external = true, letters = false, points = true)

    @Test fun `what is beside the phone, in any order and number`() {
        assertEquals(Gear.NONE, Gear.of(listOf()))
        assertEquals(Gear.NONE, Gear.of(listOf(phone, headset)))
        assertEquals(Gear.KEYBOARD, Gear.of(listOf(phone, keyboard, headset, keyboard)))
        assertEquals(Gear.MOUSE, Gear.of(listOf(mouse, phone)))
        assertEquals(Gear.BOTH, Gear.of(listOf(phone, mouse, keyboard)))
        assertEquals("a keyboard with a trackpad", Gear.BOTH, Gear.of(listOf(Device(external = true, letters = true, points = true))))
    }

    @Test fun `the system keyboard is there for real keys to pass through, and for nothing else`() {
        assertEquals(listOf(Gear.KEYBOARD, Gear.BOTH), Gear.entries.filterNot { it.hidesSystemKeyboard })
    }

    @Test fun `the phone keeps what only it does, a keyboard takes Topcase's keyboard and a mouse the trackpad`() {
        assertEquals(listOf(Gear.KEYBOARD, Gear.BOTH), Gear.entries.filterNot { it.keys })
        assertEquals(listOf(Gear.MOUSE, Gear.BOTH), Gear.entries.filterNot { it.pad })
        for (g in Gear.entries) if (!g.keys) assertEquals(Panel.DOCK, g.panel)
    }
}
