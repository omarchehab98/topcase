package com.omarchehab.topcase.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign

/** Vertical finger speed over the last moments of a scroll, so lifting the fingers can flick. */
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

/**
 * Sets how hard a flick lands: gently when the fingers came a short way, harder the further they came,
 * and harder again over repeated flicks in the same direction, so a long page takes a few of them.
 */
class FlickBooster {
    private var lastTimeMs = 0L
    private var lastSign = 0f
    private var streak = 0

    fun boost(speed: Float, travel: Float, timeMs: Long): Float {
        val continues = sign(speed) == lastSign && timeMs - lastTimeMs <= STREAK_MS
        streak = if (continues) minOf(streak + 1, GAINS.size - 1) else 0
        lastTimeMs = timeMs
        lastSign = sign(speed)
        return (speed * reach(travel) * GAINS[streak]).coerceIn(-MAX_SPEED, MAX_SPEED)
    }

    private fun reach(travel: Float) =
        SHORT_GAIN + (LONG_GAIN - SHORT_GAIN) * ((travel - SHORT_PX) / (LONG_PX - SHORT_PX)).coerceIn(0f, 1f)

    private companion object {
        const val SHORT_PX = 250f
        const val LONG_PX = 600f
        const val SHORT_GAIN = 0.75f
        const val LONG_GAIN = 1.2f
        const val STREAK_MS = 1000L
        val GAINS = floatArrayOf(1f, 1.25f, 2f, 3.2f, 5f)
        const val MAX_SPEED = 24000f
    }
}

/** A straight swipe that leaves the touched view flicking. */
data class FlickSwipe(val fromY: Float, val toY: Float, val durationMs: Long) {
    companion object {
        /**
         * Starts at the pointer, so it lands in the window being scrolled, and moves at [speed] px/s.
         * Near a screen edge it starts a little further back to make room.
         */
        fun at(pointerY: Float, speed: Float, height: Float): FlickSwipe {
            val dir = sign(speed)
            val wanted = abs(speed) * LONG_MS / 1000f
            val room = if (dir > 0) height - 1f - pointerY else pointerY - 1f
            val back = (wanted - room).coerceIn(0f, MAX_BACK)
            val from = (pointerY - dir * back).coerceIn(1f, height - 1f)
            val to = (from + dir * wanted).coerceIn(1f, height - 1f)
            // Less room means a shorter swipe at the same speed, down to what still registers.
            val ms = (abs(to - from) / abs(speed) * 1000f).toLong().coerceIn(SHORT_MS, LONG_MS)
            return FlickSwipe(from, to, ms)
        }

        private const val LONG_MS = 80L
        private const val SHORT_MS = 50L
        private const val MAX_BACK = 150f
    }
}

/**
 * How long content coasts after a flick at [speed] px/s: Android's own formula (OverScroller), plus time
 * for the flick to get going.
 */
fun coastMs(speed: Float, density: Float): Long {
    val friction = 0.015f * 9.80665f * 39.37f * 160f * density * 0.84f
    return (1000 * exp(ln(0.35f * abs(speed) / friction) / 1.358f)).toLong() + 400L
}
