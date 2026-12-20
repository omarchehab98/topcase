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
class Tiling(
    private val width: Int,
    private val height: Int,
    /** Whether the window was asked to be a third wide and stopped short, as some apps do. */
    private val stoppedShort: (DeskWindow) -> Boolean = { false },
) {

    /** One side of a window to move, and where to. */
    data class Edge(val left: Boolean, val to: Int)

    /** Where a window is to end up: at a [step], or without one in the room between its neighbors. */
    data class Goal(val left: Int, val right: Int, val step: Width?)

    /**
     * Where this many [presses] lead. [others] go from front to back. With a window at either side, the center has only
     * two places worth having, full screen and the room between them; any other width would lie over both.
     */
    fun goal(w: DeskWindow, place: Place, others: List<DeskWindow>, presses: Int = 1): Goal {
        val room = if (place == Place.CENTER) between(w, others) else null
        if (room == null) return goal(place, next(w, place, others, presses))
        val isFull = stepOf(w, place) == Width.FULL
        return if (isFull == (presses % 2 == 1)) room else goal(place, Width.FULL)
    }

    fun goal(place: Place, step: Width): Goal {
        val size = (width * step.part).toInt()
        val left = when (place) { Place.LEFT -> 0; Place.RIGHT -> width - size; Place.CENTER -> (width - size) / 2 }
        return Goal(left, if (place == Place.LEFT) size else width - if (place == Place.CENTER) left else 0, step)
    }

    private fun between(w: DeskWindow, others: List<DeskWindow>): Goal? {
        val beside = others.filter { it.id != w.id }
        val left = beside.firstOrNull { isAt(it, Place.LEFT) }?.right ?: return null
        val right = beside.firstOrNull { isAt(it, Place.RIGHT) }?.left ?: return null
        return Goal(left, right, null).takeIf { right - left >= width * ROOM }
    }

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
            // Then this is its third, or the cycle would never get past it. A width chosen by hand isn't.
            ?: Width.THIRD.takeIf { part < place.steps.map { s -> s.part }.sorted()[1] && stoppedShort(w) }
    }

    /**
     * Where to go when the app allowed no change towards [failed]: the next step wider than it is now, if any. One that
     * stayed full screen may still go to the half Android itself puts it in.
     */
    fun instead(w: DeskWindow, place: Place, failed: Width): Width? {
        if (!isAt(w, place)) return null
        if (place != Place.CENTER && stepOf(w, Place.CENTER) == Width.FULL) return place.steps[0].takeIf { it != failed }
        val at = place.steps.indexOf(failed) + 1
        return (place.steps.drop(at) + place.steps.take(at)).firstOrNull { it.part > part(w) + NEAR }
    }

    /**
     * The edges to move one after the other, the [moved]th now; null when done. In the center each edge mirrors
     * where the other one really got to, so a window that can't get narrow enough still ends in the middle. Between
     * neighbors it keeps its left edge instead, and lies over only one of them.
     */
    fun edge(w: DeskWindow, place: Place, to: Goal, moved: Int): Edge? {
        val edge = when {
            place == Place.LEFT -> Edge(false, to.right).takeIf { moved == 0 }
            place == Place.RIGHT -> Edge(true, to.left).takeIf { moved == 0 }
            moved == 0 -> Edge(true, to.left)
            to.step == null -> Edge(false, to.right).takeIf { moved == 1 }
            moved == 1 -> Edge(false, to.left + to.right - w.left)
            moved == 2 -> Edge(true, to.left + to.right - w.right)
            else -> null
        } ?: return null
        return edge.takeIf { !isThere(w, it) }
    }

    fun isThere(w: DeskWindow, edge: Edge) = abs(edge.to - if (edge.left) w.left else w.right) <= width * EXACT

    fun isThere(w: DeskWindow, goal: Goal) =
        isTall(w) && abs(w.left - goal.left) <= width * NEAR && abs(w.right - goal.right) <= width * NEAR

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

    /** The window at the other side, in sight or not. [others] go from front to back. */
    fun <T> beside(w: DeskWindow, place: Place, others: List<T>, window: (T) -> DeskWindow): T? {
        val across = when (place) { Place.LEFT -> Place.RIGHT; Place.RIGHT -> Place.LEFT; Place.CENTER -> return null }
        return others.firstOrNull { o -> window(o).let { it.id != w.id && isAt(it, across) && !isAt(it, place) } }
    }

    /**
     * Whether a window stands in the middle that has others at its sides, or room for them. Two that Android has joined
     * always fill the monitor, so beside it none are.
     */
    fun sharesMiddle(w: DeskWindow, place: Place, others: List<DeskWindow>) = place != Place.CENTER && others.any {
        it.id != w.id && isAt(it, Place.CENTER) && part(it) <= Width.HALF.part
    }

    /**
     * The middle of the gap between a window at [place] and the one [beside] it. Android leaves one, no wider than [most],
     * between two it has paired, and its resize bar is in it. No window is, so a touch there can't be meant for an app.
     */
    fun seam(w: DeskWindow, beside: DeskWindow, place: Place, most: Int): Int? {
        if (!isAt(w, place) || !isTall(beside)) return null
        val from = if (place == Place.LEFT) w.right else beside.right
        val to = if (place == Place.LEFT) beside.left else w.left
        return ((from + to) / 2).takeIf { to - from in SEAM..most }
    }

    /** Whether a window that was to be a third wide isn't, though no more is under way. */
    fun stopsShort(w: DeskWindow, to: Goal) = to.step == Width.THIRD && part(w) > Width.THIRD.part + NEAR

    /** The edge that the seam is at. */
    fun inner(place: Place, to: Goal) = if (place == Place.LEFT) Edge(false, to.right) else Edge(true, to.left)

    private fun part(w: DeskWindow) = (w.right - w.left) / width.toFloat()

    /** The status bar and taskbar take up the rest. */
    private fun isTall(w: DeskWindow) = w.bottom - w.top >= height * TALL

    /** At [place] with any width, so that only its inner edges have to move. Full screen is at all of them. */
    fun isAt(w: DeskWindow, place: Place) = isTall(w) && when (place) {
        Place.LEFT -> w.left <= width * NEAR
        Place.RIGHT -> w.right >= width * (1 - NEAR)
        Place.CENTER -> abs(w.left + w.right - width) <= width * NEAR
    }

    private companion object {
        const val NEAR = 0.04f
        const val EXACT = 0.01f
        const val SEAM = 3
        const val TALL = 0.8f
        const val ROOM = 0.25f // apps hardly go narrower
    }
}
