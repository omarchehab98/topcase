package com.omarchehab.topcase.core

/**
 * Who has input focus. Once the [monitor] has it, Topcase's window stops accepting it, so touching the phone doesn't take
 * it back, except for as long as something here [needs] it. Then it goes back by itself.
 */
data class Focus(val monitor: Boolean = false, val needs: Set<Need> = emptySet()) {
    enum class Need {
        /** The trackpad is covered: only a window that can have focus gets a "back". */
        BACK,
        /** A finger is at work on a search or on the draft: Android's handles and toolbar need it. */
        SEARCH, DRAFT,
        /** Until it has arrived once: to see what was copied, or after Topcase or the notification shade was elsewhere. */
        ONCE,
    }

    sealed interface Event {
        /** The monitor got it, by a click there. */
        data object Taken : Event
        /** There is no monitor any more, or no service. */
        data object Gone : Event
        data class Needed(val by: Need) : Event
        data class Done(val by: Need) : Event
    }

    fun on(event: Event): Focus = when (event) {
        Event.Taken -> Focus(true, needs intersect setOf(Need.BACK)) // the rest ended with the click
        Event.Gone -> copy(monitor = false)
        is Event.Needed -> copy(needs = needs + event.by)
        is Event.Done -> copy(needs = needs - event.by)
    }

    /** Topcase's window doesn't accept it. */
    val yields get() = monitor && needs.isEmpty()
}
