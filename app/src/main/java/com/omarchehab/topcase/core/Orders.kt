package com.omarchehab.topcase.core

/** What the Dock asked of the windows and is still to be done, in that order. The shell does the first, and says when it has. */
data class Orders(
    val todo: List<Order> = emptyList(),
    /** Opened last: the next window button is for it, until the hand went on to something else. */
    val opened: String? = null,
) {
    sealed interface Order {
        data class Open(val id: String) : Order
        data class Put(val place: Place, val presses: Int = 1) : Order
    }

    sealed interface Event {
        data class Open(val id: String) : Event
        data class Press(val place: Place) : Event
        /** The first order, to open this [app], is done. */
        data class Opened(val app: String) : Event
        /** The first order is done, or can't be. */
        data object Done : Event
        data class Quit(val app: String) : Event
        /** A finger on the trackpad: it is about what is there now. */
        data object Touched : Event
    }

    fun on(event: Event): Orders = when (event) {
        is Event.Open -> copy(todo = todo + Order.Open(event.id))
        is Event.Press -> (todo.lastOrNull() as? Order.Put).let { last ->
            if (last == null) copy(todo = todo + Order.Put(event.place))
            else copy(todo = todo.dropLast(1) + Order.Put(event.place, if (last.place == event.place) last.presses + 1 else 1))
        }
        is Event.Opened -> Orders(todo.drop(1), event.app)
        Event.Done -> Orders(todo.drop(1))
        is Event.Quit -> if (opened == event.app) copy(opened = null) else this
        Event.Touched -> if (todo.isEmpty()) copy(opened = null) else this
    }
}
