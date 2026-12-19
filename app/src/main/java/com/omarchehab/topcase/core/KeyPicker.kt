package com.omarchehab.topcase.core

import kotlin.math.hypot

/** A key's place on the keyboard. [letter] is set only on letter keys, which are all the same size. */
class KeySpot(val left: Float, val top: Float, val right: Float, val bottom: Float, val letter: Char? = null) {
    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2
}

/**
 * Decides which key a touch meant, the way phone keyboards do:
 *  - there are no dead gaps: the nearest key gets it;
 *  - fingers land a little below where they aim, so the touch counts as slightly higher;
 *  - near the border of two letters, the one more likely after the last letter gets a little more room.
 *
 * The odds only move a border by up to [MAX_SHIFT] of a key, so the middle of a key always types that key.
 */
object KeyPicker {
    private const val STEP = 0.05f // border shift per step of odds, as a share of a key, both sides together
    const val MAX_SHIFT = STEP * 8 / 2

    /** [previous] is the letter typed last, a space for a new word, or null to leave the odds out. */
    fun pick(keys: List<KeySpot>, x: Float, touchY: Float, aimUp: Float, maxGap: Float, previous: Char?): Int? {
        val y = touchY - aimUp
        fun gap(k: KeySpot) = hypot(maxOf(k.left - x, 0f, x - k.right), maxOf(k.top - y, 0f, y - k.bottom))
        val nearest = keys.indices.minByOrNull { gap(keys[it]) } ?: return null
        if (gap(keys[nearest]) > maxGap + aimUp) return null
        val k = keys[nearest]
        if (previous == null || k.letter == null) return nearest
        val w = k.right - k.left; val h = k.bottom - k.top
        fun score(i: Int) = keys[i].let { hypot((it.x - x) / w, (it.y - y) / h) - STEP * LetterOdds.after(previous, it.letter!!) }
        // Only a direct neighbour can take it: a side or corner away.
        return keys.indices.filter { keys[it].letter != null && kotlin.math.abs(keys[it].x - k.x) < 1.2f * w && kotlin.math.abs(keys[it].y - k.y) < 1.5f * h }
            .filter { it == nearest || kotlin.math.abs(keys[it].y - k.y) < h / 2 } // rows keep their borders
            .minBy(::score)
    }
}
