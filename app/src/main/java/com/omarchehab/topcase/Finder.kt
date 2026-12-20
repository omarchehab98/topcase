package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.omarchehab.topcase.core.AndroidKey

/**
 * Everything of one kind over the whole screen, to take one from. It opens ready to search, with the keys up. What Enter
 * takes is lit, and the arrows move it. Backspace only ever erases. Apps and clips differ only in what an item is.
 * While it is [compact] it is a strip at the top with the lit one alone, and the trackpad goes on below.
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
    private val field = SearchField(context, name) { edit(""); type() }.apply { setOnClickListener { type() } }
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

    /** Something was typed or erased by hand. */
    var onEdit: () -> Unit = {}

    var listening = false
        set(value) { field = value; refreshField() }

    private var said: String? = null // what was there before the words being said now

    /** Everything there is to take, in order, as [show] left it. */
    protected val items = mutableListOf<View>()
    private var lit = -1

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true
        setBackgroundColor(Look.PANEL_BG) // of the keys' material, not the trackpad's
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

    /** Puts the rows for [query] in [list] and [items], and says whether there are any. */
    protected abstract fun show(query: String): Boolean

    /** Enter was pressed with [items] number [at] lit. */
    protected abstract fun take(at: Int)

    protected abstract fun look(item: View, lit: Boolean)

    /** How many are side by side. */
    protected open val across = 1

    /** Whether one is lit before anything is asked for. */
    protected open val offers = true

    /** One at a time, at the top, instead of all of them over the trackpad. */
    open val compact get() = false

    open fun open() {
        isOpen = true; typing = true; query = ""; said = null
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
        list.removeAllViews(); items.clear()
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

    private var under = 0

    /** A strip, or the whole screen. */
    private fun shape() {
        layoutParams = layoutParams.apply { height = if (compact) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT }
        scroll.layoutParams = if (compact) LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT) else LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        scroll.setPadding(scroll.paddingLeft, 0, scroll.paddingRight, if (compact) dp(4) else under + dp(8))
        nothing.setPadding(nothing.paddingLeft, dp(if (compact) 8 else 24), nothing.paddingRight, dp(if (compact) 20 else 0))
    }

    /** Width left for a row, in pixels. */
    protected var room = 0
        private set

    /** Keeps the rows clear of what lies over this: [height] at the bottom, and as much at the left and right. */
    fun cover(width: Int, left: Int, right: Int, height: Int) {
        under = height
        scroll.setPadding(left + dp(14), 0, right + dp(14), if (compact) dp(4) else height + dp(8))
        nothing.setPadding(left, nothing.paddingTop, right, nothing.paddingBottom)
        room = width - left - right - 2 * dp(14)
    }

    fun type(c: Char) { if (c != ' ' || query.isNotEmpty()) edit(query + c) }

    private fun edit(q: String) { onEdit(); said = null; changeTo(q) }

    /** As into a field: each guess replaces the one before. Speech ends in a full stop, a search doesn't. */
    fun dictate(words: String, final: Boolean) {
        val heard = words.trim().trimEnd('.', ',', '?', '!')
        if (heard.isNotEmpty()) {
            val before = said ?: query.trim().also { said = it }
            changeTo(if (before.isEmpty()) heard else "$before $heard")
        }
        if (final) said = null
    }

    fun press(keyCode: Int, repeat: Boolean) {
        when (keyCode) {
            AndroidKey.ENTER -> if (!repeat && lit in items.indices) take(lit)
            AndroidKey.DEL -> if (query.isNotEmpty()) edit(query.dropLast(1))
            AndroidKey.ESCAPE -> close()
            AndroidKey.DPAD_DOWN -> move(across)
            AndroidKey.DPAD_UP -> move(-across)
            AndroidKey.DPAD_RIGHT -> if (across > 1 || compact) move(1)
            AndroidKey.DPAD_LEFT -> if (across > 1 || compact) move(-1)
            AndroidKey.TAB -> move(1)
            AndroidKey.PAGE_DOWN -> move(page())
            AndroidKey.PAGE_UP -> move(-page())
            AndroidKey.MOVE_HOME -> reach(0)
            AndroidKey.MOVE_END -> reach(items.size - 1)
        }
    }

    /** As many as are in sight at once, less a row to keep one's place by. */
    private fun page(): Int {
        val row = list.getChildAt(0)?.height?.takeIf { it > 0 } ?: return across
        return across * ((scroll.height - scroll.paddingBottom) / row - 1).coerceAtLeast(1)
    }

    private fun move(by: Int) {
        if (items.isEmpty()) return
        val last = items.size - 1
        reach(when {
            lit < 0 -> 0
            by <= -across && lit + by < 0 -> lit % across
            by >= across && lit + by > last -> if (lit / across == last / across) lit else last
            else -> (lit + by).coerceIn(0, last)
        })
    }

    /** Lights it, in sight. */
    private fun reach(at: Int) {
        light(at)
        if (compact) return
        var row = items.getOrNull(at) ?: return
        while (row.parent !== list) row = row.parent as? View ?: return
        scroll.show(row)
    }

    private fun light(at: Int) {
        items.getOrNull(lit)?.let { look(it, false) }
        lit = at
        items.getOrNull(at)?.let { look(it, true) }
        for ((i, item) in items.withIndex()) item.visibility = if (compact && i != at) GONE else VISIBLE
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
        shape()
        some = show(query.trim())
        light(if (offers || query.isNotBlank()) 0 else -1)
        nothing.text = if (query.isBlank()) none else "Nothing like it"
        nothing.visibility = if (some) GONE else VISIBLE
        refreshField()
    }

    private fun refreshField() = field.show(query, typing, some, listening && typing)

    protected fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object { const val APPEAR_MS = 150L }
}
