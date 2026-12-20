package com.omarchehab.topcase.core

/** Recently copied text, newest first. In memory only, so nothing copied is written to storage. */
class ClipHistory(private val max: Int = 20) {
    private val clips = ArrayDeque<String>()

    val items: List<String> get() = clips.toList()

    /** Runs when [items] are no longer what they were. */
    var onChanged: () -> Unit = {}

    fun add(text: String) {
        if (text.isBlank() || text == clips.firstOrNull()) return
        clips.remove(text)
        clips.addFirst(text)
        while (clips.size > max) clips.removeLast()
        onChanged()
    }

    fun remove(text: String) { if (clips.remove(text)) onChanged() }
}
