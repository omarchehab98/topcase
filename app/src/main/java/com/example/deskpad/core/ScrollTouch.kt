package com.example.deskpad.core

import kotlin.math.abs
import kotlin.math.sign

/**
 * Plans a two-finger scroll as one touch held down on the monitor, so the content follows the fingers
 * and stops when they do. It used to be a string of short swipes, and the app coasted on after each:
 * a slow scroll went up to three times too far.
 *
 * The caller performs one [Piece] at a time and asks for the [next] when it has finished.
 */
class ScrollTouch {

    /** A straight part of the touch. The first one presses down; [lift] lets go at its end. */
    data class Piece(val fromY: Float, val toY: Float, val durationMs: Long, val lift: Boolean)

    var height = Float.MAX_VALUE
    private var cursorY = 0f
    private var queued = 0f
    private var ending = false
    private var fling: Float? = null // speed to let go at
    private var heldY: Float? = null

    fun move(cursorY: Float, dy: Float) {
        this.cursorY = cursorY
        fling = null
        queued += dy
    }

    fun end() {
        if (heldY == null) queued = 0f else ending = true
    }

    fun fling(cursorY: Float, speed: Float) {
        this.cursorY = cursorY
        queued = 0f // it would hold the fling up
        fling = speed
    }

    /** The system took the touch away, for a click or another gesture. */
    fun cancelled() {
        queued = 0f; fling = null; ending = false; heldY = null
    }

    fun next(): Piece? {
        val from = heldY
        val speed = fling
        if (from == null) {
            ending = false
            if (speed != null) {
                fling = null
                return FlingSwipe.at(cursorY, speed, height).let { Piece(it.fromY, it.toY, it.durationMs, true) }
            }
            if (abs(queued) < MIN_SCROLL) return null
            // Near a screen edge, start further back: a touch that can't move would be a tap.
            val dir = sign(queued)
            val room = if (dir > 0) height - 1f - cursorY else cursorY - 1f
            return follow(clamp(cursorY - dir * (MIN_ROOM - room).coerceAtLeast(0f)))
        }
        if (speed != null) {
            val to = from + speed * FLING_MS / 1000f
            if (to != clamp(to)) return letGo(from) // no room to speed up, so flick from the cursor next
            fling = null
            heldY = null
            return Piece(from, to, FLING_MS, true)
        }
        if (abs(clamp(from + queued) - from) >= 1f) return follow(from)
        if (ending) {
            ending = false; queued = 0f
            return letGo(from)
        }
        // Out of screen: let go, and take hold again at the cursor next.
        if (abs(queued) >= MIN_SCROLL) return letGo(from)
        return Piece(from, from, SEGMENT_MS, false)
    }

    private fun follow(from: Float): Piece {
        val to = clamp(from + queued.coerceIn(-MAX_STEP, MAX_STEP))
        queued -= to - from
        heldY = to
        return Piece(from, to, SEGMENT_MS, false)
    }

    /** Rests first, so the app doesn't take it for a flick. */
    private fun letGo(at: Float): Piece {
        heldY = null
        return Piece(at, at, SETTLE_MS, true)
    }

    private fun clamp(y: Float) = y.coerceIn(1f, height - 1f)

    companion object {
        const val MIN_SCROLL = 24f // ignores jitter, and is more than an app needs to see a scroll
        const val SEGMENT_MS = 45L // short, to follow the fingers closely
        const val SETTLE_MS = 110L // apps measure speed over the last 100 ms
        const val FLING_MS = 80L   // most of the 100 ms an app measures a fling's speed over
        private const val MAX_STEP = 320f
        private const val MIN_ROOM = 150f
    }
}
