package com.omarchehab.topcase.core

/** A field's text and selection. [start] == [end] is a plain caret. Edits return the new state. */
class TextEdit(val text: String = "", selA: Int = text.length, selB: Int = selA) {
    val start = minOf(selA, selB).coerceIn(0, text.length)
    val end = maxOf(selA, selB).coerceIn(0, text.length)

    /** Insert [s] at the caret, replacing any selection. */
    fun insert(s: CharSequence) = TextEdit(text.replaceRange(start, end, s), start + s.length)

    /** To the next character, or to that end of the selection. */
    fun step(right: Boolean) = TextEdit(text, when {
        start != end -> if (right) end else start
        right -> if (end == text.length) end else text.offsetByCodePoints(end, 1)
        else -> if (start == 0) 0 else text.offsetByCodePoints(start, -1)
    })

    /** Delete the selection, or the character (a whole emoji, not half of one) before the caret. */
    fun backspace(): TextEdit {
        if (start != end) return insert("")
        if (start == 0) return this
        val from = text.offsetByCodePoints(start, -1)
        return TextEdit(text.removeRange(from, start), from)
    }
}
