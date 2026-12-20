package com.omarchehab.topcase.core

import kotlin.math.abs

enum class Width(val part: Float) { THIRD(1 / 3f), HALF(1 / 2f), TWO_THIRDS(2 / 3f), FULL(1f) }

/** What a window button does: puts the front window there, at the next of these widths with each press. */
enum class Place(val steps: List<Width>) {
    LEFT(listOf(Width.HALF, Width.THIRD, Width.TWO_THIRDS)),
    RIGHT(listOf(Width.HALF, Width.THIRD, Width.TWO_THIRDS)),
    CENTER(listOf(Width.FULL, Width.TWO_THIRDS, Width.THIRD)),
}

/**
 * Works out the next width from where the window is, so it stays right when the person moves, resizes or
 * switches windows in between.
 */
class Tiling(private val width: Int, private val height: Int) {

    /** One side of a window to move, and where to. */
    data class Edge(val left: Boolean, val to: Int)

    /**
     * The width after this many [presses]. A window that comes from elsewhere starts with the room its neighbor at the
     * other side leaves, so that two presses set up two windows; with no neighbor, at the first step.
     */
    fun next(w: DeskWindow, place: Place, others: List<DeskWindow> = emptyList(), presses: Int = 1): Width {
        val at = stepOf(w, place)
        val first = if (at != null) place.steps.indexOf(at) + 1 else place.steps.indexOf(left(w, place, others) ?: place.steps[0])
        return place.steps[(first + presses - 1) % place.steps.size]
    }

    /** What the window in sight at the other side leaves of the width. [others] go from front to back. */
    private fun left(w: DeskWindow, place: Place, others: List<DeskWindow>): Width? {
        val across = when (place) { Place.LEFT -> Place.RIGHT; Place.RIGHT -> Place.LEFT; Place.CENTER -> return null }
        val neighbor = others.firstOrNull { it.id != w.id && isAt(it, across) } ?: return null
        val room = 1 - part(neighbor) // none beside one over the whole screen, which hides the rest
        return place.steps.firstOrNull { abs(room - it.part) <= NEAR }
    }

    /** Null if the window isn't at one of [place]'s steps. */
    fun stepOf(w: DeskWindow, place: Place): Width? {
        if (!isAt(w, place)) return null
        val part = part(w)
        return place.steps.firstOrNull { abs(part - it.part) <= NEAR }
            // An app may not go as narrow as a third. Then this is its third, or the cycle would never get past it.
            ?: Width.THIRD.takeIf { part < place.steps.map { s -> s.part }.sorted()[1] }
    }

    /** Where to go when the app allowed no change towards [failed]: the next step wider than it is now, if any. */
    fun instead(w: DeskWindow, place: Place, failed: Width): Width? {
        if (!isAt(w, place)) return null
        val at = place.steps.indexOf(failed) + 1
        return (place.steps.drop(at) + place.steps.take(at)).firstOrNull { it.part > part(w) + NEAR }
    }

    /**
     * The edges to move one after the other, the [moved]th now; null when done. In the center each edge mirrors
     * where the other one really got to, so a window that can't get narrow enough still ends in the middle.
     */
    fun edge(w: DeskWindow, place: Place, to: Width, moved: Int): Edge? {
        val size = (width * to.part).toInt()
        val edge = when {
            place == Place.LEFT -> Edge(false, size).takeIf { moved == 0 }
            place == Place.RIGHT -> Edge(true, width - size).takeIf { moved == 0 }
            moved == 0 -> Edge(true, (width - size) / 2)
            moved == 1 -> Edge(false, width - w.left)
            moved == 2 -> Edge(true, width - w.right)
            else -> null
        } ?: return null
        return edge.takeIf { abs(it.to - if (it.left) w.left else w.right) > width * EXACT }
    }

    fun same(a: DeskWindow, b: DeskWindow) =
        abs(a.left - b.left) <= width * NEAR && abs(a.right - b.right) <= width * NEAR

    /**
     * Whether another window lies against the edge that [place] moves. Android may have joined the two, and
     * then that edge belongs to the divider between them.
     */
    fun isJoined(w: DeskWindow, others: List<DeskWindow>, place: Place) = place != Place.CENTER && others.any {
        it.id != w.id && isTall(it) &&
            abs(if (place == Place.LEFT) it.left - w.right else w.left - it.right) <= width * NEAR
    }

    private fun part(w: DeskWindow) = (w.right - w.left) / width.toFloat()

    /** The status bar and taskbar take up the rest. */
    private fun isTall(w: DeskWindow) = w.bottom - w.top >= height * TALL

    private fun isAt(w: DeskWindow, place: Place) = isTall(w) && when (place) {
        Place.LEFT -> w.left <= width * NEAR
        Place.RIGHT -> w.right >= width * (1 - NEAR)
        Place.CENTER -> abs(w.left + w.right - width) <= width * NEAR
    }

    private companion object {
        const val NEAR = 0.04f
        const val EXACT = 0.01f
        const val TALL = 0.8f
    }
}
