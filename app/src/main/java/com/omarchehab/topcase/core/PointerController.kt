package com.omarchehab.topcase.core

/**
 * Tracks an absolute pointer position per display, clamped to the display bounds. Pure — no Android dependency.
 */
class PointerController {

    private class State(val bounds: Bounds, var pos: Point)

    private val states = mutableMapOf<Int, State>()

    private fun centre(b: Bounds) = Point(b.width / 2f, b.height / 2f)

    /**
     * Registers the pixel bounds of a display. A newly-seen display starts centred; an already-known
     * display keeps its current pointer position (clamped if the bounds changed) so routine display
     * refreshes never snap the pointer back to centre.
     */
    fun setBounds(displayId: Int, bounds: Bounds) {
        val existing = states[displayId]
        states[displayId] = when {
            existing == null -> State(bounds, centre(bounds))
            existing.bounds == bounds -> existing
            else -> State(
                bounds,
                Point(existing.pos.x.coerceIn(0f, bounds.width), existing.pos.y.coerceIn(0f, bounds.height)),
            )
        }
    }

    /** Current pointer position for a display (centre if untouched). */
    fun positionFor(displayId: Int): Point = state(displayId).pos

    /** Applies a delta, clamps to bounds, returns the new position. */
    fun move(displayId: Int, dx: Float, dy: Float): Point {
        val s = state(displayId)
        val nx = (s.pos.x + dx).coerceIn(0f, s.bounds.width)
        val ny = (s.pos.y + dy).coerceIn(0f, s.bounds.height)
        s.pos = Point(nx, ny)
        return s.pos
    }

    /** Re-centres the pointer for a display. */
    fun reset(displayId: Int) {
        val s = state(displayId)
        s.pos = centre(s.bounds)
    }

    private fun state(displayId: Int): State =
        states[displayId] ?: error("no bounds registered for display $displayId")
}
