package com.omarchehab.topcase.core

import kotlin.math.log2
import kotlin.math.pow

/**
 * How likely a letter is after the ones typed so far in a word. It looks at the words that begin that way, and leans on
 * [LetterOdds] where they are few, as in a name. Pure.
 *
 * [lines] are "word weight" in alphabetical order, made by tools/word_odds.py.
 */
class WordOdds(lines: List<String>) {
    private val words = Array(lines.size) { lines[it].substringBefore(' ') }
    private val sums = DoubleArray(lines.size + 1).also { for (i in lines.indices) it[i + 1] = it[i] + lines[i].substringAfter(' ').toDouble() }

    /** Powers of two above or below even odds. [word] is empty for a new word; it starts with [UNKNOWN] if its beginning isn't known. */
    fun after(word: String, next: Char): Float {
        val begun = word.lowercase(); val c = next.lowercaseChar()
        val letters = LetterOdds.after(begun.lastOrNull() ?: ' ', c)
        val all = weight(begun)
        val share = (weight(begun + c) + LEAN * 2f.pow(letters) / 26) / (all + LEAN)
        return log2(share * 26).toFloat()
    }

    private fun weight(begin: String) = sums[firstFrom(begin + '\uffff')] - sums[firstFrom(begin)]

    private fun firstFrom(s: String): Int = words.binarySearch(s).let { if (it < 0) -it - 1 else it }

    companion object {
        const val UNKNOWN = '?'
        private const val LEAN = 2000.0 // a word used once in a thousand or so counts as much as the letters do
    }
}
