package com.omarchehab.topcase.core

import kotlin.math.abs
import kotlin.math.floor

/** The apps on the Dock: [pinned] ones where the user put them, then the others opened last, newest first. */
data class DockApps(val pinned: List<String> = emptyList(), val recent: List<String> = emptyList()) {

    val full get() = pinned.size >= MAX_PINNED

    fun opened(id: String) =
        if (id in pinned) this else copy(recent = (listOf(id) + (recent - id)).take(KEPT))

    /** Pins [id] before the pinned app at [index], or moves it there. [index] doesn't count [id] itself. */
    fun pin(id: String, index: Int): DockApps {
        val others = pinned - id
        if (others.size >= MAX_PINNED) return this
        val at = index.coerceIn(0, others.size)
        return DockApps(others.take(at) + id + others.drop(at), recent - id)
    }

    fun unpin(id: String) = copy(pinned = pinned - id)

    /** Off the Dock, pinned or recent. */
    fun remove(id: String) = DockApps(pinned - id, recent - id)

    /** Without apps that were uninstalled. */
    fun only(installed: Set<String>) = DockApps(pinned.filter { it in installed }, recent.filter { it in installed })

    fun save() = pinned.joinToString("\n") + "\n\n" + recent.joinToString("\n")

    companion object {
        const val MAX_PINNED = 6
        /** Places shown at least. The empty ones invite apps. */
        const val SLOTS = 3
        private const val KEPT = 8

        fun load(saved: String): DockApps {
            val parts = saved.split("\n\n")
            fun ids(i: Int) = parts.getOrElse(i) { "" }.split("\n").filter { it.isNotBlank() }
            val pinned = ids(0).take(MAX_PINNED)
            return DockApps(pinned, ids(1) - pinned.toSet())
        }
    }
}

/**
 * Where the icons go: centered, and a little larger the fewer there are. Positions are the middles, in the
 * units of [width]; [unit] is one dp.
 */
class DockLayout(width: Float, unit: Float, pinned: Int, recent: Int) {
    val scale: Float
    val centers: List<Float>
    /** The line between pinned and recent apps, if there are both. */
    val divider: Float?

    init {
        val n = pinned + recent
        scale = (MAX_SCALE - (MAX_SCALE - 1) * (n - FEW) / (CROWDED - FEW)).coerceIn(1f, MAX_SCALE)
        val pitch = PITCH * unit * scale
        val gap = if (pinned > 0 && recent > 0) DIVIDER * unit else 0f
        val start = (width - n * pitch - gap) / 2
        centers = List(n) { start + (it + 0.5f) * pitch + if (it >= pinned) gap else 0f }
        divider = if (gap > 0) start + pinned * pitch + gap / 2 else null
    }

    companion object {
        const val PITCH = 54f // dp per icon in a crowded Dock
        private const val DIVIDER = 13f
        private const val MAX_SCALE = 1.2f
        private const val FEW = 3
        private const val CROWDED = 7
        private const val MAX_RECENT = 3

        /** How many recent apps fit next to the pinned ones. */
        fun recentRoom(widthDp: Float, pinned: Int) =
            (floor((widthDp - DIVIDER) / PITCH).toInt() - pinned).coerceIn(0, MAX_RECENT)
    }
}

/**
 * Where a dragged icon would land, while it moves along the Dock. The next icon makes way early, once the dragged
 * one has gone [EARLY] of the way to it, as on the Mac. Going back works the same way, so it goes by direction:
 * with one fixed line halfway, every swap would come late.
 */
class Reorder(x: Float, var slot: Int) {
    private var far = x // the farthest it got in this direction
    private var right: Boolean? = null

    /** [centers] are the middles of the slots as shown, with the gap at [slot]. */
    fun moveTo(x: Float, centers: List<Float>): Int {
        if (centers.size < 2) return slot
        val pitch = centers[1] - centers[0]
        when (right) {
            null -> if (abs(x - far) > TURN * pitch) { right = x > far; far = x }
            true -> if (x > far) far = x else if (far - x > TURN * pitch) { right = false; far = x }
            false -> if (x < far) far = x else if (x - far > TURN * pitch) { right = true; far = x }
        }
        when (right) {
            true -> slot = maxOf(slot, centers.count { it + EARLY * pitch < x })
            false -> slot = minOf(slot, centers.count { it - EARLY * pitch < x } - 1)
            null -> {}
        }
        slot = slot.coerceIn(0, centers.size - 1)
        return slot
    }

    private companion object {
        const val EARLY = 0.3f
        const val TURN = 0.12f // a wobble isn't turning back
    }
}
