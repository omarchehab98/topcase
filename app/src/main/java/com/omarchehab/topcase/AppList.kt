package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Every app, over the whole screen above the Dock. Tap to open, hold to drag onto the Dock. */
@SuppressLint("ViewConstructor")
class AppList(
    context: Context,
    private val catalog: AppCatalog,
    private val onOpen: (AppCatalog.App) -> Unit,
    private val onLift: (AppCatalog.App, View) -> Unit,
) : LinearLayout(context) {

    private val list = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = ScrollView(context).apply { isFocusable = false; clipToPadding = false; addView(list) }

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true
        setBackgroundColor(Look.PAD_BG)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(10)) // the back arrow is where the menu icon was
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_back); setColorFilter(Look.MUTED); contentDescription = "Close applications"
                background = null; isFocusable = false
                setOnClickListener { close() }
            }, LayoutParams(dp(48), dp(48)))
            addView(TextView(context).apply { text = "Applications"; setTextColor(Look.TEXT); textSize = 16f; setPadding(dp(6), 0, 0, 0) })
        })
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    /** [covered]: height of the Dock, which lies over the bottom of this. */
    fun open(covered: Int) {
        scroll.setPadding(dp(8), 0, dp(8), covered + dp(8))
        fill()
        scroll.scrollTo(0, 0)
        visibility = VISIBLE
    }

    fun close() { visibility = GONE; list.removeAllViews() }

    fun fill() {
        list.removeAllViews()
        val columns = if (resources.configuration.screenWidthDp > 600) 8 else 5
        for (apps in catalog.apps.chunked(columns)) list.addView(LinearLayout(context).apply {
            for (app in apps) addView(tile(app), cell())
            repeat(columns - apps.size) { addView(View(context), cell()) }
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(92)))
    }

    private fun tile(app: AppCatalog.App) = LinearLayout(context).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER; contentDescription = app.label
        addView(ImageView(context).apply { setImageDrawable(app.icon) }, LayoutParams(dp(48), dp(48)))
        addView(TextView(context).apply {
            text = app.label; setTextColor(Look.MUTED); textSize = 11f
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setOnClickListener { onOpen(app) }
        isHapticFeedbackEnabled = false // the lift has its own
        setOnLongClickListener { onLift(app, it); true }
    }

    private fun cell() = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
