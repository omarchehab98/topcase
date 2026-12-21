package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.widget.ImageButton
import android.widget.LinearLayout
import com.omarchehab.topcase.core.Place

/** Left, center, right: each puts the front window there. On the Dock, or beside a mouse in the trackpad's place. */
@SuppressLint("ViewConstructor")
class WindowButtons(context: Context, onPlace: (Place, icon: Int) -> Unit, gap: Int) : LinearLayout(context) {
    init {
        val dp = resources.displayMetrics.density
        for ((icon, label, place) in listOf(
            Triple(R.drawable.ic_window_left, "Left", Place.LEFT),
            Triple(R.drawable.ic_window_full, "Center", Place.CENTER),
            Triple(R.drawable.ic_window_right, "Right", Place.RIGHT),
        )) addView(ImageButton(context).apply {
            setImageResource(icon); setColorFilter(Look.TEXT); contentDescription = label; isFocusable = false
            background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = DockPanel.ROUND_DP * dp }
            setOnClickListener { onPlace(place, icon) }
        }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = (gap / 2f * dp).toInt(); marginEnd = (gap / 2f * dp).toInt() })
    }
}
