package com.omarchehab.topcase.core

/** The symbol Gboard types when a letter is held. */
object LongPressSymbols {
    private val map = mapOf(
        'q' to '%', 'w' to '\\', 'e' to '|', 'r' to '=', 't' to '[',
        'y' to ']', 'u' to '<', 'i' to '>', 'o' to '{', 'p' to '}',
        'a' to '@', 's' to '#', 'd' to '$', 'f' to '_', 'g' to '&',
        'h' to '-', 'j' to '+', 'k' to '(', 'l' to ')',
        'z' to '*', 'x' to '"', 'c' to '\'', 'v' to ':', 'b' to ';', 'n' to '!', 'm' to '?',
    )

    fun of(c: Char): Char? = map[c]
}
