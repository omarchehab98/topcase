package com.omarchehab.topcase.core

/** What dictation is doing: one value, changed only by [on]. */
sealed interface Listening {
    data object Off : Listening
    data object On : Listening
    /** Told to stop, with the last words on their way. Then it goes on [again], or not. [key] was pressed meanwhile and comes after them. */
    data class Ending(val again: Boolean = false, val key: Key.Press? = null) : Listening

    sealed interface Event {
        data object Start : Event
        data object Stop : Event
        data class Press(val key: Key.Press) : Event
        /** Something else is done already, so a key that waits waits no longer. */
        data object Hurry : Event
        /** The last words are in, or took too long. */
        data object Done : Event
        data object Cancel : Event
    }

    /** What the button shows, and whether the microphone is kept. */
    val hears get() = this == On || this is Ending && again

    fun on(event: Event): Listening = when (this) {
        Off -> if (event == Event.Start) On else Off
        On -> when (event) {
            Event.Stop -> Ending()
            is Event.Press -> Ending(again = true, key = event.key)
            Event.Cancel -> Off
            Event.Start, Event.Hurry, Event.Done -> On
        }
        is Ending -> when (event) {
            Event.Start -> copy(again = true)
            Event.Stop -> copy(again = false)
            is Event.Press -> copy(key = event.key)
            Event.Hurry -> if (key != null) on(Event.Done) else this
            Event.Done -> if (again) On else Off
            Event.Cancel -> Off
        }
    }
}
