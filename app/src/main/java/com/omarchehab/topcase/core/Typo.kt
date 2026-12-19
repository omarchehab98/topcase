package com.omarchehab.topcase.core

import kotlin.math.abs

/** How far what was typed is from a word, if a finger slipped. */
object Typo {
    private val rows = listOf("1234567890" to 0f, "qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)

    /** Whether two keys touch. */
    fun neighbors(a: Char, b: Char): Boolean {
        val (ra, xa) = spot(a) ?: return false
        val (rb, xb) = spot(b) ?: return false
        return a != b && abs(ra - rb) <= 1 && abs(xa - xb) <= 1f
    }

    private fun spot(c: Char): Pair<Int, Float>? {
        for ((r, row) in rows.withIndex()) row.first.indexOf(c).let { if (it >= 0) return r to it + row.second }
        return null
    }

    /** What may be wrong in a word of this length. Short ones are too alike. */
    fun allowed(length: Int) = when { length < 3 -> 0f; length == 3 -> 0.5f; length < 6 -> 1f; length < 8 -> 1.3f; else -> 1.8f }

    /** Mistakes in [typed] as the beginning of [word], or null if there are more than [allowed]. */
    fun cost(typed: String, word: String): Float? {
        val max = allowed(typed.length)
        if (max == 0f || word.length < typed.length - 2) return null
        val n = minOf(word.length, typed.length + 2)
        var before = FloatArray(n + 1)
        var last = FloatArray(n + 1) { it * MISSED }
        for (i in 1..typed.length) {
            val t = typed[i - 1]
            val now = FloatArray(n + 1)
            now[0] = i * 1f
            for (j in 1..n) {
                val w = word[j - 1]
                val swap = if (t == w) 0f else if (neighbors(t, w)) SLIPPED else if (t in VOWELS && w in VOWELS) SOUNDS_ALIKE else 1f
                // Nobody gets the first letter wrong unless the finger slipped.
                var best = last[j - 1] + if (i == 1 && j == 1 && swap > SLIPPED) 2f else swap
                best = minOf(best, last[j] + if (i > 1 && t == typed[i - 2]) SLIPPED else 1f) // one too many
                best = minOf(best, now[j - 1] + MISSED)
                if (i > 1 && j > 1 && t == word[j - 2] && typed[i - 2] == w) best = minOf(best, before[j - 2] + SWAPPED)
                now[j] = best
            }
            if (now.min() > max && last.min() > max) return null
            before = last; last = now
        }
        return last.min().takeIf { it <= max }
    }

    private const val VOWELS = "aeiouy"
    private const val SLIPPED = 0.5f
    private const val SWAPPED = 0.5f
    private const val SOUNDS_ALIKE = 0.8f
    private const val MISSED = 0.8f
}
