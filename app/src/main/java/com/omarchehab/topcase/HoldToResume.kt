package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/** A play mark in a ring. The ring fills while it is held, and [onResume] runs once it is full. */
@SuppressLint("ViewConstructor")
class HoldToResume(
    context: Context,
    private val iconColor: Int,
    private val trackColor: Int,
    private val fillColor: Int,
    private val onResume: () -> Unit,
) : View(context) {

    private val stroke = 3 * resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
    private val icon = context.getDrawable(R.drawable.ic_resume)!!.mutate().apply { setTint(iconColor) }
    private var heldSince = 0L // 0 when not held
    private val resume = Runnable { release(); performHapticFeedback(HapticFeedbackConstants.CONFIRM); onResume() }

    init { contentDescription = "Hold to resume" }

    @SuppressLint("ClickableViewAccessibility") // a plain click must not resume
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                heldSince = SystemClock.uptimeMillis()
                postDelayed(resume, HOLD_MS)
                invalidate()
            }
            MotionEvent.ACTION_MOVE ->
                if (e.x < 0 || e.y < 0 || e.x > width || e.y > height) release()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    private fun release() {
        removeCallbacks(resume)
        heldSince = 0L
        invalidate()
    }

    override fun onDetachedFromWindow() { release(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) - stroke
        paint.color = trackColor
        canvas.drawCircle(cx, cy, r, paint)
        if (heldSince != 0L) {
            val done = ((SystemClock.uptimeMillis() - heldSince) / HOLD_MS.toFloat()).coerceAtMost(1f)
            paint.color = fillColor
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * done, false, paint)
            postInvalidateOnAnimation()
        }
        val half = (r * 0.38f).toInt()
        icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
        icon.draw(canvas)
    }

    companion object { const val HOLD_MS = 600L }
}
