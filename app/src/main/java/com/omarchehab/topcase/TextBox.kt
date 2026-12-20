package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Where text is written with Topcase's own keys, the same everywhere: a card with the icon of what it is for, the words
 * or, before there are any, its name, and "Clear" once there is something to clear.
 */
@SuppressLint("ViewConstructor")
abstract class TextBox(context: Context, icon: Int, private val name: String, onClear: () -> Unit) : LinearLayout(context) {

    protected val density = resources.displayMetrics.density
    private val ink = Paint().apply { color = Look.CLICKING }
    private val clear = ImageButton(context).apply {
        setImageResource(R.drawable.ic_close); setColorFilter(Look.MUTED); contentDescription = "Clear"
        background = null; isFocusable = false
        setOnClickListener { onClear() }
    }

    var clearable
        get() = clear.visibility == VISIBLE
        set(value) { clear.visibility = if (value) VISIBLE else INVISIBLE }

    init {
        gravity = Gravity.TOP
        isClickable = true // a near miss isn't for what is behind it
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = DockPanel.ROUND_DP * density }
        addView(ImageView(context).apply { setImageResource(icon); setColorFilter(Look.MUTED) },
            LayoutParams(dp(24), dp(24)).apply { setMargins(dp(12), dp(12), 0, dp(12)) })
        addView(clear, LayoutParams(dp(48), dp(48)))
    }

    /** The view the words are in. */
    protected fun hold(words: TextView) {
        words.background = null
        words.textSize = 16f
        words.setHintTextColor(Look.MUTED)
        words.hint = name
        words.minHeight = dp(48)
        words.setPadding(dp(14), dp(12), 0, dp(12))
        addView(words, 1, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
    }

    /** What it says with no words in it yet. */
    protected fun waits(words: TextView, listening: Boolean) {
        val says = if (listening) "Listening…" else name
        if (words.hint != says) words.hint = says
    }

    /** At [x] in the text of [words]. Android stops its own caret while the monitor has input focus; this one doesn't. */
    protected fun drawCaret(canvas: Canvas, words: TextView, x: Float, line: Int = 0) {
        val lines = words.layout ?: return
        val w = 2 * density
        val room = (words.width - words.totalPaddingLeft - words.totalPaddingRight - w).coerceAtLeast(0f)
        val left = words.totalPaddingLeft + if (words.text.isEmpty()) -2 * w else x.coerceIn(0f, room) // clear of the name
        canvas.drawRect(left, (words.totalPaddingTop + lines.getLineTop(line)).toFloat(), left + w, (words.totalPaddingTop + lines.getLineBottom(line)).toFloat(), ink)
    }

    protected fun dp(v: Int) = (v * density).toInt()
}
