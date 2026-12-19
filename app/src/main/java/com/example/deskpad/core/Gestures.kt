package com.example.deskpad.core

import kotlin.math.abs
import kotlin.math.hypot

/** Normalized touch phase for one frame from the phone's touchpad surface. */
enum class PadPhase { DOWN, MOVE, UP }

/**
 * A framework-free snapshot of the touchpad at one instant: the current pointer count and the
 * primary pointer position. Produced by the Android `TouchpadView` from `MotionEvent`s.
 */
data class PadFrame(
    val phase: PadPhase,
    val pointerCount: Int,
    val x: Float,
    val y: Float,
    val timeMs: Long,
)

/** Semantic actions the recognizer emits (SPEC §3 mapping table). */
sealed interface GestureAction {
    data class Move(val dx: Float, val dy: Float) : GestureAction
    data object LeftClick : GestureAction
    data object RightClick : GestureAction
    /** A second finger landed; what it is for isn't known yet. */
    data object TwoFingers : GestureAction
    data class Scroll(val dx: Float, val dy: Float) : GestureAction
    /** Fingers lifted at rest after scrolling. */
    data object ScrollEnd : GestureAction
    /** Fingers lifted while still scrolling: [vy] is their speed in px/s, [travel] how far they came since last turning. */
    data class Fling(val vy: Float, val travel: Float, val timeMs: Long) : GestureAction
    data object DragStart : GestureAction
    data class DragMove(val dx: Float, val dy: Float) : GestureAction
    data object DragEnd : GestureAction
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
    val minFlingSpeed: Float = 600f,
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
 *  - 2-finger move → Scroll deltas, then Fling if the fingers lift while moving, else ScrollEnd
 *  - a down arriving within doubleTapWindow of a tap, then moving → DragStart/DragMove/DragEnd
 */
class GestureRecognizer(private val config: GestureConfig = GestureConfig()) {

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
    private var dragArmed = false
    private var dragging = false
    private var lastTapUpTime = NO_TAP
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
        val hadTwo = active && twoFinger
        if (!active) {
            active = true
            scrollSpeed.reset()
            travel = 0f
            downX = frame.x; downY = frame.y; downTime = frame.timeMs
            lastX = frame.x; lastY = frame.y
            maxPointers = frame.pointerCount.coerceAtLeast(1)
            moved = false
            reach = 0f
            twoFinger = frame.pointerCount >= 2
            dragging = false
            dragArmed = lastTapUpTime != NO_TAP &&
                (frame.timeMs - lastTapUpTime) <= config.doubleTapWindowMs
        } else {
            // Additional finger touched down during the gesture.
            maxPointers = maxOf(maxPointers, frame.pointerCount)
            if (frame.pointerCount >= 2) twoFinger = true
            lastX = frame.x; lastY = frame.y
            dragArmed = false // multi-finger cancels a pending drag
        }
        if (twoFinger && !hadTwo && !dragging) out += GestureAction.TwoFingers
    }

    private fun onMove(frame: PadFrame, out: MutableList<GestureAction>) {
        if (!active) return
        val dx = frame.x - lastX
        val dy = frame.y - lastY
        lastX = frame.x; lastY = frame.y
        reach = maxOf(reach, hypot(frame.x - downX, frame.y - downY))
        if (reach > config.tapSlopPx) moved = true

        when {
            twoFinger || frame.pointerCount >= 2 -> {
                scrollSpeed.add(dy, frame.timeMs)
                travel = if (dy * travel < 0) dy else travel + dy
                out += GestureAction.Scroll(dx, dy)
            }
            dragArmed || dragging -> {
                if (dragging) out += GestureAction.DragMove(dx, dy)
                else if (reach > config.dragSlopPx) {
                    out += GestureAction.DragStart
                    out += GestureAction.DragMove(frame.x - downX, frame.y - downY)
                    dragging = true
                    dragArmed = false
                }
            }
            moved -> out += GestureAction.Move(dx, dy)
        }
    }

    private fun onUp(frame: PadFrame, out: MutableList<GestureAction>) {
        if (!active) return
        reach = maxOf(reach, hypot(frame.x - downX, frame.y - downY))
        val duration = frame.timeMs - downTime
        val slop = if (twoFinger || maxPointers >= 2) config.twoFingerTapSlopPx else config.tapSlopPx
        val isTap = reach <= slop && duration <= config.tapTimeoutMs

        when {
            dragging -> out += GestureAction.DragEnd
            twoFinger || maxPointers >= 2 -> {
                val vy = scrollSpeed.at(frame.timeMs)
                if (isTap) out += GestureAction.RightClick
                else if (abs(vy) >= config.minFlingSpeed) out += GestureAction.Fling(vy, abs(travel), frame.timeMs)
                else out += GestureAction.ScrollEnd
            }
            isTap -> {
                out += GestureAction.LeftClick
                lastTapUpTime = frame.timeMs
            }
        }
        reset()
    }

    private fun reset() {
        active = false
        twoFinger = false
        dragging = false
        dragArmed = false
        maxPointers = 0
        moved = false
    }

    private companion object {
        const val NO_TAP = Long.MIN_VALUE
    }
}
