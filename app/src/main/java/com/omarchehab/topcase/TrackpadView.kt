package com.omarchehab.topcase

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.PadPhase

/**
 * The phone-side trackpad surface. Translates raw [MotionEvent]s into framework-free [PadFrame]s
 * and hands them to [onPadFrame]; all interpretation happens in the pure `GestureRecognizer`.
 */
class TrackpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var onPadFrame: ((PadFrame) -> Unit)? = null

    /** Whether it is trackpad there, at this x: not beside the keys in two halves. */
    var takes: (Float) -> Boolean = { true }

    private val frames = PadFrames()

    /** Sees every touch first, including the points Android batches between frames. */
    var onRawTouch: ((MotionEvent) -> Unit)? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        onRawTouch?.invoke(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !takes(event.x)) return false
        val frame = frames.of(event)
        if (frame.phase == PadPhase.UP) performClick()
        onPadFrame?.invoke(frame)
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
