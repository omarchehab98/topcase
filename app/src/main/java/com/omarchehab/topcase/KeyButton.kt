package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.widget.Button

/**
 * A keyboard key. [KeySurface] decides which key a touch is for and tells it. It types on release, with two
 * optional extras:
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
        color = Look.MUTED
        textAlign = Paint.Align.RIGHT
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10f, resources.displayMetrics)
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
        typeface = Typeface.SANS_SERIF // a button is bolder, and its letters look cramped
        isFocusable = false
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        setPadding(0, 0, 0, 0)
        stateListAnimator = null // it lifts a button over a shadow, which the next row cut off at the corners
        // Also what TalkBack and other accessibility clicks trigger.
        setOnClickListener { onPress(false) }
    }

    /** Types a character, so a finger may slide to it from another one. */
    val isCharacter get() = onPreview != null
    var deletes = false

    /** The space bar: sliding along it moves the caret. */
    var movesCaret = false

    private val shape = GradientDrawable().apply { cornerRadius = 9 * resources.displayMetrics.density }

    /** Round ends, for the two keys at the bottom corners that do something other than type. */
    fun pill() = apply { shape.cornerRadius = 99 * resources.displayMetrics.density }
    private var fill = 0

    override fun setBackgroundColor(color: Int) { fill = color; background = shape; paintFill() }
    override fun setPressed(pressed: Boolean) { super.setPressed(pressed); if (fill != 0) paintFill() }
    private fun paintFill() = shape.setColor(face)

    val round get() = minOf(shape.cornerRadius, width / 2f, height / 2f)

    /** Its color now. */
    val face get() = if (isPressed) Look.lit(fill) else fill

    /** A finger landed on it, or slid to it ([quiet]). */
    fun press(quiet: Boolean = false) {
        down = true; held = false; isPressed = true
        if (!quiet) haptic()
        onPreview?.invoke(this, text.toString())
        if (repeats) {
            onPress(false)
            postDelayed(repeat, HOLD_MS)
        } else if (onHold != null) {
            postDelayed(hold, HOLD_MS)
        }
    }

    /** The finger lifted, or the next key was pressed. */
    fun finish() {
        if (!down) return
        val wasHeld = held
        release()
        if (!repeats) { if (wasHeld) onHold?.invoke() else performClick() }
    }

    /** Let go without typing. */
    fun release() {
        if (!down) return
        down = false; held = false; isPressed = false
        removeCallbacks(repeat); removeCallbacks(hold)
        onPreview?.invoke(this, null)
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    private fun haptic() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawMarks(canvas, 1f)
    }

    /** Everything on it but the key itself, exactly where it always is. */
    fun drawLabel(canvas: Canvas, alpha: Float) {
        layout?.let {
            val color = paint.color
            paint.color = faded(currentTextColor, alpha)
            canvas.save()
            canvas.translate(compoundPaddingLeft.toFloat(), (baseline - it.getLineBaseline(0)).toFloat())
            it.draw(canvas)
            canvas.restore()
            paint.color = color
        }
        drawMarks(canvas, alpha)
    }

    private fun faded(color: Int, alpha: Float) = (color and 0xFFFFFF) or ((255 * alpha).toInt() shl 24)

    private fun drawMarks(canvas: Canvas, alpha: Float) {
        icon?.let {
            val half = (minOf(width, height) * 0.23f).toInt()
            it.setBounds(width / 2 - half, height / 2 - half, width / 2 + half, height / 2 + half)
            it.setTint(currentTextColor)
            it.alpha = (255 * alpha).toInt()
            it.draw(canvas)
        }
        if (hint != null) {
            hintPaint.color = faded(Look.MUTED, alpha)
            canvas.drawText(hint, width - width * 0.1f, hintPaint.textSize * 1.15f, hintPaint)
        }
    }

    private companion object {
        const val HOLD_MS = 350L
        const val REPEAT_MS = 50L
    }
}
