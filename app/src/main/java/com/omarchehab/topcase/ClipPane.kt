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

/**
 * The clipboard, in place of what a panel holds. What was copied is cards; what can be done with the text on the
 * monitor is words under a line, so one is never taken for the other.
 */
@SuppressLint("ViewConstructor")
class ClipPane(
    context: Context,
    private val shape: Shape,
    private val clips: () -> List<String>,
    private val onAction: (Key.Edit) -> Unit,
    private val onPaste: (String) -> Unit,
    private val onHold: (String, View) -> Unit,
) : LinearLayout(context) {

    /** [GRID] in place of the keys. [SHELF] on the Dock, the cards for the icons and the words for the window buttons. [ROW] beside each other. */
    enum class Shape { GRID, SHELF, ROW }

    private val across = shape != Shape.GRID
    private val list: FrameLayout = (if (across) HorizontalScrollView(context) else ScrollView(context)).apply {
        isFocusable = false; isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
    }
    private var shown: List<String>? = null

    init {
        orientation = if (shape == Shape.ROW) HORIZONTAL else VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
        val actions = LinearLayout(context)
        for ((label, key) in listOf("Copy" to Key.Edit.COPY, "Cut" to Key.Edit.CUT, "Paste" to Key.Edit.PASTE, "Select all" to Key.Edit.SELECT_ALL)) {
            actions.addView(KeyButton(context) { onAction(key) }.apply {
                text = label; textSize = 14f; setTextColor(Look.TEXT); setBackgroundColor(0)
            }, LayoutParams(0, dp(ACTIONS_DP), 1f))
        }
        val line = View(context).apply { setBackgroundColor(Look.ENGAGED) }
        if (shape == Shape.ROW) {
            addView(list, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            addView(line, LayoutParams(dp(1), dp(28)).apply { marginStart = dp(8) })
            addView(actions, LayoutParams(dp(WORDS_DP), LayoutParams.WRAP_CONTENT))
        } else {
            addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)).apply { setMargins(dp(8), dp(if (shape == Shape.GRID) 8 else 2), dp(8), 0) })
            addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    /** Shows the clips as they are now. One that came while it was open rises in, where the eye is. */
    fun fill() {
        val all = clips()
        val news = shown?.takeIf { isShown }?.let { old -> all.firstOrNull()?.takeIf { it != old.firstOrNull() && old.size <= all.size } }
        val sameStart = shown?.firstOrNull() == all.firstOrNull()
        val x = list.scrollX; val y = list.scrollY
        shown = all
        list.removeAllViews()
        val content = LinearLayout(context).apply { orientation = if (across) HORIZONTAL else VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        if (across) for (clip in all) {
            content.addView(tile(clip), LayoutParams(dp(TILE_DP), LayoutParams.MATCH_PARENT).apply { setMargins(0, dp(5), dp(6), dp(5)) })
        } else for (pair in all.chunked(2)) content.addView(LinearLayout(context).apply {
            for (clip in pair) addView(tile(clip), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
            // MATCH like the tile: if the heights differ in kind, the row measures as zero tall.
            if (pair.size == 1) addView(View(context), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
        content.addView(TextView(context).apply {
            text = if (all.isEmpty()) "Text you copy or cut here is kept here" else "Tap to paste · hold to remove"
            setTextColor(Look.MUTED); textSize = 12f; gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }, LayoutParams(if (across) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val wrap = LayoutParams.WRAP_CONTENT; val match = LayoutParams.MATCH_PARENT
        list.addView(content, if (across) FrameLayout.LayoutParams(wrap, match) else FrameLayout.LayoutParams(match, wrap))
        list.scrollTo(0, 0)
        if (news == null && sameStart) list.post { list.scrollTo(x, y) } // only one further on has gone
        if (news != null) (if (across) content else content.getChildAt(0) as LinearLayout).getChildAt(0).apply {
            alpha = 0f; scaleX = 0.9f; scaleY = 0.9f
            animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(DockRow.MOVE_MS).setInterpolator(DockRow.EASE).start()
        }
    }

    private fun tile(clip: String) = TextView(context).apply {
        text = clip.trim().take(300)
        setTextColor(Look.TEXT); textSize = if (across) 13f else 14f
        maxLines = if (across) 2 else 4; ellipsize = TextUtils.TruncateAt.END
        gravity = if (across) Gravity.CENTER_VERTICAL else Gravity.TOP
        val y = dp(if (across) 4 else 10)
        setPadding(dp(12), y, dp(12), y)
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(10).toFloat() }
        if (!across) minHeight = dp(56)
        setOnClickListener { onPaste(clip) }
        isHapticFeedbackEnabled = false // the popover has its own
        setOnLongClickListener { onHold(clip, it); true }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val WORDS_DP = 288
        const val ACTIONS_DP = 46
        const val TILE_DP = 168
    }
}
