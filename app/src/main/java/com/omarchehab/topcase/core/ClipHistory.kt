package com.omarchehab.topcase.core

/** Recently copied text, newest first. In memory only, so nothing copied is written to storage. */
class ClipHistory(private val max: Int = 20) {
    private val clips = ArrayDeque<String>()

    val items: List<String> get() = clips.toList()

    fun add(text: String) {
        if (text.isBlank()) return
        clips.remove(text)
        clips.addFirst(text)
        while (clips.size > max) clips.removeLast()
    }

    fun remove(text: String) { clips.remove(text) }
}
