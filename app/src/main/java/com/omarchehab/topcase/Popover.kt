package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

/** Holds a card that grows out of what was pressed and goes back into it. A tap anywhere else closes it. */
@SuppressLint("ViewConstructor")
open class Popover(context: Context) : FrameLayout(context) {

    /** Whether the pad is out of use meanwhile. Not for a card that is there only while an icon is held. */
    open val coversPad = true

    var isOpen = false
        private set

    init {
        visibility = GONE
        setOnClickListener { close() }
        isClickable = false
    }

    /** [x] and [y]: where in [card] it grows from. */
    protected fun grow(card: View, x: Float, y: Float) {
        val fresh = visibility != VISIBLE
        isOpen = true; isClickable = true; visibility = VISIBLE
        card.animate().cancel()
        card.pivotX = x; card.pivotY = y
        if (fresh) { card.alpha = 0f; card.scaleX = SMALL; card.scaleY = SMALL }
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(GROW_MS).setInterpolator(DockRow.EASE).withEndAction(null).start()
    }

    /** Over at once for the finger, which may go on with what is under it. */
    open fun close() {
        if (!isOpen) return
        isOpen = false; isClickable = false
        val card = getChildAt(0)
        card.animate().cancel()
        card.animate().alpha(0f).scaleX(SMALL).scaleY(SMALL).setDuration(SHRINK_MS).withEndAction { visibility = GONE; onClosed() }.start()
    }

    /** Out of sight. */
    protected open fun onClosed() {}

    override fun dispatchTouchEvent(e: MotionEvent) = isOpen && super.dispatchTouchEvent(e)

    private companion object {
        const val SMALL = 0.8f
        const val GROW_MS = 160L
        const val SHRINK_MS = 110L
    }
}
