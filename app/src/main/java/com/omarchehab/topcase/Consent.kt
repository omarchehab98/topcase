package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * What the accessibility permission is for, before Android asks for it. Only "Agree" is a yes: a tap beside the card
 * or "back" is a no, and turning Topcase on brings it again. docs/PRIVACY.md says the same at length.
 */
@SuppressLint("ViewConstructor")
class Consent(context: Context, private val onAgree: () -> Unit) : Popover(context) {

    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).toInt()

    private val words = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(10), dp(20), dp(4))
        addView(line("Let Topcase control the monitor", 16f, Look.TEXT).apply { typeface = Typeface.DEFAULT_BOLD })
        addView(line("Topcase needs Android's accessibility permission to be your trackpad and keyboard.", 15f, Look.TEXT))
        part("What it does", "Clicks, scrolls, types and moves windows when you use the phone.")
        part("What it can see", "The apps and windows on your screens and the text in them. It uses this to find the field you clicked, the window to move and the page to scroll. It looks only while Topcase is open.")
        part("What it keeps", "Nothing from your screen is saved or sent. Topcase has no internet permission.")
    }

    private val scroll = ScrollView(context).apply { isFocusable = false; addView(words) }

    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = Look.raised(density, DockPanel.ROUND_DP)
        clipToOutline = true
        isClickable = true // a tap on it isn't one beside it
        addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(LinearLayout(context).apply { // never scrolled away
            setPadding(dp(12), dp(8), dp(12), dp(12))
            addView(button("Not now", false) { close() }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(8) })
            addView(button("Agree", true) { close(); onAgree() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    init { addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER)) }

    /** As wide as is good to read. On its side, wide enough for all of it to be in sight. */
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight
        (card.layoutParams as LayoutParams).width = minOf(room, dp(if (Look.onSide(resources.configuration)) SIDE_WIDTH_DP else WIDTH_DP))
        super.onMeasure(w, h)
    }

    fun open() { scroll.scrollTo(0, 0); grow(card, width / 2f, 0f) }

    private fun LinearLayout.part(name: String, text: String) {
        addView(line(name, 12f, Look.TEXT).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(12), 0, 0) })
        addView(line(text, 15f, Look.TEXT).apply { setPadding(0, dp(2), 0, 0) })
    }

    private fun line(t: String, size: Float, color: Int) = TextView(context).apply {
        text = t; textSize = size; setTextColor(color); setPadding(0, dp(6), 0, 0)
    }

    private fun button(t: String, main: Boolean, onClick: () -> Unit) = Button(context, null, 0).apply {
        text = t; textSize = 15f; gravity = Gravity.CENTER; isAllCaps = false
        setTextColor(if (main) Look.PREVIEW_BG else Look.TEXT); stateListAnimator = null
        background = GradientDrawable().apply { // both plain to see on the card, day and night
            cornerRadius = dp(12).toFloat()
            if (main) setColor(Look.TEXT) else setStroke(dp(1), Look.MUTED)
        }
        setOnClickListener { onClick() }
    }

    private companion object { const val WIDTH_DP = 420; const val SIDE_WIDTH_DP = 680 }
}
