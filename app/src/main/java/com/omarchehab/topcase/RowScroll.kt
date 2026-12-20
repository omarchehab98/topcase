package com.omarchehab.topcase

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A list of rows [rowHeight] tall, which always comes to rest with a whole row at the top. Stopped halfway, the
 * labels of a row would stay there without their icons.
 */
@SuppressLint("ViewConstructor")
class RowScroll(context: Context, private val rowHeight: Int) : ScrollView(context) {

    /** Pulled down, past the beginning. */
    var onPull: () -> Unit = {}

    private var moving: ValueAnimator? = null
    private var flung = false
    private var pullFrom: Float? = null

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
        if (past <= 0 || past % rowHeight == 0) return
        list.setPadding(0, 0, 0, rowHeight - past % rowHeight)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    fun toTop() { moving?.cancel(); scrollTo(0, 0) }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> pullFrom = e.y.takeIf { scrollY == 0 }
            MotionEvent.ACTION_MOVE -> pullFrom?.let { if (scrollY == 0 && e.y - it > PULL_DP * resources.displayMetrics.density) { pullFrom = null; onPull() } }
        }
        return super.dispatchTouchEvent(e)
    }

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
        val to = ((y.toFloat() / rowHeight).roundToInt() * rowHeight).coerceIn(0, end)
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
        const val PULL_DP = 72
    }
}
