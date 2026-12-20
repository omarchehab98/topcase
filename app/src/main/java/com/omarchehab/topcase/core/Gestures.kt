package com.omarchehab.topcase.core

import kotlin.math.abs
import kotlin.math.hypot

/** Normalized touch phase for one frame from the phone's trackpad surface. */
enum class PadPhase { DOWN, MOVE, UP }

/**
 * A framework-free snapshot of the trackpad at one instant: the current pointer count and the
 * primary pointer position. Produced by `PadFrames` from Android's `MotionEvent`s.
 */
data class PadFrame(
    val phase: PadPhase,
    val pointerCount: Int,
    val x: Float,
    val y: Float,
    val timeMs: Long,
    /** The finger that landed last of those still down. */
    val newestX: Float = x,
    val newestY: Float = y,
    /** Android took the touch away, e.g. from a palm, so it asked for nothing. */
    val cancelled: Boolean = false,
) {
    /** Some are still down after it. */
    val leavesFingers get() = phase != PadPhase.UP || pointerCount > 1 && !cancelled
}

/** Semantic actions the recognizer emits. */
sealed interface GestureAction {
    data class Move(val dx: Float, val dy: Float) : GestureAction
    data object LeftClick : GestureAction
    data object RightClick : GestureAction
    /** Fingers that can scroll landed; whether they will isn't known yet. */
    data object Catch : GestureAction
    data class Scroll(val dx: Float, val dy: Float) : GestureAction
    /** Fingers lifted at rest after scrolling. */
    data object ScrollEnd : GestureAction
    /** Fingers lifted while still scrolling: [vy] is their speed in px/s, [travel] how far they came since last turning. */
    data class Flick(val vy: Float, val travel: Float, val timeMs: Long) : GestureAction
    data object DragStart : GestureAction
    data class DragMove(val dx: Float, val dy: Float) : GestureAction
    data object DragEnd : GestureAction
    /** Three fingers went up, to see every window, or down again. */
    data class Spread(val open: Boolean) : GestureAction
}

/** Tunable thresholds for gesture recognition. */
data class GestureConfig(
    val tapSlopPx: Float = 16f,
    /** Two fingers never land or lift quite together, so they may wander more. Real scrolls go 10 times as far. */
    val twoFingerTapSlopPx: Float = 30f,
    /** Recorded taps take 50 to 140 ms, but now and then a still one takes over 300. */
    val tapTimeoutMs: Long = 350,
    val dragSlopPx: Float = 6f,
    val doubleTapWindowMs: Long = 300,
    val minFlickSpeed: Float = 600f,
)

/**
 * Stateful interpreter: fed a stream of [PadFrame]s, emits [GestureAction]s. Pure — the only
 * state is gesture bookkeeping; no Android types cross this boundary.
 *
 * Recognition rules:
 *  - 1-finger down→up within slop + timeout → LeftClick
 *  - 1-finger move beyond slop → Move deltas (no click on release)
 *  - 2-finger down→up (little movement) → RightClick
 *  - a second tap that stays put → another LeftClick, so a double tap is a double click
 *  - 2-finger move → Scroll deltas, then Flick if the fingers lift while moving, else ScrollEnd
 *  - a down arriving within doubleTapWindow of a tap and near it, then moving or resting → DragStart/DragMove/DragEnd.
 *    As on a laptop, another finger may land and pull on when the first runs out of room: it ends as the last one lifts
 *
 *  - 3 fingers up or down → Spread, once. Otherwise nothing, so they never scroll or click by mistake
 *
 * In reader mode one finger and two change places: one scrolls, two move. Taps stay as they are, and nothing drags.
 */
class GestureRecognizer(private val config: GestureConfig = GestureConfig()) {

    /** Reader mode, from the next touch on. */
    var reader = false

    /** How far from a tap a finger may land to drag, about a fingertip. Farther off, it is on its way elsewhere. */
    var dragReachPx = 100f

    /** How far three fingers go to mean it. */
    var swipePx = 150f

    private var reading = false // this touch is in reader mode
    private var held = false    // content was caught and not let go yet
    private var active = false
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var maxPointers = 0
    private var moved = false
    private var reach = 0f // farthest from where it landed
    private var twoFinger = false
    private var threeFinger = false // until all have lifted
    private var spreadFrom: Float? = null // where the three were, until they have gone far enough
    private var dragArmed = false
    /** Something is held on the monitor. */
    var dragging = false
        private set
    private var regrip = false // the fingers changed, so where the next one is says nothing about movement

    /** The next touch has landed as if to drag. If it stays where it is, call [onRest]. */
    val mayHold get() = active && dragArmed
    private var lastTapUpTime = NO_TAP
    private var lastTapX = 0f
    private var lastTapY = 0f
    private val scrollSpeed = ScrollSpeed()
    private var travel = 0f

    fun onFrame(frame: PadFrame): List<GestureAction> {
        val out = mutableListOf<GestureAction>()
        when (frame.phase) {
            PadPhase.DOWN -> onDown(frame, out)
            PadPhase.MOVE -> onMove(frame, out)
            PadPhase.UP -> onUp(frame, out)
        }
        return out
    }

