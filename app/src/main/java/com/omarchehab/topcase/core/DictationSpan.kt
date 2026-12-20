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
        val head = before + lead(before, w) + w
        return Rendered(head + trail(w, after) + after, head.length)
    }

    companion object {
        private const val OPENERS = "([{\"'/@#"
        private const val CLOSERS = ".,!?;:)]}"

        /** The space [words] need after [before]. */
        fun lead(before: CharSequence, words: CharSequence) =
            if (before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in OPENERS &&
                words.first() !in CLOSERS && !words.first().isWhitespace()) " " else ""

        /** The space [words] need before [after]. */
        fun trail(words: CharSequence, after: CharSequence) =
            if (after.isNotEmpty() && after.first().isLetterOrDigit() && !words.last().isWhitespace()) " " else ""
    }
}

/** Turns one guess into the next where it stands, right before the caret: so many characters off its end, then [insert]. */
data class Revision(val delete: Int, val insert: String) {
    companion object {
        fun of(from: String, to: String): Revision {
            var same = from.commonPrefixWith(to).length
            if (same > 0 && from[same - 1].isHighSurrogate()) same--
            return Revision(from.length - same, to.substring(same))
        }
    }
}
