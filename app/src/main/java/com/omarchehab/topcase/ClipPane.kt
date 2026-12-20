package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.omarchehab.topcase.core.Key

/** The clipboard: what was copied, and the actions on text. Fills the place a panel gives it; [flat] is one row. */
@SuppressLint("ViewConstructor")
class ClipPane(
    context: Context,
    private val flat: Boolean,
    keyHeight: Int,
    private val clips: () -> List<String>,
    private val onAction: (Key.Edit) -> Unit,
    private val onPaste: (String) -> Unit,
    private val onRemove: (String) -> Unit,
) : LinearLayout(context) {

    private val list: FrameLayout = (if (flat) HorizontalScrollView(context) else ScrollView(context)).apply {
        isFocusable = false; isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
    }

    init {
        orientation = if (flat) HORIZONTAL else VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
        val actions = LinearLayout(context)
        for ((label, key) in listOf("Copy" to Key.Edit.COPY, "Cut" to Key.Edit.CUT, "Paste" to Key.Edit.PASTE, "Select all" to Key.Edit.SELECT_ALL)) {
            actions.addView(KeyButton(context) { onAction(key) }.apply {
                text = label; textSize = 12f; setTextColor(Look.MUTED); setBackgroundColor(Look.SPECIAL_BG)
            }, LayoutParams(0, keyHeight, 1f).apply { marginEnd = dp(3) })
        }
        if (flat) {
            addView(list, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
            addView(actions, LayoutParams(dp(ACTIONS_DP), LayoutParams.WRAP_CONTENT))
        } else {
            addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    fun fill() {
        list.removeAllViews()
        val all = clips()
        val content = LinearLayout(context).apply { orientation = if (flat) HORIZONTAL else VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        if (flat) for (clip in all) {
            content.addView(tile(clip), LayoutParams(dp(TILE_DP), LayoutParams.MATCH_PARENT).apply { setMargins(0, dp(6), dp(4), dp(6)) })
        } else for (pair in all.chunked(2)) content.addView(LinearLayout(context).apply {
            for (clip in pair) addView(tile(clip), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(3) })
            // MATCH like the tile: if the heights differ in kind, the row measures as zero tall.
            if (pair.size == 1) addView(View(context), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        content.addView(TextView(context).apply {
            text = if (all.isEmpty()) "Text you copy or cut here is kept here" else "Tap to paste · hold to remove"
            setTextColor(Look.MUTED); textSize = 12f; gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }, LayoutParams(if (flat) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val wrap = LayoutParams.WRAP_CONTENT; val match = LayoutParams.MATCH_PARENT
        list.addView(content, if (flat) FrameLayout.LayoutParams(wrap, match) else FrameLayout.LayoutParams(match, wrap))
    }

    private fun tile(clip: String) = TextView(context).apply {
        text = clip.trim().take(300)
        setTextColor(Look.TEXT); textSize = if (flat) 13f else 14f
        maxLines = if (flat) 2 else 4; ellipsize = TextUtils.TruncateAt.END
        gravity = if (flat) Gravity.CENTER_VERTICAL else Gravity.TOP
        val y = dp(if (flat) 4 else 10)
        setPadding(dp(12), y, dp(12), y)
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(10).toFloat() }
        if (!flat) minHeight = dp(56)
        setOnClickListener { onPaste(clip) }
        setOnLongClickListener { onRemove(clip); true }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val ACTIONS_DP = 288
        const val TILE_DP = 168
    }
}
