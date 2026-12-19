package com.omarchehab.topcase.core

/**
 * One spoken utterance being written into a field. The recognizer keeps revising its guess, so each
 * [render] replaces the previous guess instead of appending to it. [text] and [caret] describe the
 * field as it was when the utterance began.
 */
class DictationSpan(text: String, caret: Int) {
    data class Rendered(val text: String, val caret: Int)

    private val before = text.substring(0, caret.coerceIn(0, text.length))
    private val after = text.substring(before.length)

    fun render(words: String): Rendered {
        val w = words.trim()
        if (w.isEmpty()) return Rendered(before + after, before.length)
        val lead = if (before.isNotEmpty() && !before.last().isWhitespace() &&
            before.last() !in OPENERS && w.first() !in CLOSERS) " " else ""
        val trail = if (after.isNotEmpty() && after.first().isLetterOrDigit()) " " else ""
        val head = before + lead + w
        return Rendered(head + trail + after, head.length)
    }

    private companion object {
        const val OPENERS = "([{\"'/@#"
        const val CLOSERS = ".,!?;:)]}"
    }
}
