package com.omarchehab.topcase.core

/** Words dictated while no text field was focused, held until there is one to put them in. */
class DictationBuffer {
    var text = ""
        private set
    private var span: DictationSpan? = null

    val isEmpty: Boolean get() = text.isBlank()

    /** Add the recognizer's guess for the current utterance, replacing its previous guess. */
    fun add(words: String, final: Boolean) {
        if (words.isNotBlank()) {
            val s = span ?: DictationSpan(text, text.length).also { span = it }
            text = s.render(words).text
        }
        if (final) endUtterance()
    }

    /** Keep what's there; the next words start a new utterance. */
    fun endUtterance() { span = null }

    fun clear() { text = ""; span = null }
}
