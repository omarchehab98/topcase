package com.omarchehab.topcase.core

/**
 * What Enter does in a field. Sending can't be taken back and a new line can, so whatever is in doubt is the plain key,
 * which an app or a page can also use to take what it suggests.
 */
enum class EnterKey {
    /** A real key press. */
    KEY,
    /** The app's own Send button, or else what the field says it does, such as go or search. */
    SUBMIT;

    companion object {
        fun of(text: String, caret: Int, inWebPage: Boolean) =
            if (inWebPage || text.isBlank() || isNaming(text.take(caret.coerceAtLeast(0)))) KEY else SUBMIT

        /** Someone is being mentioned, so a list of names may be open. */
        private fun isNaming(before: String) = before.takeLastWhile { !it.isWhitespace() }.let { it.length > 1 && it[0] == '@' }
    }
}
