package com.omarchehab.topcase.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Many springs between 0 and 1 that don't turn at once: the word to go the other way spreads from where the finger
 * pressed, at a steady speed, and each turns as it hears it. It turns from where it is at the speed it has, so a wave
 * can follow another halfway. Pure.
 */
class Ripple(private val places: List<Point>, start: Float) {

    private class Wave(val fromMs: Long, val goal: Float, val delays: FloatArray)

    private val waves = ArrayList<Wave>()
    private val x = FloatArray(places.size) { start }
    private val v = FloatArray(places.size)
    private val goal = FloatArray(places.size) { start }
    private val heard = IntArray(places.size)
    private val at = DoubleArray(places.size)

    /** A press at [x], [y] sends everything to [goal]. */
    fun send(goal: Float, x: Float, y: Float, nowMs: Long) {
        val far = places.map { hypot(it.x - x, it.y - y) }
        val most = far.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        if (waves.isEmpty()) at.fill(nowMs.toDouble())
        waves += Wave(nowMs, goal, FloatArray(places.size) { SPREAD_MS * far[it] / most })
    }

    fun moveTo(nowMs: Long) {
        for (i in places.indices) {
            while (heard[i] < waves.size) {
                val w = waves[heard[i]]
                val turn = w.fromMs + w.delays[i].toDouble()
                if (turn > nowMs) break
                step(i, turn)
                goal[i] = w.goal
                heard[i]++
            }
            step(i, nowMs.toDouble())
        }
    }

    /** Where one is. It passes its goal by a little before it rests. */
    operator fun get(i: Int) = x[i]

    /** How fast one is going, from 0 to about 1. */
    fun speed(i: Int) = (abs(v[i]) / TOP_SPEED).coerceAtMost(1f)

    val resting get() = places.indices.all { heard[it] == waves.size && abs(x[it] - goal[it]) < 0.002f && abs(v[it]) < 0.1f }

    /** The exact motion of a spring, so it is the same at any frame rate. */
    private fun step(i: Int, toMs: Double) {
        val t = (toMs - at[i]) / 1000
        if (t <= 0) return
        at[i] = toMs
        val off = (x[i] - goal[i]).toDouble(); val speed = v[i].toDouble()
        val fade = exp(-DAMPING * STIFF * t)
        val swing = STIFF * sqrt(1 - DAMPING * DAMPING)
        val c = cos(swing * t); val s = sin(swing * t)
        x[i] = (goal[i] + fade * (off * c + (speed + DAMPING * STIFF * off) / swing * s)).toFloat()
        v[i] = (fade * (speed * c - (DAMPING * STIFF * speed + STIFF * STIFF * off) / swing * s)).toFloat()
    }

    companion object {
        /** From the first to turn to the last. */
        const val SPREAD_MS = 120f
        private const val STIFF = 27.0
        private const val DAMPING = 0.8
        private const val TOP_SPEED = 12f
    }
}
