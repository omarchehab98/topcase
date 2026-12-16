package com.example.deskpad

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.Button

/**
 * A keyboard key. Taps fire on release, like any button, with two optional extras:
 *  - [repeats]: fires on press, then keeps firing while held (backspace, arrows).
 *  - [onHold]: holding arms a second action, fired on release, and swaps the preview to [hint].
 *
 * Never takes input focus, so the desktop field keeps it.
 */
@SuppressLint("ViewConstructor")
class KeyButton(
    context: Context,
    private val repeats: Boolean = false,
    private val hint: String? = null,
    private val onHold: (() -> Unit)? = null,
    private val onPreview: ((KeyButton, String?) -> Unit)? = null,
    private val onPress: (repeat: Boolean) -> Unit,
) : Button(context) {

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF7D8894.toInt()
        textAlign = Paint.Align.RIGHT
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9f, resources.displayMetrics)
    }
    /** Drawn centred, in the text colour, instead of a label. */
    var icon: Drawable? = null
        set(value) { field = value?.mutate(); invalidate() }

    private var held = false
    private var down = false

    private val repeat = object : Runnable {
        override fun run() {
            onPress(true)
            if (down) postDelayed(this, REPEAT_MS)
        }
    }
    private val hold = Runnable {
        held = true
        haptic()
        onPreview?.invoke(this, hint)
    }

    init {
        isAllCaps = false
        isFocusable = false
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        setPadding(0, 0, 0, 0)
        // Also what TalkBack and other accessibility clicks trigger.
        setOnClickListener { onPress(false) }
    }

    @SuppressLint("ClickableViewAccessibility") // performClick is called for taps below
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down = true; held = false; isPressed = true
                haptic()
                onPreview?.invoke(this, text.toString())
                if (repeats) {
                    onPress(false)
                    postDelayed(repeat, HOLD_MS)
                } else if (onHold != null) {
                    postDelayed(hold, HOLD_MS)
                }
            }
            MotionEvent.ACTION_MOVE -> if (down && !inside(event)) release()
            MotionEvent.ACTION_UP -> if (down) {
                val wasHeld = held
                release()
                if (!repeats) { if (wasHeld) onHold?.invoke() else performClick() }
            }
            MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    private fun release() {
        if (!down) return
        down = false; held = false; isPressed = false
        removeCallbacks(repeat); removeCallbacks(hold)
        onPreview?.invoke(this, null)
    }

    private fun inside(e: MotionEvent): Boolean {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        return e.x >= -slop && e.y >= -slop && e.x <= width + slop && e.y <= height + slop
    }

    private fun haptic() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        icon?.let {
            val half = (minOf(width, height) * 0.23f).toInt()
            it.setBounds(width / 2 - half, height / 2 - half, width / 2 + half, height / 2 + half)
            it.setTint(currentTextColor)
            it.draw(canvas)
        }
        if (hint != null) {
            canvas.drawText(hint, width - width * 0.1f, hintPaint.textSize * 1.15f, hintPaint)
        }
    }

    private companion object {
        const val HOLD_MS = 350L
        const val REPEAT_MS = 50L
    }
}
