package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.omarchehab.topcase.core.Key

/** The clipboard, in place of the two top rows of the keyboard: the stack of what was copied, and keys for the text on the monitor. */
@SuppressLint("ViewConstructor")
class ClipPane(
    context: Context,
    /** Between rows of keys. */
    gap: Int,
    /** What matches a search, newest first; all of it for an empty one. */
    private val clips: (query: String) -> List<String>,
    key: (label: String, onPress: () -> Unit) -> KeyButton,
    onAction: (Key.Edit) -> Unit,
    onPaste: (String) -> Unit,
    onHold: (String, View) -> Unit,
) : LinearLayout(context) {

    val deck = ClipDeck(context, onPaste, onHold)
    private val empty = TextView(context).apply { setTextColor(Look.MUTED); textSize = 12f; gravity = Gravity.CENTER }
    private val actions = LinearLayout(context)
    private val stack = android.widget.FrameLayout(context).apply {
        val all = android.widget.FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(deck, all); addView(empty, android.widget.FrameLayout.LayoutParams(all))
    }
    private var newest: String? = null

    /** What is searched for. */
    var query = ""
        set(value) { field = value; fill(); deck.toTop() }

    val found get() = deck.top

    /** The card on top and the keys under it. */
    val pieces: List<View> get() = listOf(deck.topCard ?: empty) + List(actions.childCount, actions::getChildAt)

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true // a near miss isn't for the keys under it
        for ((label, edit) in listOf("Copy" to Key.Edit.COPY, "Cut" to Key.Edit.CUT, "Paste" to Key.Edit.PASTE, "Select all" to Key.Edit.SELECT_ALL)) {
            actions.addView(key(label) { onAction(edit) })
        }
        addView(stack, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(dp(2), gap, dp(3), 0) })
        addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
    }

    /** Shows the clips as they are now. One that came while this was open lands on the stack. */
    fun fill() {
        val q = query.trim()
        val all = clips(q)
        val fresh = isShown && q.isEmpty() && newest != null && all.firstOrNull() != newest && all.size > 1 && newest in all
        if (q.isEmpty()) newest = all.firstOrNull()
        deck.show(all, fresh, q)
        empty.text = if (all.isNotEmpty()) "" else if (q.isEmpty()) "Text you copy or cut here is kept here" else "Nothing like it"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
