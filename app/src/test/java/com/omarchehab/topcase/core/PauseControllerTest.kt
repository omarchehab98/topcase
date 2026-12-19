package com.omarchehab.topcase.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseControllerTest {

    @Test fun `runs until paused, and again once resumed`() {
        val c = PauseController()
        assertFalse(c.isPaused)
        c.pause(); assertTrue(c.isPaused)
        c.resume(); assertFalse(c.isPaused)
    }
}
