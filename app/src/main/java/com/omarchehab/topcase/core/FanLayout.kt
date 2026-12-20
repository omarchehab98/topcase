package com.omarchehab.topcase.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where the buttons around a lifted finger go, for any number of them: the first and last hold the ends of an arc
 * above it, and the others share what is between evenly. Pure.
 */
object FanLayout {
    private const val ARC = 100.0  // degrees from first to last
    private const val HALF = 180.0 // the same for [MANY] or more, so the ends lie level with the finger
    private const val MANY = 5
    private val TIGHT = listOf(1f to ARC, 1.6f to 60.0) // where that has no room: how far out, and degrees
    private val TURNS = (0..180 step 15).flatMap { listOf(-it, it) }

    /**
     * Middles of [count] buttons of radius [button], [reach] away from the finger and within 0..[width], [top]..[bottom].
     * Those between the ends are farther out where they would touch otherwise. The arc turns aside where there is no
     * room, and is a row beside the finger on a low trackpad. The first is never to the right of the last. None if
     * not even that fits.
     */
    fun around(x: Float, y: Float, count: Int, reach: Float, button: Float, width: Float, top: Float, bottom: Float): List<Point> {
        fun fits(p: Point) = p.x >= button && p.x <= width - button && p.y >= top + button && p.y <= bottom - button
        fun arc(far: Float, span: Double, turn: Int): List<Point> {
            val step = if (count > 1) span / (count - 1) else 0.0
            val apart = if (count > 2) (button / sin(step / 2 * PI / 180)).toFloat() else 0f
            return List(count) {
                val a = (-90 + turn + if (count > 1) it * step - span / 2 else 0.0) * PI / 180
                val r = if (it == 0 || it == count - 1) far * reach else maxOf(far * reach, apart)
                Point(x + r * cos(a).toFloat(), y + r * sin(a).toFloat())
            }
        }
        val full = 1f to if (count >= MANY) HALF else ARC
        for ((far, span) in (listOf(full) + TIGHT).distinct()) for (turn in TURNS) arc(far, span, turn).let { if (it.all(::fits)) return if (it.last().x < it.first().x - 1) it.reversed() else it }
        if (bottom - top < 2 * button) return emptyList()
        val level = y.coerceIn(top + button, bottom - button)
        val right = List(count) { Point(x + reach + it * 2 * button, level) }
        val left = right.map { Point(2 * x - it.x, level) }.reversed()
        return (if (x < width / 2) listOf(right, left) else listOf(left, right)).firstOrNull { it.all(::fits) }.orEmpty()
    }
}
