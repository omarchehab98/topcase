package com.omarchehab.topcase.core

import kotlin.math.abs
import kotlin.math.floor

/** The apps on the Dock: [pinned] ones where the user put them, then the others opened last, newest first. */
data class DockApps(val pinned: List<String> = emptyList(), val recent: List<String> = emptyList()) {

    fun opened(id: String) =
        if (id in pinned) this else copy(recent = (listOf(id) + (recent - id)).take(KEPT))

    /** Pins [id] before the pinned app at [index], or moves it there, if that makes no more than [most]. [index] doesn't count [id] itself. */
    fun pin(id: String, index: Int, most: Int): DockApps {
        val others = pinned - id
        if (others.size >= most) return this
        val at = index.coerceIn(0, others.size)
        return DockApps(others.take(at) + id + others.drop(at), recent - id)
    }

    /** It goes next door, to the recent ones. */
    fun unpin(id: String) = DockApps(pinned - id).copy(recent = (listOf(id) + (recent - id)).take(KEPT))

    /** Off the Dock altogether. */
    fun remove(id: String) = DockApps(pinned - id, recent - id)

    /** Without apps that were uninstalled. */
    fun only(installed: Set<String>) = DockApps(pinned.filter { it in installed }, recent.filter { it in installed })

    fun save() = pinned.joinToString("\n") + "\n\n" + recent.joinToString("\n")

    companion object {
        /** Places shown at least. The empty ones invite apps. */
        const val SLOTS = 3
        private const val KEPT = 10

        fun load(saved: String): DockApps {
            val parts = saved.split("\n\n")
            fun ids(i: Int) = parts.getOrElse(i) { "" }.split("\n").filter { it.isNotBlank() }
            val pinned = ids(0)
            return DockApps(pinned, ids(1) - pinned.toSet())
        }
    }
}

/**
 * Where the icons go: centered, and a little larger the fewer there are, but each with at least [TARGET] dp to press.
 * Positions are the middles, in the units of [width]; [unit] is one dp.
 */
class DockLayout(width: Float, unit: Float, pinned: Int, recent: Int, largest: Float = MAX_SCALE) {
    val scale: Float
    /** What each icon has to itself, from side to side. */
    val pitch: Float
    val centers: List<Float>
    /** The line between pinned and recent apps, if there are both. */
    val divider: Float?

    init {
        val n = pinned + recent
        val gap = if (pinned > 0 && recent > 0) DIVIDER * unit else 0f
        val room = if (n > 0) (width - gap) / (n * PITCH * unit) else MAX_SCALE
        scale = minOf((MAX_SCALE - (MAX_SCALE - 1) * (n - FEW) / (CROWDED - FEW)).coerceIn(1f, MAX_SCALE), room, largest.coerceAtLeast(1f)).coerceAtLeast(TARGET / PITCH)
        pitch = PITCH * unit * scale
        val start = (width - n * pitch - gap) / 2
        centers = List(n) { start + (it + 0.5f) * pitch + if (it >= pinned) gap else 0f }
        divider = if (gap > 0) start + pinned * pitch + gap / 2 else null
    }

    companion object {
        /** The least a finger needs, by Android's accessibility guidelines, in dp. */
        const val TARGET = 48f
        const val PITCH = 54f // dp per icon that is neither enlarged nor squeezed
        private const val MOST = 10
        private const val DIVIDER = 9f
        private const val MAX_SCALE = 1.2f
        private const val FEW = 3
        private const val CROWDED = 7

        /** How many apps can be pinned on a Dock this wide. With one less, there is room for a recent one and the line. */
        fun pinnedRoom(widthDp: Float) = floor((widthDp - DIVIDER) / TARGET).toInt().coerceIn(DockApps.SLOTS, MOST)

        /**
         * How many recent apps fill what the pinned ones leave. Only pinning squeezes the icons, except that the last
         * free place is used, so that an app has somewhere to go when it is unpinned.
         */
        fun recentRoom(widthDp: Float, pinned: Int): Int {
            fun fit(each: Float) = floor((widthDp - DIVIDER) / each).toInt() - pinned
            return maxOf(fit(PITCH), fit(TARGET).coerceAtMost(1), 0)
        }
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
