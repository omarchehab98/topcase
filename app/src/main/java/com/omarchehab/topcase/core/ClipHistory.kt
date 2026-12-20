package com.omarchehab.topcase.core

/**
 * Recently copied text, newest first. In memory only, so nothing copied is written to storage. The oldest go when
 * there are more than [max], or more than [maxBytes] together. A text larger than that on its own isn't kept.
 */
class ClipHistory(private val max: Int = 20, private val maxBytes: Long = 20_000_000) {
    private val clips = ArrayDeque<String>()

    val items: List<String> get() = clips.toList()

    /** Those with every word of [query] somewhere in them, newest first. */
    fun find(query: String): List<String> {
        val words = query.split(' ').filter { it.isNotEmpty() }
        return clips.filter { c -> words.all { c.contains(it, ignoreCase = true) } }
    }

    /** Runs when [items] are no longer what they were. */
    var onChanged: () -> Unit = {}

    fun add(text: String) {
        if (text.isBlank() || text == clips.firstOrNull() || bytes(text) > maxBytes) return
        clips.remove(text)
        clips.addFirst(text)
        while (clips.size > max || clips.sumOf(::bytes) > maxBytes) clips.removeLast()
        onChanged()
    }

    /** In UTF-8, counted without making a copy of something large. */
    private fun bytes(text: String) = text.sumOf { c -> if (c < '\u0080') 1L else if (c < '\u0800' || c.isSurrogate()) 2L else 3L }

    fun remove(text: String) { if (clips.remove(text)) onChanged() }
}
