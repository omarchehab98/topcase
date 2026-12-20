package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.omarchehab.topcase.core.AndroidKey

/**
 * Everything of one kind over the whole screen, to take one from. It opens ready to search, with the keys up. What Enter
 * takes is lit; backspace with nothing left to erase leads back. Apps and clips differ only in what a row is.
 */
@SuppressLint("ViewConstructor")
abstract class Finder(
    context: Context,
    name: String,
    /** Said when there is nothing at all. */
    private val none: String,
    /** It opened, closed, or put the keys away. */
    private val onChange: (Finder) -> Unit,
) : LinearLayout(context) {

    protected val list = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = RowScroll(context).apply { isFocusable = false; clipToPadding = false; isVerticalScrollBarEnabled = false; addView(list) }
    private val field = SearchField(context, name) { changeTo(""); type() }.apply { setOnClickListener { type() } }
    private val nothing = TextView(context).apply {
        setTextColor(Look.MUTED); textSize = 12f; gravity = Gravity.CENTER
        setPadding(0, dp(24), 0, 0); visibility = GONE
    }

    var isOpen = false
        private set

    /** The keys are up, and type here. */
    var typing = false
        private set

    protected var query = ""
        private set

    private var some = false

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true
        setBackgroundColor(Look.PAD_BG)
        addView(LinearLayout(context).apply {
            setPadding(dp(14), dp(8), dp(14), dp(10)) // the back arrow is where the menu icon was
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_back); setColorFilter(Look.MUTED); contentDescription = "Back"
                background = null; isFocusable = false
                setOnClickListener { close() }
            }, LayoutParams(dp(48), dp(48)))
            addView(field, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        })
        addView(nothing, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    /** Puts the rows for [query] in [list], and says whether there are any. */
    protected abstract fun show(query: String): Boolean

    /** Enter was pressed. */
    protected abstract fun take()

    open fun open() {
        isOpen = true; typing = true; query = ""
        visibility = VISIBLE
        alpha = 0f; animate().alpha(1f).setDuration(APPEAR_MS).start()
        onChange(this)
        fill()
        scroll.toTop()
    }

    open fun close() {
        if (!isOpen) return
        isOpen = false; typing = false
        visibility = GONE
        list.removeAllViews()
        onChange(this)
    }

    private fun type() {
        if (typing) return
        typing = true
        onChange(this)
        fill()
    }

    /** Puts the keys away and keeps what was found, e.g. to drag one of them to the Dock. */
    fun stopTyping() {
        if (!typing) return
        typing = false
        onChange(this)
        refreshField()
    }

    /** Width left for a row, in pixels. */
    protected var room = 0
        private set

    /** Keeps the rows clear of what lies over this: [height] at the bottom, and as much at the left and right. */
    fun cover(width: Int, left: Int, right: Int, height: Int) {
        scroll.setPadding(left + dp(14), 0, right + dp(14), height + dp(8))
        nothing.setPadding(left, dp(24), right, 0)
        room = width - left - right - 2 * dp(14)
    }

    fun type(c: Char) { if (c != ' ' || query.isNotEmpty()) changeTo(query + c) }

    fun press(keyCode: Int, repeat: Boolean) {
        when (keyCode) {
            AndroidKey.ENTER -> if (!repeat) take()
            AndroidKey.DEL -> if (query.isNotEmpty()) changeTo(query.dropLast(1)) else if (!repeat) close()
        }
    }

    private fun changeTo(q: String) {
        val before = some
        query = q
        fill()
        scroll.toTop()
        // Said once, by the key that led nowhere.
        if (before && !some && q.isNotBlank()) performHapticFeedback(HapticFeedbackConstants.REJECT, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    fun fill() {
        some = show(query.trim())
        nothing.text = if (query.isBlank()) none else "Nothing like it"
        nothing.visibility = if (some) GONE else VISIBLE
        refreshField()
    }

    private fun refreshField() = field.show(query, typing, some)

    protected fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object { const val APPEAR_MS = 150L }
}
