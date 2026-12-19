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
    private var catching = false
    private var still = false     // the held touch hasn't moved yet, so letting go would be a tap
    private var wiggleBack = 0f

    /** Further than an app allows a tap to move, in px of the monitor. */
    var tapSlop = 16f

    fun move(cursorY: Float, dy: Float) {
        this.cursorY = cursorY
        fling = null
        queued += dy
    }

    /** Stops coasting content by touching it, and keeps hold of it until [end] or [fling]. */
    fun catch(cursorY: Float) {
        cancelQueued()
        this.cursorY = cursorY
        if (heldY == null) catching = true
    }

    fun end() {
        if (heldY == null && !catching) queued = 0f else ending = true
    }

    fun fling(cursorY: Float, speed: Float) {
        this.cursorY = cursorY
        queued = 0f // it would hold the fling up
        fling = speed
    }

    /** The system took the touch away, for a click or another gesture. */
    fun cancelled() {
        cancelQueued()
        heldY = null; catching = false; still = false; wiggleBack = 0f
    }

    private fun cancelQueued() {
        queued = 0f; fling = null; ending = false
    }

    fun next(): Piece? {
        val from = heldY
        val speed = fling
        if (from == null) {
            if (catching) {
                catching = false
                still = true
                heldY = clamp(cursorY)
                return Piece(clamp(cursorY), clamp(cursorY), SEGMENT_MS, false)
            }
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
        if (wiggleBack != 0f) return step(from, from + wiggleBack).also { wiggleBack = 0f }
        if (speed != null) {
            val to = from + speed * FLING_MS / 1000f
            if (to != clamp(to)) return if (still) wiggle(from) else letGo(from) // no room to speed up, so flick from the cursor next
            fling = null
            heldY = null
            still = false
            return Piece(from, to, FLING_MS, true)
        }
        if (abs(clamp(from + queued) - from) >= (if (still) tapSlop else 1f)) return follow(from)
        // Caught, and not scrolled on: a small move there and back, so it can't be taken for a tap or long press.
        if (still) return wiggle(from)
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
        still = false
        return step(from, to)
    }

    private fun wiggle(from: Float): Piece {
        val by = if (from + tapSlop <= height - 1f) tapSlop else -tapSlop
        still = false
        wiggleBack = -by
        return step(from, from + by)
    }

    private fun step(from: Float, to: Float): Piece {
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
