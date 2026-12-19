package com.example.deskpad.core

import kotlin.math.abs
import kotlin.math.sign

/** Vertical finger speed over the last moments of a scroll, so lifting the fingers can fling. */
class ScrollSpeed {
    private data class Sample(val dy: Float, val timeMs: Long)
    private val samples = ArrayDeque<Sample>()

    fun reset() = samples.clear()

    fun add(dy: Float, timeMs: Long) {
        samples.addLast(Sample(dy, timeMs))
        while (timeMs - samples.first().timeMs > WINDOW_MS) samples.removeFirst()
    }

    /** px/s at [timeMs], or 0 if the fingers had come to rest before lifting. */
    fun at(timeMs: Long): Float {
        val last = samples.lastOrNull() ?: return 0f
        if (samples.size < 2 || timeMs - last.timeMs > REST_MS) return 0f
        // The first sample's movement happened before its timestamp, so it isn't part of the span.
        val span = last.timeMs - samples.first().timeMs
        return if (span <= 0) 0f else samples.drop(1).sumOf { it.dy.toDouble() }.toFloat() / span * 1000f
    }

    private companion object {
        const val WINDOW_MS = 100L
        const val REST_MS = 50L
    }
}

/** Builds speed over repeated flicks in the same direction, so a long page takes a few flicks. */
class FlingBooster {
    private var lastTimeMs = 0L
    private var lastSign = 0f
    private var streak = 0

    fun boost(speed: Float, timeMs: Long): Float {
        val continues = sign(speed) == lastSign && timeMs - lastTimeMs <= STREAK_MS
        streak = if (continues) minOf(streak + 1, GAINS.size - 1) else 0
        lastTimeMs = timeMs
        lastSign = sign(speed)
        return (speed * GAINS[streak]).coerceIn(-MAX_SPEED, MAX_SPEED)
    }

    private companion object {
        const val STREAK_MS = 1000L
        val GAINS = floatArrayOf(1f, 1.6f, 2.5f, 4f, 6f)
        const val MAX_SPEED = 24000f
    }
}

/** A straight swipe that leaves the touched view flinging. */
data class FlingSwipe(val fromY: Float, val toY: Float, val durationMs: Long) {
    companion object {
        /**
         * Starts at the cursor, so it lands in the window being scrolled, and moves at [speed] px/s.
         * Near a screen edge it starts a little further back to make room.
         */
        fun at(cursorY: Float, speed: Float, height: Float): FlingSwipe {
            val dir = sign(speed)
            val wanted = abs(speed) * LONG_MS / 1000f
            val room = if (dir > 0) height - 1f - cursorY else cursorY - 1f
            val back = (wanted - room).coerceIn(0f, MAX_BACK)
            val from = (cursorY - dir * back).coerceIn(1f, height - 1f)
            val to = (from + dir * wanted).coerceIn(1f, height - 1f)
            // Less room means a shorter swipe at the same speed, down to what still registers.
            val ms = (abs(to - from) / abs(speed) * 1000f).toLong().coerceIn(SHORT_MS, LONG_MS)
            return FlingSwipe(from, to, ms)
        }

        private const val LONG_MS = 80L
        private const val SHORT_MS = 50L
        private const val MAX_BACK = 150f
    }
}
