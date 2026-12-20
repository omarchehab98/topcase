package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAppsTest {
    private val open = OpenApps()
    private val mail = DeskWindow(1, "mail", 100, 100, 900, 800)
    private val chat = DeskWindow(2, "chat", 0, 0, 2000, 1500)

    @Test fun `a window that is there is open`() {
        assertFalse("mail" in open)
        open.see(listOf(mail)); assertTrue("mail" in open)
    }

    @Test fun `a covered app stays open, and is closed once its place is bare`() {
        open.see(listOf(mail, chat))
        open.see(listOf(chat)); assertTrue("mail" in open)
        open.see(listOf(chat.copy(left = 500))); assertFalse("mail" in open)
    }

    @Test fun `several windows can cover it together`() {
        open.see(listOf(mail))
        open.see(listOf(chat.copy(right = 500), DeskWindow(3, "web", 500, 0, 2000, 1500))); assertTrue("mail" in open)
        open.see(listOf(chat.copy(right = 500), DeskWindow(3, "web", 501, 0, 2000, 1500))); assertFalse("mail" in open)
    }

    @Test fun `what lies behind is remembered where it was, the latest first`() {
        val left = DeskWindow(4, "left", 0, 0, 700, 1500)
        val right = DeskWindow(5, "right", 1300, 0, 2000, 1500)
        open.see(listOf(mail)); open.see(listOf(left, right, mail.copy(left = 0)))
        open.see(listOf(chat))
        assertEquals(listOf(left, right, mail.copy(left = 0)), open.behind(listOf(chat)))
        assertEquals(listOf(chat, right, mail.copy(left = 0)), open.behind(listOf(left)))
        open.see(listOf(chat.copy(left = 700)))
        assertEquals(listOf(right), open.behind(listOf(chat)))
    }

    @Test fun `closing the last app leaves none`() {
        open.see(listOf(mail)); open.see(emptyList()); assertFalse("mail" in open)
    }
}
