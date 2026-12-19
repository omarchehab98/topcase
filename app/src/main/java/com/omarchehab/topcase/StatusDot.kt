package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View

/**
 * A small round light that can blink. A timer rather than an animation, because battery saver and
 * "remove animations" stop those, and the recording light should blink regardless.
 */
@SuppressLint("ViewConstructor")
class StatusDot(context: Context, color: Int, blinking: Boolean = false) : View(context) {

    private val shape = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
    private val blink = object : Runnable {
        override fun run() {
            alpha = if (alpha == 1f) DIM else 1f
            postDelayed(this, BLINK_MS)
        }
    }

    var color = color
        set(value) { field = value; shape.setColor(value) }

    var blinking = blinking
        set(value) { if (field != value) { field = value; update() } }

    init { background = shape }

    private fun update() {
        removeCallbacks(blink)
        alpha = 1f
        if (blinking && isAttachedToWindow) postDelayed(blink, BLINK_MS)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); update() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(blink) }

    private companion object {
        const val BLINK_MS = 600L
        const val DIM = 0.15f
    }
}
