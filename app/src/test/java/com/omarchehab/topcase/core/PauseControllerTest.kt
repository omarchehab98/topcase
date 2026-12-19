package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseControllerTest {

    @Test fun startsRunning() {
        assertFalse(PauseController().isPaused)
    }

    @Test fun pauseSetsPaused() {
        val c = PauseController()
        c.pause()
        assertTrue(c.isPaused)
    }

    @Test fun gatePassesActionsWhenRunning() {
        val c = PauseController()
        assertEquals(listOf("a", "b"), c.gate(listOf("a", "b")))
    }

    @Test fun gateBlocksActionsWhenPaused() {
        val c = PauseController()
        c.pause()
        assertTrue(c.gate(listOf("a", "b")).isEmpty())
    }

    @Test fun resumeRestoresForwarding() {
        val c = PauseController()
        c.pause()
        c.resume()
        assertEquals(listOf("x"), c.gate(listOf("x")))
    }
}
