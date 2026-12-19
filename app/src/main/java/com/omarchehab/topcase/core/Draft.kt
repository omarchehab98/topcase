package com.omarchehab.topcase.core

/**
 * Text on the phone that has no field to go to yet, typed or spoken. The next field clicked on the monitor gets
 * it. Kept in memory only.
 */
class Draft {
    var edit = TextEdit()
        private set
    private var span: DictationSpan? = null

    /** Touched or written to last, so the keys are its own and not the monitor's. */
    var inUse = false

    val text: String get() = edit.text
    val isEmpty: Boolean get() = text.isEmpty()

    /** Edited or selected in by hand. */
    fun change(next: TextEdit) {
        edit = next
        span = null
        if (isEmpty) inUse = false
    }

    /** Write the recognizer's guess for the current utterance at the caret, replacing its previous guess. */
    fun say(words: String, final: Boolean) {
        if (words.isNotBlank()) {
            val s = span ?: edit.insert("").let { DictationSpan(it.text, it.start) }.also { span = it }
            edit = s.render(words).let { TextEdit(it.text, it.caret) }
            inUse = true
        }
        if (final) endUtterance()
    }

    /** Keep what's there; the next words start a new utterance. */
    fun endUtterance() { span = null }

    fun clear() = change(TextEdit())

    /** The whole text, set apart by a space from words it would otherwise run into. */
    fun between(before: CharSequence, after: CharSequence) =
        if (isEmpty) "" else DictationSpan.lead(before, text) + text + DictationSpan.trail(text, after)
}
