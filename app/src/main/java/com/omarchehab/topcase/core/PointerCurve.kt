package com.omarchehab.topcase.core

import kotlin.math.exp
import kotlin.math.hypot

/**
 * How far the pointer moves for each px of finger travel: less when slow, to land on small things, and
 * more when fast, to cross the monitor. Speeds are finger px/ms, smoothed so one uneven frame doesn't
 * make the pointer jump. Tuned on a recorded session: short moves halve, long ones reach as far as the
 * constant 1.4 it replaced.
 */
class PointerCurve {
    private var speed = 0f
    private var lastMs = NONE

    fun gain(dx: Float, dy: Float, timeMs: Long): Float {
        val dt = timeMs - lastMs
        if (lastMs == NONE || dt !in 0..PAUSE_MS) {
            // A new movement. Its first step is a jump, however slow the finger, so it says nothing yet.
            speed = 0f
        } else if (dt > 0) {
            speed += (hypot(dx, dy) / dt - speed) * (1 - exp(-dt / SMOOTH_MS))
        }
        lastMs = timeMs
        return at(speed)
    }

    companion object {
        const val SLOW = 0.6f
        const val FAST = 1.8f
        private const val SLOW_SPEED = 0.2f
        private const val FAST_SPEED = 1.8f
        private const val SMOOTH_MS = 40f
        private const val PAUSE_MS = 100L
        private const val NONE = Long.MIN_VALUE / 2

        fun at(speed: Float): Float {
            val t = ((speed - SLOW_SPEED) / (FAST_SPEED - SLOW_SPEED)).coerceIn(0f, 1f)
            return SLOW + (FAST - SLOW) * t * t * (3 - 2 * t)
        }
    }
}
