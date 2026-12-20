package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.util.Log
import com.omarchehab.topcase.core.Drag
import com.omarchehab.topcase.core.InputSink
import com.omarchehab.topcase.core.OneTouch
import com.omarchehab.topcase.core.Point
import com.omarchehab.topcase.core.ScrollTouch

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

    /** Whatever touches the monitor does it through [send], so nothing is in doubt about whose touch it is. */
    private val one = OneTouch()
    val busy get() = one.busy

    private var drag: Drag = Drag.Off
    private var dragDisplayId = INVALID
    private var held: StrokeDescription? = null // to be continued
    private var afterDrop: (() -> Unit)? = null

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
        drag(Drag.Event.To(clamp(x, y)))
    }

    override fun click(displayId: Int, x: Float, y: Float, primary: Boolean) {
        overlay.moveTo(x, y)
        val at = clamp(x, y)
        settled { send(displayId, stroke(at, Point(at.x + 1, at.y + 1), if (primary) TAP_MS else LONG_PRESS_MS)) {} }
    }

    // ---- live drag (continued gesture strokes) ----

    override fun grab(displayId: Int, x: Float, y: Float) { dragDisplayId = displayId; drag(Drag.Event.Grab(clamp(x, y))) }

    override fun drop(x: Float, y: Float) { drag(Drag.Event.Drop(clamp(x, y))) }

    private fun drag(e: Drag.Event) {
        val was = drag
        drag = was.on(e)
        if (was is Drag.Ready && was.taps && drag == Drag.Off) return click(dragDisplayId, was.at.x, was.at.y, primary = true)
        val old = (was as? Drag.Held)?.piece
        val piece = (drag as? Drag.Held)?.piece
        if (piece != null && piece !== old) {
            val next = held?.takeIf { old != null }?.continueStroke(line(piece.from, piece.to), 0L, DRAG_SEG_MS, !piece.lift) ?: stroke(piece.from, piece.to, DRAG_SEG_MS, holds = !piece.lift)
            held = next
            send(dragDisplayId, next) { whole ->
                if (!whole && drag is Drag.Held) onDragCancelled()
                drag(if (whole) Drag.Event.Done else Drag.Event.Taken)
            }
        }
        if (was is Drag.Held && was.drops && drag !is Drag.Held) afterDrop.also { afterDrop = null }?.invoke() ?: pumpScroll()
    }

    /** A drop is never cut short: what comes right after it waits the moment that takes. */
    private val dropping get() = (drag as? Drag.Held)?.drops == true
    private fun settled(run: () -> Unit) { if (dropping) afterDrop = run else run() }

    /** The monitor is gone, and with it whatever was held down there. */
    fun reset() {
        drag = Drag.Off; afterDrop = null
        one.end()
        dropScroll()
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
        if (scrollInFlight || dropping) return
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
        send(scrollDisplayId, stroke) { whole -> if (whole) { scrollInFlight = false; pumpScroll() } else dropScroll() }
    }

    private fun dropScroll() {
        scrollInFlight = false; scrollStroke = null
        scroll.cancelled()
    }

    /** A swipe down from the top edge, where the same drag by hand opens the notifications. */
    fun pullDown(displayId: Int) {
        val x = boundsW * NOTIFICATIONS_X
        settled { send(displayId, stroke(Point(x, 1f), Point(x, boundsH * 0.6f), PULL_MS)) {} }
    }

    /** One drag by itself, e.g. of a title bar. [done] gets whether it ran to its end. */
    fun drag(displayId: Int, fromX: Float, fromY: Float, toX: Float, toY: Float, bend: Float, ms: Long, done: (Boolean) -> Unit) {
        val path = Path().apply { moveTo(clampX(fromX), clampY(fromY)); if (bend > 0) lineTo(clampX(fromX), clampY(fromY + bend)); lineTo(clampX(toX), clampY(toY + bend)) }
        settled { send(displayId, StrokeDescription(path, 0L, ms), done) }
    }

    private fun line(from: Point, to: Point) = Path().apply { moveTo(from.x, from.y); lineTo(to.x, to.y) }
    private fun stroke(from: Point, to: Point, ms: Long, holds: Boolean = false) = StrokeDescription(line(from, to), 0L, ms, holds)

    /** [done] gets whether it ran to its end. */
    private fun send(displayId: Int, stroke: StrokeDescription, done: (Boolean) -> Unit) {
        val answer = one.begin(done)
        val started = try {
            service.dispatchGesture(GestureDescription.Builder().addStroke(stroke).setDisplayId(displayId).build(), object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) = answer(true)
                override fun onCancelled(d: GestureDescription?) = answer(false)
            }, null)
        } catch (t: Throwable) {
            Log.e(TAG, "gesture failed", t); false
        }
        if (!started) answer(false)
    }

    private fun clamp(x: Float, y: Float) = Point(clampX(x), clampY(y))
    private fun clampX(v: Float) = v.coerceIn(1f, boundsW - 1f)
    private fun clampY(v: Float) = v.coerceIn(1f, boundsH - 1f)

    private companion object {
        const val TAG = "TopcaseSink"
        const val INVALID = -1
        const val TAP_MS = 40L
        const val LONG_PRESS_MS = 700L
        const val DRAG_SEG_MS = 45L   // per continued-drag segment; short = closely follows the finger
        const val NOTIFICATIONS_X = 0.125f // left part of the status bar; the right part may be quick settings
        const val PULL_MS = 350L
    }
}
