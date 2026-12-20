package com.omarchehab.topcase.core

import kotlin.math.roundToInt

/**
 * Something held on the monitor. It is one touch made of pieces, and while it is held there is always one under way: when
 * that is done, the next goes to where the pointer is by then. The shell sends [Held.piece] whenever it is a new one.
 */
sealed interface Drag {
    data class Piece(val from: Point, val to: Point, val lift: Boolean)

    sealed interface Event {
        data class Grab(val at: Point) : Event
        data class To(val p: Point) : Event
        data class Drop(val at: Point) : Event
        /** The piece under way is over. */
        data object Done : Event
        /** Android ended it, for another touch. */
        data object Taken : Event
    }

    data object Off : Drag

    /** The next movement takes hold [at] this spot. Let go of before that, it [taps], unless Android had taken it away. */
    data class Ready(val at: Point, val taps: Boolean) : Drag

    data class Held(val piece: Piece, val to: Point, val drops: Boolean = false) : Drag

    fun on(e: Event): Drag = when (e) {
        is Event.Grab -> Ready(e.at, taps = true)
        is Event.To -> when (this) {
            is Held -> if (drops) this else copy(to = e.p)
            // A stroke has to go somewhere.
            is Ready -> Held(Piece(at, Point(at.x + 1, at.y + 1), lift = false), e.p)
            Off -> this
        }
        is Event.Drop -> if (this !is Held) Off else if (drops) this else copy(to = e.at, drops = true)
        Event.Done -> if (this !is Held) this else if (piece.lift) Off else copy(piece = Piece(piece.to, next(), drops))
        Event.Taken -> if (this !is Held) this else if (drops) Off else Ready(piece.to, taps = false)
    }

    private companion object {
        /** In whole px: while the finger crept along by fractions of one, a divider kept jumping back to where the drag began. */
        fun Held.next() = Point(to.x.roundToInt().toFloat(), to.y.roundToInt().toFloat()).let { if (it == piece.to) Point(it.x + 1, it.y) else it }
    }
}
