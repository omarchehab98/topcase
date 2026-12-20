package com.omarchehab.topcase.core

/** What becomes of the words being said. An utterance stays where its first words went. */
sealed interface Saying {
    /** The next words choose their place. */
    data object Ready : Saying

    /** Not now: a click is settling, or the person types. */
    data class Waits(val untilMs: Long, val heard: List<Heard> = emptyList()) : Saying {
        /** A later guess takes the place of the one before. */
        fun hear(words: String, final: Boolean) = when {
            words.isBlank() && !final -> this
            words.isNotBlank() && heard.lastOrNull()?.final == false -> copy(heard = heard.dropLast(1) + Heard(words, final))
            else -> copy(heard = heard + Heard(words, final))
        }
    }

    data object InDraft : Saying

    /** The whole text of the field is written back. */
    data class Written(val span: DictationSpan) : Saying

    /** Typed at the caret: [text] so far, in a field that held [was]. [seen]: it did arrive. */
    data class Typed(val text: String, val was: String?, val seen: Boolean = false) : Saying

    data class Heard(val words: String, val final: Boolean)

    /** Ends the utterance under way. What was heard and not written still waits, and no shorter than it did. */
    fun hold(untilMs: Long) = (this as? Waits)?.let { it.copy(untilMs = maxOf(untilMs, it.untilMs)) } ?: Waits(untilMs)
}
