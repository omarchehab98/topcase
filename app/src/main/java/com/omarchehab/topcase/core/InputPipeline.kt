package com.omarchehab.topcase.core

/**
 * Translates [GestureAction]s into [InputSink] calls, tracking the pointer via [PointerController]
 * and gating everything through [PauseController]. While paused, [dispatch] is a no-op.
 */
class InputPipeline(
    private val sink: InputSink,
    private val pointer: PointerController,
    private val pause: PauseController,
) {
    private val booster = FlickBooster()
    private val curve = PointerCurve()
    private var coastsUntil = 0L
    private var caught = false // the two fingers now on the pad stopped a coasting scroll

    /** Called on each click that reaches the monitor, so it can be felt. */
    var onClick: (primary: Boolean) -> Unit = {}

    /** Of the monitor, to tell how long a flick coasts there. */
    var density = 1f

    fun dispatch(displayId: Int, action: GestureAction, timeMs: Long) {
        if (pause.isPaused) return
        when (action) {
            is GestureAction.Move -> {
                val p = move(displayId, action.dx, action.dy, timeMs)
                sink.movePointer(displayId, p.x, p.y)
            }
            GestureAction.LeftClick -> click(displayId, primary = true)
            GestureAction.RightClick -> {
                sink.scrollEnd() // two fingers may have jittered
                if (!caught) click(displayId, primary = false)
            }
            GestureAction.TwoFingers -> {
                caught = timeMs < coastsUntil
                coastsUntil = 0L
                val p = pointer.positionFor(displayId)
                if (caught) sink.catchScroll(displayId, p.x, p.y)
            }
            is GestureAction.Scroll -> {
                val p = pointer.positionFor(displayId)
                sink.scroll(displayId, p.x, p.y, action.dx * SCROLL_GAIN, action.dy * SCROLL_GAIN)
            }
            GestureAction.ScrollEnd -> sink.scrollEnd()
            is GestureAction.Flick -> {
                val p = pointer.positionFor(displayId)
                val speed = booster.boost(action.vy, action.travel, action.timeMs)
                coastsUntil = timeMs + coastMs(speed, density)
                sink.flick(displayId, p.x, p.y, speed)
            }
            GestureAction.DragStart -> {
                val p = pointer.positionFor(displayId)
                sink.button(displayId, p.x, p.y, primary = true, down = true)
            }
            is GestureAction.DragMove -> {
                val p = move(displayId, action.dx, action.dy, timeMs)
                sink.movePointer(displayId, p.x, p.y)
            }
            GestureAction.DragEnd -> {
                val p = pointer.positionFor(displayId)
                sink.button(displayId, p.x, p.y, primary = true, down = false)
            }
        }
    }

    private fun move(displayId: Int, dx: Float, dy: Float, timeMs: Long): Point {
        val gain = curve.gain(dx, dy, timeMs)
        return pointer.move(displayId, dx * gain, dy * gain)
    }

    private fun click(displayId: Int, primary: Boolean) {
        val p = pointer.positionFor(displayId)
        sink.button(displayId, p.x, p.y, primary, down = true)
        sink.button(displayId, p.x, p.y, primary, down = false)
        onClick(primary)
    }

    private companion object {
        /** Slightly less than the fingers travel: the pad is denser than the monitor. */
        const val SCROLL_GAIN = 0.85f
    }
}
