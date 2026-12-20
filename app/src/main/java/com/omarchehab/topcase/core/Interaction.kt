package com.omarchehab.topcase.core

import kotlin.math.abs

/** What the touch in progress amounts to, for showing it on the pad. */
enum class Interaction { MOVE, CLICK, RIGHT_CLICK, SCROLL, DRAG }

/** Names the current touch from the same frames the trackpad acts on, so the two always agree. */
class InteractionTracker(private val slopPx: Float = GestureConfig().tapSlopPx) {
    private val gestures = GestureRecognizer()
    private var scrolled = 0f

    var current = Interaction.MOVE
        private set

    /** Whether this touch moved the pointer, with a held thing or without, and did nothing else since. */
    var movedPointer = false
        private set

    var reader by gestures::reader
    var dragReachPx by gestures::dragReachPx

    /** Something is held, whichever finger lifts. */
    val holding by gestures::dragging

    /** The finger at rest has picked something up. */
    fun onRest() { if (gestures.onRest().isNotEmpty()) { current = Interaction.DRAG; movedPointer = true } }

    fun onFrame(frame: PadFrame): Interaction {
        // Not on UP: the frame that ends a touch also says what it was.
        if (frame.phase == PadPhase.DOWN && frame.pointerCount == 1) { current = Interaction.MOVE; scrolled = 0f; movedPointer = false }
        for (a in gestures.onFrame(frame)) when (a) {
            is GestureAction.Move -> { current = Interaction.MOVE; movedPointer = true }
            GestureAction.LeftClick -> current = Interaction.CLICK
            GestureAction.RightClick -> { current = Interaction.RIGHT_CLICK; movedPointer = false }
            is GestureAction.Scroll -> {
                // Two resting fingers jitter; that may still become a right click.
                scrolled += abs(a.dx) + abs(a.dy)
                if (scrolled > slopPx) { current = Interaction.SCROLL; movedPointer = false }
            }
            GestureAction.ScrollEnd, GestureAction.Catch -> {}
            is GestureAction.Spread -> movedPointer = false
            is GestureAction.Flick -> current = Interaction.SCROLL
            GestureAction.DragStart, is GestureAction.DragMove, GestureAction.DragEnd -> { current = Interaction.DRAG; movedPointer = true }
        }
        return current
    }
}
