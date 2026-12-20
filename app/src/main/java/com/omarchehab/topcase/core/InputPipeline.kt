package com.omarchehab.topcase.core

/**
 * Translates [GestureAction]s into [InputSink] calls, tracking the pointer via [PointerController].
 */
class InputPipeline(
    private val sink: InputSink,
    private val pointer: PointerController,
) {
    private val booster = FlickBooster()
    private val curve = PointerCurve()
    private var coastsUntil = 0L
    private var scrollsAt: Point? = null

    /** The fingers now on the pad stopped a coasting scroll, so a tap with them is no click. */
    var caught = false
        private set

    /** Where on the monitor to scroll, for a pointer at this point. */
    var scrollFrom: (pointer: Point) -> Point = { it }

    /** Called on each click that reaches the monitor, so it can be felt. */
    var onClick: (primary: Boolean) -> Unit = {}

    /** Called as something is picked up there, which is felt too. */
    var onDrag: () -> Unit = {}

    /** Of the monitor, to tell how long a flick coasts there. */
    var density = 1f

    /** Nothing coasts any more, so the next tap is a click. */
    fun settled() { coastsUntil = 0L }

    fun dispatch(displayId: Int, action: GestureAction, timeMs: Long) {
        when (action) {
            is GestureAction.Move -> {
                val p = move(displayId, action.dx, action.dy, timeMs)
                sink.movePointer(displayId, p.x, p.y)
            }
            GestureAction.LeftClick -> {
                if (caught) sink.scrollEnd() else click(displayId, primary = true)
                caught = false
            }
            GestureAction.RightClick -> {
                sink.scrollEnd() // two fingers may have jittered
                if (!caught) click(displayId, primary = false)
                caught = false
            }
            GestureAction.Catch -> {
                caught = timeMs < coastsUntil
                coastsUntil = 0L
                val p = scrollFrom(pointer.positionFor(displayId)).also { scrollsAt = it }
                if (caught) sink.catchScroll(displayId, p.x, p.y)
            }
            is GestureAction.Scroll -> {
                val p = scrollsAt ?: pointer.positionFor(displayId)
                sink.scroll(displayId, p.x, p.y, action.dx * SCROLL_GAIN, action.dy * SCROLL_GAIN)
            }
            GestureAction.ScrollEnd -> { sink.scrollEnd(); caught = false }
            is GestureAction.Flick -> {
                caught = false
                val p = scrollsAt ?: pointer.positionFor(displayId)
                val speed = booster.boost(action.vy, action.travel, action.timeMs)
                coastsUntil = timeMs + coastMs(speed, density)
                sink.flick(displayId, p.x, p.y, speed)
            }
            GestureAction.DragStart -> {
                settled()
                val p = pointer.positionFor(displayId)
                sink.button(displayId, p.x, p.y, primary = true, down = true)
                onDrag()
            }
            is GestureAction.DragMove -> {
                val p = move(displayId, action.dx, action.dy, timeMs)
                sink.movePointer(displayId, p.x, p.y)
            }
            is GestureAction.Spread -> Unit // not for an app
            GestureAction.DragEnd -> {
                val p = pointer.positionFor(displayId)
                sink.button(displayId, p.x, p.y, primary = true, down = false)
            }
        }
    }

    private fun move(displayId: Int, dx: Float, dy: Float, timeMs: Long): Point {
        scrollsAt = null
        val gain = curve.gain(dx, dy, timeMs)
        return pointer.move(displayId, dx * gain, dy * gain)
    }

    private fun click(displayId: Int, primary: Boolean) {
        settled() // a touch stops the page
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
