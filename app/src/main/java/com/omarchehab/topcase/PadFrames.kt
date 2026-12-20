package com.omarchehab.topcase

import android.view.MotionEvent
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.PadPhase

/** Turns one view's touches into [PadFrame]s. */
class PadFrames {
    private var newest = -1 // the id of the finger that landed last

    fun of(e: MotionEvent): PadFrame {
        val phase = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> PadPhase.DOWN
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> PadPhase.UP
            else -> PadPhase.MOVE
        }
        if (phase == PadPhase.DOWN) newest = e.getPointerId(e.actionIndex)
        if (e.actionMasked == MotionEvent.ACTION_POINTER_UP && e.getPointerId(e.actionIndex) == newest) {
            newest = e.getPointerId((e.pointerCount - 1 downTo 0).first { it != e.actionIndex })
        }
        val i = e.findPointerIndex(newest).coerceAtLeast(0)
        val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL || e.flags and CANCELED != 0
        return PadFrame(phase, e.pointerCount, e.getX(0), e.getY(0), e.eventTime, e.getX(i), e.getY(i), cancelled)
    }

    private companion object { const val CANCELED = 0x20 } // MotionEvent.FLAG_CANCELED, since Android 13
}
