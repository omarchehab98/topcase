package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.widget.LinearLayout

/**
 * The ground under the keys. With a [half] width it is in two pieces, one under each thumb, and everything between
 * them is trackpad from top to bottom.
 */
@SuppressLint("ViewConstructor")
class KeyboardPanel(context: Context) : LinearLayout(context) {

    /** Width of each piece, or 0 when it is whole. */
    var half = 0
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Look.PANEL_BG }
    private val shape = Path()

    init {
        orientation = VERTICAL
        isClickable = true // a near miss isn't a click on the monitor
        setWillNotDraw(false)
    }

    /** How far the pieces reach in from the left and the right. */
    val reach get() = Pair(paddingLeft + half + EDGE_DP * density, paddingRight + half + EDGE_DP * density)

    /** The edges of what is between them. */
    val gapLeft get() = reach.first
    val gapRight get() = width - reach.second

    fun inGap(x: Float) = half > 0 && x > gapLeft && x < gapRight

    override fun dispatchTouchEvent(e: MotionEvent) =
        if (e.actionMasked == MotionEvent.ACTION_DOWN && inGap(e.x)) false else super.dispatchTouchEvent(e)

    override fun onDraw(canvas: Canvas) {
        if (half == 0) return canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), ground)
        val r = ROUND_DP * density
        shape.rewind()
        shape.addRoundRect(0f, 0f, gapLeft, height.toFloat(), floatArrayOf(0f, 0f, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
        shape.addRoundRect(gapRight, 0f, width.toFloat(), height.toFloat(), floatArrayOf(r, r, 0f, 0f, 0f, 0f, 0f, 0f), Path.Direction.CW)
        canvas.drawPath(shape, ground)
    }

    private companion object {
        const val EDGE_DP = 5
        const val ROUND_DP = 20
    }
}
