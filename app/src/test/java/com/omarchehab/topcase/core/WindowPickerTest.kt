package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Window lists as Android reports them. */
class WindowPickerTest {
    private val ui = WindowPicker.SYSTEM_UI
    private val base = listOf(
        DeskWindow(1250, ui, 2528, 0, 2560, 38),
        DeskWindow(1183, "launcher", 0, 1812, 2560, 1902),
        DeskWindow(1176, ui, 0, 0, 2560, 38),
    )
    private val chrome = listOf(DeskWindow(1207, ui, 0, 38, 2560, 113), DeskWindow(1208, "chrome", 0, 38, 2560, 1813))

    @Test fun `picks the window in front with its own title bar`() {
        val notes = listOf(DeskWindow(1180, ui, 0, 38, 750, 113), DeskWindow(1214, "notes", 0, 38, 750, 1813))
        val got = WindowPicker.front(base + notes + chrome)!!
        assertEquals(1214, got.window.id); assertEquals(1180, got.titleBar.id)
    }

    @Test fun `a floating window counts`() {
        val chat = listOf(DeskWindow(1179, ui, 504, 335, 2347, 412), DeskWindow(1218, "chat", 504, 335, 2347, 1705))
        assertEquals(1218, WindowPicker.front(base + chat + chrome)!!.window.id)
    }

    @Test fun `finds every window of an app, front to back`() {
        val small = listOf(DeskWindow(1179, ui, 504, 335, 2347, 412), DeskWindow(1218, "chrome", 504, 335, 2347, 1705))
        assertEquals(listOf(1218, 1208), WindowPicker.titled(base + small + chrome).map { it.window.id })
    }

    @Test fun `an empty desktop has none`() = assertNull(WindowPicker.front(base))

    @Test fun `a window with no title bar is passed over`() =
        assertEquals(1208, WindowPicker.front(listOf(DeskWindow(9, "popup", 100, 100, 300, 300)) + base + chrome)!!.window.id)

    @Test fun `a press waits for the app just opened`() {
        assertEquals(1208, WindowPicker.meant(base + chrome, null)!!.window.id)
        assertNull(WindowPicker.meant(base + chrome, "chat"))
        val chat = listOf(DeskWindow(1179, ui, 504, 335, 2347, 412), DeskWindow(1218, "chat", 504, 335, 2347, 1705))
        assertEquals(1218, WindowPicker.meant(base + chat + chrome, "chat")!!.window.id)
    }
}
