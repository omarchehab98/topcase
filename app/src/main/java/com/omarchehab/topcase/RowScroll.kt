package com.omarchehab.topcase

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import android.widget.ScrollView
import kotlin.math.abs

/** A list that always comes to rest with a whole row at the top. Stopped halfway, half of one would stay there. */
@SuppressLint("ViewConstructor")
class RowScroll(context: Context) : ScrollView(context) {

    private var moving: ValueAnimator? = null
    private var flung = false

    private val end get() = ((getChildAt(0)?.height ?: 0) + paddingTop + paddingBottom - height).coerceAtLeast(0)

    /**
     * Without what lies under the Dock. Android counts that as seen, and takes a list that reaches a little under it for
     * one that fits: dragging it would then press an app instead.
     */
    override fun computeVerticalScrollExtent() = height - paddingTop - paddingBottom

    /** The end is a whole row down too. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val list = getChildAt(0)
        list?.setPadding(0, 0, 0, 0)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val past = (list ?: return).measuredHeight + paddingTop + paddingBottom - measuredHeight
        val stop = tops().firstOrNull { it >= past } ?: return
        if (past <= 0 || stop == past) return
        list.setPadding(0, 0, 0, stop - past)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** Where each row begins. */
    private fun tops(): List<Int> {
        val rows = getChildAt(0) as? ViewGroup ?: return emptyList()
        var y = 0
        return (0 until rows.childCount).map(rows::getChildAt).map { v -> y.also { y += v.measuredHeight + (v.layoutParams as MarginLayoutParams).run { topMargin + bottomMargin } } }
    }

    /** Goes no further than it takes to have the whole of [row] in sight. */
    fun show(row: View) {
        val rows = getChildAt(0) as? ViewGroup ?: return
        val tops = tops(); val top = tops.getOrNull(rows.indexOfChild(row)) ?: return
        val seen = height - paddingTop - paddingBottom
        moving?.cancel()
        if (top < scrollY) scrollTo(0, top)
        else if (top + row.height > scrollY + seen) scrollTo(0, (tops.firstOrNull { it >= top + row.height - seen } ?: top).coerceAtMost(top))
    }

    fun toTop() { moving?.cancel(); scrollTo(0, 0) }

    /** A finger landing on a moving list stops it, and presses nothing. */
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        val caught = e.actionMasked == MotionEvent.ACTION_DOWN && moving?.isRunning == true
        if (caught) moving?.cancel()
        return super.onInterceptTouchEvent(e) || caught
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        flung = false
        val taken = super.onTouchEvent(e)
        if ((e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) && !flung) land(scrollY, 0)
        return taken
    }

    override fun fling(velocityY: Int) {
        flung = true
        val free = OverScroller(context).apply { fling(0, scrollY, 0, velocityY, 0, 0, 0, end) }
        land(free.finalY, velocityY)
    }

    /** Glides on to the row nearest to [y], leaving at the speed of the finger. */
    private fun land(y: Int, speed: Int) {
        val to = (tops().minByOrNull { abs(it - y) } ?: 0).coerceIn(0, end)
        val way = to - scrollY
        if (way == 0) return
        moving?.cancel()
        moving = ValueAnimator.ofInt(scrollY, to).apply {
            interpolator = DecelerateInterpolator(EASE / 2)
            // This curve starts out EASE times as fast as the average.
            duration = if (speed != 0 && (speed > 0) == (way > 0)) (EASE * 1000 * abs(way) / abs(speed)).toLong().coerceIn(SETTLE_MS, 3000) else SETTLE_MS
            addUpdateListener { scrollTo(0, it.animatedValue as Int) }
            addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(a: Animator) { if (moving === a) moving = null } })
            start()
        }
    }

    override fun onDetachedFromWindow() { moving?.cancel(); super.onDetachedFromWindow() }

    private companion object {
        const val EASE = 4f
        const val SETTLE_MS = 180L
    }
}
