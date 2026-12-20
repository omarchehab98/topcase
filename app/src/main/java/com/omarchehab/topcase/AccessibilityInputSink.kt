package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.util.Log
import com.omarchehab.topcase.core.InputSink
import com.omarchehab.topcase.core.ScrollTouch
import kotlin.math.roundToInt

/**
 * Drives the monitor: pointer movement repositions the drawn [PointerOverlay];
 * tap/right-click/drag/scroll become dispatched touch gestures.
 *
 * Two gestures need care, and both use the same idea: keep exactly **one** gesture in flight at a
 * time and, when it completes, dispatch the next toward wherever the finger is now.
 *  - **Scroll**: also a continued gesture, so the content follows the fingers (see [ScrollTouch]).
 *  - **Drag**: a *continued* gesture — the touch goes down and stays down, each segment continuing
 *    the last toward the current finger position, until release. Dispatching the whole drag as one
 *    stroke on release instead made the dragged item lurch at the end (the "delayed drag").
 *
 * Everything here runs on the main thread — pad frames and gesture callbacks both arrive there — so
 * no synchronization is needed.
 */
class AccessibilityInputSink(
    private val service: AccessibilityService,
    private val overlay: PointerOverlay,
    /** Android ended a drag under way; the next movement takes hold again where it was let go. */
    private val onDragCancelled: () -> Unit = {},
) : InputSink {

    private var boundsW = Float.MAX_VALUE
    private var boundsH = Float.MAX_VALUE

    private var pressing = false
    private var lost = false // Android took the held touch away
    private var startX = 0f
    private var startY = 0f

    // Live drag state.
    private var dragging = false
    private var era = 0                // a piece from before the monitor went says nothing about the next one
    private var dragInFlight = false
    private var dragEnd = false        // release requested; the next segment lifts the touch
    private var closing = false        // a willContinue=false (lifting) segment has been dispatched
    private var dragDisplayId = INVALID
    private var dragStroke: StrokeDescription? = null
    private var dragLastX = 0f         // where the current stroke ends (start of the next)
    private var dragLastY = 0f
    private var dragToX = 0f           // latest finger position to continue toward
    private var dragToY = 0f

    // Scroll state.
    private val scroll = ScrollTouch()
    private var scrollInFlight = false
    private var scrollX = 0f
    private var scrollDisplayId = INVALID
    private var scrollStroke: StrokeDescription? = null // the touch held down on the monitor
    private var scrollStrokeX = 0f

    fun setDisplayBounds(width: Float, height: Float, density: Float) {
        boundsW = width
        boundsH = height
        scroll.height = height
        scroll.tapSlop = 10 * density // Android's is 8dp
    }

    override fun movePointer(displayId: Int, x: Float, y: Float) {
        overlay.moveTo(x, y)
        // While a primary press is held, pointer movement means a drag (the pipeline only calls
        // movePointer during a press for DragMove) — so start the drag on the first move, then follow.
        if (pressing) {
            if (!dragging) beginDrag(dragDisplayId, startX, startY)
            dragToX = x; dragToY = y
            if (!dragInFlight) advanceDrag()
        }
    }

    override fun button(displayId: Int, x: Float, y: Float, primary: Boolean, down: Boolean) {
        overlay.moveTo(x, y)
        if (primary) {
            if (down) {
                pressing = true; lost = false; startX = x; startY = y; dragDisplayId = displayId
            } else {
                pressing = false
                if (dragging) {
                    dragToX = x; dragToY = y; dragEnd = true
                    if (!dragInFlight) advanceDrag()
                } else if (!lost) {
                    dispatchStroke(displayId, x, y, x, y, TAP_MS) // press with no movement = a click
                }
            }
        } else if (!down) {
            dispatchStroke(displayId, x, y, x, y, LONG_PRESS_MS) // right-click = long-press
        }
    }

    // ---- live drag (continued gesture strokes) ----

    private fun beginDrag(displayId: Int, x: Float, y: Float) {
        dragging = true; dragEnd = false; closing = false
        dragLastX = x; dragLastY = y; dragToX = x; dragToY = y
        // The initial stroke presses down and must be non-degenerate; it stays down (willContinue).
        val path = Path().apply { moveTo(clampX(x), clampY(y)); lineTo(clampX(x) + 1f, clampY(y) + 1f) }
        dragLastX = clampX(x) + 1f; dragLastY = clampY(y) + 1f
        dispatchDrag(displayId, StrokeDescription(path, 0L, DRAG_SEG_MS, true))
    }

    private fun advanceDrag() {
        val prev = dragStroke ?: return
        val willContinue = !dragEnd
        if (!willContinue) closing = true
        // In whole px: while the finger crept along by fractions of one, a divider kept jumping back to where the
        // drag began. Holding still never did that.
        val endX = clampX(dragToX.roundToInt().toFloat()); val endY = clampY(dragToY.roundToInt().toFloat())
        // A continuation must start exactly where the previous stroke ended. If the finger hasn't
        // moved, nudge the endpoint by 1px so the path is non-degenerate, and remember that endpoint.
        val degenerate = endX == dragLastX && endY == dragLastY
        val tx = if (degenerate) endX + 1f else endX
        val ty = if (degenerate) endY else endY
        val path = Path().apply { moveTo(dragLastX, dragLastY); lineTo(tx, ty) }
        val stroke = prev.continueStroke(path, 0L, DRAG_SEG_MS, willContinue)
        dragLastX = tx; dragLastY = ty
        dispatchDrag(dragDisplayId, stroke)
    }

    private fun dispatchDrag(displayId: Int, stroke: StrokeDescription) {
        dragStroke = stroke
        val gesture = GestureDescription.Builder().addStroke(stroke).setDisplayId(displayId).build()
        dragInFlight = true
        val mine = era
        val started = try {
            service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { if (mine == era) { dragInFlight = false; onDragSegmentDone() } }
                override fun onCancelled(d: GestureDescription?) {
                    if (mine != era) return
                    dragInFlight = false; endDragState(); lost = true; startX = dragLastX; startY = dragLastY; onDragCancelled()
                }
            }, null)
        } catch (t: Throwable) {
            Log.e(TAG, "drag gesture failed", t); false
        }
        if (!started) { dragInFlight = false; endDragState() }
    }

    private fun onDragSegmentDone() {
        if (!dragging) return
        when {
            closing -> endDragState()          // the lifting segment finished — drag is over
            dragEnd -> advanceDrag()           // release requested — dispatch the lifting segment
            else -> advanceDrag()              // follow the finger, or hold in place to stay down
        }
    }

    /** The monitor is gone, and with it whatever was held down there. */
    fun reset() {
        era++
        pressing = false; lost = false; dragInFlight = false
        endDragState()
        dropScroll()
    }

    private fun endDragState() {
        dragging = false; dragEnd = false; closing = false; dragStroke = null
    }

    // ---- two-finger scroll (one held touch, planned by ScrollTouch) ----

    override fun scroll(displayId: Int, x: Float, y: Float, hScroll: Float, vScroll: Float) {
        scrollDisplayId = displayId; scrollX = x
        scroll.move(y, vScroll)
        pumpScroll()
    }

    override fun catchScroll(displayId: Int, x: Float, y: Float) {
        scrollDisplayId = displayId; scrollX = x
        scroll.catch(y)
        pumpScroll()
    }

    override fun scrollEnd() {
        scroll.end()
        pumpScroll()
    }

    override fun flick(displayId: Int, x: Float, y: Float, speed: Float) {
        scrollDisplayId = displayId; scrollX = x
        scroll.flick(y, speed)
        pumpScroll()
    }

    /** Sends the next piece of the scroll, if the last one is done. Each piece's completion calls this again. */
    private fun pumpScroll() {
        if (scrollInFlight) return
        val piece = scroll.next() ?: return
        val held = scrollStroke
        val fromX = if (held == null) clampX(scrollX) else scrollStrokeX
        // A stroke has to go somewhere; a sideways px doesn't scroll anything.
        val toX = if (piece.toY != piece.fromY) fromX else if (fromX > clampX(scrollX)) fromX - 1f else fromX + 1f
        val path = Path().apply { moveTo(fromX, piece.fromY); lineTo(toX, piece.toY) }
        val stroke = held?.continueStroke(path, 0L, piece.durationMs, !piece.lift)
            ?: StrokeDescription(path, 0L, piece.durationMs, !piece.lift)
        scrollStroke = if (piece.lift) null else stroke
        scrollStrokeX = toX
        scrollInFlight = true
        val started = dispatch(scrollDisplayId, stroke, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { scrollInFlight = false; pumpScroll() }
            override fun onCancelled(d: GestureDescription?) = dropScroll()
        })
        if (!started) dropScroll()
    }

    private fun dropScroll() {
        scrollInFlight = false; scrollStroke = null
        scroll.cancelled()
    }

    /** A swipe down from the top edge, where the same drag by hand opens the notifications. */
    fun pullDown(displayId: Int) {
        val x = boundsW * NOTIFICATIONS_X
        val path = Path().apply { moveTo(x, 1f); lineTo(x, boundsH * 0.6f) }
        dispatch(displayId, StrokeDescription(path, 0L, PULL_MS), null)
    }

    /** One drag by itself, e.g. of a title bar. [done] gets whether it ran to its end. */
    fun drag(displayId: Int, fromX: Float, fromY: Float, toX: Float, toY: Float, bend: Float, ms: Long, done: (Boolean) -> Unit) {
        val path = Path().apply { moveTo(clampX(fromX), clampY(fromY)); if (bend > 0) lineTo(clampX(fromX), clampY(fromY + bend)); lineTo(clampX(toX), clampY(toY + bend)) }
        val started = dispatch(displayId, StrokeDescription(path, 0L, ms), object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) = done(true)
            override fun onCancelled(d: GestureDescription?) = done(false)
        })
        if (!started) done(false)
    }

    private fun dispatch(displayId: Int, stroke: StrokeDescription, done: AccessibilityService.GestureResultCallback?) = try {
        service.dispatchGesture(GestureDescription.Builder().addStroke(stroke).setDisplayId(displayId).build(), done, null)
    } catch (t: Throwable) {
        Log.e(TAG, "gesture failed", t); false
    }

    // ---- one-shot strokes (tap / right-click) ----

    private fun dispatchStroke(displayId: Int, x1: Float, y1: Float, x2: Float, y2: Float, durMs: Long) {
        val path = Path().apply {
            moveTo(clampX(x1), clampY(y1))
            lineTo(clampX(x2 + 1f), clampY(y2 + 1f)) // +1 so a tap is a non-degenerate stroke
        }
        val gesture = GestureDescription.Builder()
            .addStroke(StrokeDescription(path, 0, durMs))
            .setDisplayId(displayId)
            .build()
        try {
            service.dispatchGesture(gesture, null, null)
        } catch (t: Throwable) {
            Log.e(TAG, "dispatchGesture failed", t)
        }
    }

    private fun clampX(v: Float) = v.coerceIn(1f, boundsW - 1f)
    private fun clampY(v: Float) = v.coerceIn(1f, boundsH - 1f)

    companion object {
        private const val TAG = "TopcaseSink"
        private const val INVALID = -1
        private const val TAP_MS = 40L
        const val LONG_PRESS_MS = 700L
        private const val DRAG_SEG_MS = 45L   // per continued-drag segment; short = closely follows the finger
        private const val NOTIFICATIONS_X = 0.125f // left part of the status bar; the right part may be quick settings
        private const val PULL_MS = 350L
    }
}
