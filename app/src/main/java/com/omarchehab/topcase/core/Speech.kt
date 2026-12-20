package com.omarchehab.topcase.core

/**
 * One utterance, told again in full with each guess. Where the person clicks in the middle of it, what they say from
 * then on goes elsewhere: [split] there, and [rest] leaves out the words that came before.
 */
class Utterance {
    private var told = ""
    private var before = 0 // words that went elsewhere

    fun rest(guess: String): String {
        told = guess
        return WORD.findAll(guess).drop(before).firstOrNull()?.let { guess.substring(it.range.first) }.orEmpty()
    }

    fun split() { before = WORD.findAll(told).count() }

    fun end() { told = ""; before = 0 }

    private companion object { val WORD = Regex("\\S+") }
}

/**
 * Whether the microphone is really ours. Android lets two apps record at once and gives one of them silence, and the
 * recognizer says nothing about it. All recordings are listed, without saying whose, so ours is the one that came when we asked.
 */
class MicWatch {
    data class Recording(val id: Int, val silenced: Boolean)

    private var others = emptySet<Int>()
    private var own: Int? = null
    private var began = false // ours is among them

    /** Somebody else is recording. */
    var shared = false
        private set

    /** Ours is about to begin. */
    fun expect(now: List<Recording>) {
        others = now.map { it.id }.toSet() - setOfNotNull(own)
        shared = others.isNotEmpty()
        began = false
    }

    /** Returns whether ours gets nothing but silence. */
    fun isDeaf(now: List<Recording>): Boolean {
        if (!began) now.firstOrNull { it.id !in others && it.id != own }?.let { own = it.id; began = true }
        shared = now.any { it.id != own }
        return now.any { it.id == own && it.silenced }
    }
}
