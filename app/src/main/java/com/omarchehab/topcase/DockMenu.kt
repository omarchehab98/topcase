package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** What can be done with a Dock icon, in a small card above it. A tap anywhere else closes it. */
@SuppressLint("ViewConstructor")
class DockMenu(context: Context) : FrameLayout(context) {

    class Item(val icon: Int, val label: String, val onClick: () -> Unit)

    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true
        setPadding(0, dp(4), 0, dp(4))
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(12).toFloat() }
    }

    init {
        visibility = GONE
        setOnClickListener { close() }
        addView(card, LayoutParams(dp(WIDTH_DP), LayoutParams.WRAP_CONTENT))
    }

    /** Grows out of the icon whose middle is at [x] and top at [y]. */
    fun open(title: String, items: List<Item>, x: Float, y: Float) {
        card.removeAllViews()
        card.addView(TextView(context).apply {
            text = title; setTextColor(Look.MUTED); textSize = 12f
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(16), dp(8), dp(16), dp(4))
        })
        for (item in items) card.addView(row(item), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        card.measure(MeasureSpec.makeMeasureSpec(dp(WIDTH_DP), MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        val all = (parent as View).width
        val left = (x - dp(WIDTH_DP) / 2).coerceIn(dp(8).toFloat(), maxOf(dp(8), all - dp(WIDTH_DP + 8)).toFloat())
        card.translationX = left
        card.translationY = (y - dp(10) - card.measuredHeight).coerceAtLeast(0f)
        card.pivotX = x - left; card.pivotY = card.measuredHeight.toFloat()
        visibility = VISIBLE
        card.animate().cancel()
        card.alpha = 0f; card.scaleX = 0.8f; card.scaleY = 0.8f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start()
    }

    fun close() { visibility = GONE }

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

    private companion object { const val WIDTH_DP = 208 }
}
