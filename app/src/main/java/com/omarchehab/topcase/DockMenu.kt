package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** What can be done with a Dock icon or a clip, in a small card above it, or below where there is no room. */
@SuppressLint("ViewConstructor")
class DockMenu(context: Context) : Popover(context) {

    override val coversPad = false

    class Item(val icon: Int, val label: String, val onClick: () -> Unit)

    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true
        setPadding(0, dp(4), 0, dp(4))
        background = Look.raised(resources.displayMetrics.density, DockPanel.ROUND_DP)
    }

    init { addView(card, LayoutParams(dp(WIDTH_DP), LayoutParams.WRAP_CONTENT)) }

    /** Grows out of what is held, whose middle is at [x], between [top] and [bottom]. */
    fun open(title: String, items: List<Item>, x: Float, top: Float, bottom: Float) {
        card.removeAllViews()
        card.addView(TextView(context).apply {
            text = title; setTextColor(Look.MUTED); textSize = 12f
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(16), dp(8), dp(16), dp(4))
        })
        for (item in items) card.addView(row(item), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        card.measure(MeasureSpec.makeMeasureSpec(dp(WIDTH_DP), MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        val all = (parent as View).width
        val left = (x - dp(WIDTH_DP) / 2).coerceIn(dp(14).toFloat(), maxOf(dp(14), all - dp(WIDTH_DP + 14)).toFloat())
        card.translationX = left
        val above = top - dp(10) - card.measuredHeight
        val fits = above >= dp(HEADER_DP)
        card.translationY = if (fits) above else bottom + dp(10)
        grow(card, x - left, if (fits) card.measuredHeight.toFloat() else 0f)
    }

    private fun row(item: Item) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), 0, dp(16), 0)
        contentDescription = item.label
        addView(ImageView(context).apply { setImageResource(item.icon); setColorFilter(Look.MUTED) },
            LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(14) })
        addView(TextView(context).apply { text = item.label; setTextColor(Look.TEXT); textSize = 15f })
        setOnClickListener { close(); item.onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object { const val WIDTH_DP = 208; const val HEADER_DP = 72 }
}
