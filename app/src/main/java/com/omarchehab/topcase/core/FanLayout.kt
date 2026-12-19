package com.omarchehab.topcase.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Where the buttons around a resting finger go: an arc above it, turned aside where there is no room, and farther out in corners. Pure. */
object FanLayout {
    private val ARCS = listOf(1f to 50.0, 1.6f to 30.0) // how far out, and degrees between buttons
    private val TURNS = listOf(0, -30, 30, -45, 45, -60, 60, -90, 90, -120, 120, -135, 135, 180)

    /** Middles of [count] buttons of radius [button], [reach] away from the finger and within 0..[width], [top]..[bottom]. None if they don't fit. */
    fun around(x: Float, y: Float, count: Int, reach: Float, button: Float, width: Float, top: Float, bottom: Float): List<Point> {
        fun at(far: Float, step: Double, turn: Int) = List(count) {
            val a = (-90 + turn + (it - (count - 1) / 2.0) * step) * PI / 180
            Point(x + far * reach * cos(a).toFloat(), y + far * reach * sin(a).toFloat())
        }
        fun fits(p: Point) = p.x >= button && p.x <= width - button && p.y >= top + button && p.y <= bottom - button
        return ARCS.flatMap { (far, step) -> TURNS.map { at(far, step, it) } }.firstOrNull { it.all(::fits) }.orEmpty()
    }
}
