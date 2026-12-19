package com.omarchehab.topcase.core

/**
 * The trackpad lock. While locked, nothing reaches the monitor.
 */
class LockController {
    private var locked = false

    val isLocked: Boolean get() = locked

    fun lock() { locked = true }

    fun unlock() { locked = false }

    /** Returns [actions] unchanged when unlocked; an empty list when locked. */
    fun <T> gate(actions: List<T>): List<T> = if (locked) emptyList() else actions
}
