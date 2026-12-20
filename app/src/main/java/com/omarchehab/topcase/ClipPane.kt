package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.omarchehab.topcase.core.Key

/** The clipboard, in place of what a panel holds: the stack of what was copied, and keys for the text on the monitor. */
@SuppressLint("ViewConstructor")
class ClipPane(
    context: Context,
    shape: Shape,
    /** What matches a search, newest first; all of it for an empty one. */
    private val clips: (query: String) -> List<String>,
    key: (label: String, onPress: () -> Unit) -> KeyButton,
    onAction: (Key.Edit) -> Unit,
    onPaste: (String) -> Unit,
    onHold: (String, View) -> Unit,
) : LinearLayout(context) {

    /** [GRID] in place of the keys. [SHELF] on the Dock, in two rows like its own. [ROW] beside each other. */
    enum class Shape { GRID, SHELF, ROW }

    val deck = ClipDeck(context, large = shape == Shape.GRID, onPaste, onHold)
    private val empty = TextView(context).apply { setTextColor(Look.MUTED); textSize = 13f; gravity = Gravity.CENTER }
    private val actions = LinearLayout(context)
    private val stack = android.widget.FrameLayout(context).apply {
        val all = android.widget.FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(deck, all); addView(empty, android.widget.FrameLayout.LayoutParams(all))
    }
    private var newest: String? = null

    /** What is searched for; null while not searching. Then the keys are needed, and only the stack stays. */
    var query: String? = null
        set(value) {
            field = value
            actions.visibility = if (value == null) VISIBLE else GONE
            fill(); deck.toTop()
        }

    val found get() = deck.top

    init {
        orientation = if (shape == Shape.ROW) HORIZONTAL else VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
        isClickable = true // a near miss isn't for the keys under it
        for ((label, edit) in listOf("Copy" to Key.Edit.COPY, "Cut" to Key.Edit.CUT, "Paste" to Key.Edit.PASTE, "Select all" to Key.Edit.SELECT_ALL)) {
            actions.addView(key(label) { onAction(edit) }, LayoutParams(0, dp(KEY_DP), 1f).apply { marginStart = dp(2); marginEnd = dp(3) })
        }
        if (shape == Shape.ROW) {
            addView(stack, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(4), dp(5), dp(12), dp(5)) })
            addView(actions, LayoutParams(dp(KEYS_DP), LayoutParams.WRAP_CONTENT))
        } else {
            addView(stack, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(dp(2), dp(5), dp(3), dp(1)) })
            addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(if (shape == Shape.GRID) 14 else 8) })
        }
    }

    /** Shows the clips as they are now. One that came while this was open lands on the stack. */
    fun fill() {
        val q = query.orEmpty().trim()
        val all = clips(q)
        val fresh = isShown && q.isEmpty() && newest != null && all.firstOrNull() != newest && all.size > 1 && newest in all
        if (q.isEmpty()) newest = all.firstOrNull()
        deck.show(all, fresh, q)
        empty.text = if (all.isNotEmpty()) "" else if (q.isEmpty()) "Text you copy or cut here is kept here" else "Nothing like it"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val KEYS_DP = 288
        const val KEY_DP = 40
    }
}