    private fun onDown(frame: PadFrame, out: MutableList<GestureAction>) {
        if (dragging) { regrip = true; return }
        val hadTwo = active && twoFinger
        if (!active) {
            active = true
            reading = reader
            held = false
            scrollSpeed.reset()
            travel = 0f
            downX = frame.x; downY = frame.y; downTime = frame.timeMs
            lastX = frame.x; lastY = frame.y
            maxPointers = frame.pointerCount.coerceAtLeast(1)
            moved = false
            reach = 0f
            twoFinger = frame.pointerCount >= 2
            dragging = false
            dragArmed = !reading && lastTapUpTime != NO_TAP &&
                (frame.timeMs - lastTapUpTime) <= config.doubleTapWindowMs &&
                hypot(frame.x - lastTapX, frame.y - lastTapY) <= dragReachPx
        } else {
            // Additional finger touched down during the gesture.
            maxPointers = maxOf(maxPointers, frame.pointerCount)
            if (frame.pointerCount >= 2) twoFinger = true
            lastX = frame.x; lastY = frame.y
            dragArmed = false // multi-finger cancels a pending drag
            if (frame.pointerCount >= 3 && !threeFinger) {
                threeFinger = true
                spreadFrom = frame.y
                if (reading) letGo(out) else if (hadTwo) out += GestureAction.ScrollEnd
            }
            if (threeFinger) return
        }
        if (reading) {
            if (!twoFinger) { held = true; out += GestureAction.Catch }
            else if (!hadTwo && moved) letGo(out) // it was scrolling
        } else if (twoFinger && !hadTwo) out += GestureAction.Catch
    }

    private fun onMove(frame: PadFrame, out: MutableList<GestureAction>) {
        if (!active) return
        if (dragging) {
            if (!regrip) out += GestureAction.DragMove(frame.newestX - lastX, frame.newestY - lastY)
            regrip = false
            lastX = frame.newestX; lastY = frame.newestY
            return
        }
        if (threeFinger) {
            val from = spreadFrom
            if (frame.pointerCount < 3) spreadFrom = null // the one it went by may have lifted
            else if (from != null && abs(frame.y - from) >= swipePx) { spreadFrom = null; out += GestureAction.Spread(open = frame.y < from) }
            return
        }
        val dx = frame.x - lastX
        val dy = frame.y - lastY
        lastX = frame.x; lastY = frame.y
        reach = maxOf(reach, hypot(frame.x - downX, frame.y - downY))
        val two = twoFinger || frame.pointerCount >= 2
        val started = moved
        if (reach > if (reading && two) config.twoFingerTapSlopPx else config.tapSlopPx) moved = true

        when {
            two != reading -> {
                scrollSpeed.add(dy, frame.timeMs)
                travel = if (dy * travel < 0) dy else travel + dy
                // One finger may still be tapping. What it moved until that is settled isn't lost.
                if (!reading || started) out += GestureAction.Scroll(dx, dy)
                else if (moved) out += GestureAction.Scroll(frame.x - downX, frame.y - downY)
            }
            reading -> if (moved) { letGo(out); out += GestureAction.Move(dx, dy) }
            dragArmed -> if (reach > config.dragSlopPx) pickUp(out)
            moved -> out += GestureAction.Move(dx, dy)
        }
    }

    /** A finger that landed as if to drag has rested for a moment, so it holds on, e.g. to select a word. */
    fun onRest(): List<GestureAction> = if (mayHold) mutableListOf<GestureAction>().also(::pickUp) else emptyList()

    private fun pickUp(out: MutableList<GestureAction>) {
        out += GestureAction.DragStart
        out += GestureAction.DragMove(lastX - downX, lastY - downY)
        dragging = true
        dragArmed = false
        regrip = false
    }

    private fun onUp(frame: PadFrame, out: MutableList<GestureAction>) {
        if (!active) return
        if (dragging && frame.pointerCount > 1 && !frame.cancelled) { regrip = true; return }
        if (threeFinger) { if (frame.pointerCount <= 1 || frame.cancelled) reset(); return }
        reach = maxOf(reach, hypot(frame.x - downX, frame.y - downY))
        val duration = frame.timeMs - downTime
        val two = twoFinger || maxPointers >= 2
        val slop = if (two) config.twoFingerTapSlopPx else config.tapSlopPx
        val isTap = reach <= slop && duration <= config.tapTimeoutMs && !frame.cancelled

        when {
            dragging -> out += GestureAction.DragEnd
            reading && two -> if (isTap) out += GestureAction.RightClick else letGo(out)
            two || reading -> {
                val vy = scrollSpeed.at(frame.timeMs)
                if (isTap) tap(two, frame, out)
                else if (abs(vy) >= config.minFlickSpeed && !frame.cancelled) out += GestureAction.Flick(vy, abs(travel), frame.timeMs)
                else out += GestureAction.ScrollEnd
            }
            isTap -> tap(two = false, frame, out)
        }
        reset()
    }

    private fun tap(two: Boolean, frame: PadFrame, out: MutableList<GestureAction>) {
        if (two) { out += GestureAction.RightClick; return }
        out += GestureAction.LeftClick
        lastTapUpTime = frame.timeMs
        lastTapX = frame.x; lastTapY = frame.y
    }

    private fun letGo(out: MutableList<GestureAction>) {
        if (held) out += GestureAction.ScrollEnd
        held = false
    }

    private fun reset() {
        active = false
        twoFinger = false
        threeFinger = false
        spreadFrom = null
        dragging = false
        dragArmed = false
        maxPointers = 0
        moved = false
    }

    companion object {
        /** Recorded drags landed within 26 dp of their tap; a stroke on its way elsewhere, 47 dp off. */
        const val DRAG_REACH_DP = 34
        /** How long such a finger rests before it holds on. A second tap is mostly over by then. */
        const val REST_MS = 120L
        private const val NO_TAP = Long.MIN_VALUE
    }
}
