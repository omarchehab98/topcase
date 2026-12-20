package com.omarchehab.topcase.core

import kotlin.math.abs
import kotlin.math.hypot

/** A key's place on the keyboard. [letter] is set only on letter keys, which are all the same size. */
class KeySpot(val left: Float, val top: Float, val right: Float, val bottom: Float, val letter: Char? = null, val kind: Kind = Kind.OTHER) {
    enum class Kind { DIGIT, BACKSPACE, OTHER }

    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2
}

/**
 * Decides which key a touch meant, the way phone keyboards do:
 *  - there are no dead gaps: the nearest key gets it;
 *  - fingers land a little below where they aim, so the touch counts as slightly higher;
 *  - near the border of two letters, beside or above each other, the one more likely to come next gets more room;
 *  - fingers fall short of backspace, so it reaches up into the letter above, unless that one is likely next;
 *  - inside a word, the lower edge of the digits belongs to the letters below.
 *
 * Borders move by up to [MAX_SHIFT] of a key, so the middle of a key, half its width and height, always types that key.
 */
object KeyPicker {
    private const val STEP = 0.06f // how much nearer a letter counts per step of odds, as a share of a key
    const val MAX_SHIFT = 0.25f
    private const val REACH = 0.2f // of backspace, as a share of a row
    private const val LIKELY = 1f  // twice as likely as an average letter
    private const val DIGIT_EDGE = 0.15f

    /** [odds] are how likely a letter is now, in powers of two; null leaves them out. */
    fun pick(keys: List<KeySpot>, x: Float, touchY: Float, aimUp: Float, maxGap: Float, odds: ((Char) -> Float)?, midWord: Boolean = false): Int? {
        val y = touchY - aimUp
        fun gap(k: KeySpot) = hypot(maxOf(k.left - x, 0f, x - k.right), maxOf(k.top - y, 0f, y - k.bottom))
        val nearest = keys.indices.minByOrNull { gap(keys[it]) } ?: return null
        if (gap(keys[nearest]) > maxGap + aimUp) return null
        val k = keys[nearest]
        if (odds == null) return nearest
        if (k.kind == KeySpot.Kind.DIGIT && midWord) {
            val below = keys.indices.filter { keys[it].letter != null && keys[it].y > k.y }.minByOrNull { gap(keys[it]) } ?: return nearest
            return if (y > border(k, keys[below]) - DIGIT_EDGE * (keys[below].y - k.y)) below else nearest
        }
        if (k.letter == null) return nearest
        val back = keys.indexOfFirst { it.kind == KeySpot.Kind.BACKSPACE && x >= it.left && x <= it.right && it.y > k.y && it.y - k.y < 1.5f * (k.bottom - k.top) }
        if (back >= 0 && odds(k.letter) < LIKELY && y > border(k, keys[back]) - REACH * (keys[back].y - k.y)) return back
        val w = k.right - k.left; val h = k.bottom - k.top
        if (abs(x - k.x) < (0.5f - MAX_SHIFT) * w && abs(y - k.y) < (0.5f - MAX_SHIFT) * h) return nearest
        fun score(i: Int) = keys[i].let { hypot((it.x - x) / w, (it.y - y) / h) - (STEP * odds(it.letter!!)).coerceIn(-MAX_SHIFT, MAX_SHIFT) }
        // Only a direct neighbour can take it: a side or corner away.
        return keys.indices.filter { keys[it].letter != null && abs(keys[it].x - k.x) < 1.2f * w && abs(keys[it].y - k.y) < 1.5f * h }
            .minBy(::score)
    }

    private fun border(above: KeySpot, below: KeySpot) = (above.bottom + below.top) / 2
}
