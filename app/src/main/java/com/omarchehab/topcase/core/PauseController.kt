package com.omarchehab.topcase.core

/**
 * Lets the phone be put down or handed over. While paused, nothing reaches the monitor.
 */
class PauseController {
    private var paused = false

    val isPaused: Boolean get() = paused

    fun pause() { paused = true }

    fun resume() { paused = false }

    /** Returns [actions] unchanged unless paused; an empty list while paused. */
    fun <T> gate(actions: List<T>): List<T> = if (paused) emptyList() else actions
}
