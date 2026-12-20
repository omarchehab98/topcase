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
        private set

    /** Looks left for the field that a click may be about to focus. */
    private var tries = 0
    val onItsWay get() = tries > 0

    /** Something is about to be typed into it. On its way, that goes along. */
    fun use() { inUse = true }

    fun leave() { inUse = false }

    /** A click may have chosen a field for it. Returns whether there is anything to send. */
    fun send(): Boolean { tries = if (isEmpty) 0 else TRIES; return onItsWay }

    fun stay() { tries = 0 }

    /** One look for a field. Returns whether it was the last. */
    fun look(): Boolean { if (tries > 0) tries--; return tries == 0 }

    val text: String get() = edit.text
    val isEmpty: Boolean get() = text.isEmpty()

    /** Edited or selected in by hand. */
    fun change(next: TextEdit) {
        edit = next
        span = null
        if (isEmpty) { leave(); stay() }
    }

    /** Write the recognizer's guess for the current utterance at the caret, replacing its previous guess. */
    fun say(words: String, final: Boolean) {
        if (words.isNotBlank()) {
            val s = span ?: edit.insert("").let { DictationSpan(it.text, it.start) }.also { span = it }
            edit = s.render(words).let { TextEdit(it.text, it.caret) }
            if (!onItsWay) use() // the last words after a click go along, and the keys are no longer its own
        }
        if (final) endUtterance()
    }

    /** Keep what's there; the next words start a new utterance. */
    fun endUtterance() { span = null }

    fun clear() = change(TextEdit())

    /** The whole text, set apart by a space from words it would otherwise run into. */
    fun between(before: CharSequence, after: CharSequence) =
        if (isEmpty) "" else DictationSpan.lead(before, text) + text + DictationSpan.trail(text, after)

    private companion object { const val TRIES = 10 }
}
