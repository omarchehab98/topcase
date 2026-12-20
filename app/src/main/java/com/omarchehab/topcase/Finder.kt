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
import com.omarchehab.topcase.core.Edit
import com.omarchehab.topcase.core.Find
import com.omarchehab.topcase.core.Key
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.Screen
import com.omarchehab.topcase.core.TextEdit

/**
 * Everything of one kind over the whole screen, to take one from. It opens ready to search, with the keys up. What Enter
 * takes is lit, and the arrows move it. Backspace only ever erases. Apps and clips differ only in what an item is.
 * While it is [compact] it is a strip at the top, and the trackpad goes on below.
 */
@SuppressLint("ViewConstructor")
abstract class Finder(
    context: Context,
    val kind: Find,
    name: String,
    /** Said when there is nothing at all. */
    private val none: String,
    /** It opens, closes and gets the keys only by way of the [Screen], which it then [follow]s. */
    private val ask: (Screen.Event) -> Unit,
) : LinearLayout(context) {

    protected val list = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = RowScroll(context).apply { isFocusable = false; clipToPadding = false; isVerticalScrollBarEnabled = false; addView(list) }
    val field = SearchField(context, name, onTap = ::type) { write(TextEdit()); type() }.apply {
        onChange = { if (it.text == edit.text) edit = it else write(it) }
    }
    private val nothing = TextView(context).apply {
        setTextColor(Look.MUTED); textSize = 12f; gravity = Gravity.CENTER
        setPadding(0, dp(24), 0, 0); visibility = GONE
    }

    var isOpen = false
        private set

    /** The keys are up, and type here. */
    var typing = false
        private set

    private var edit = TextEdit()
    protected val query get() = edit.text

    private var some = false

    /** Something was typed or erased by hand. */
    var onEdit: () -> Unit = {}

    /** The draft, which comes along as what to search for. */
    var carried: () -> String = { "" }

    /** The draft found what was then taken, so it has served. */
    var onServed: () -> Unit = {}
    private var whole = "" // what came along, with its lines
    private val landed get() = whole.trim().replace(SPACES, " ")
    private var idle = false // it finds nothing here, so all there is stays in sight until something is typed over it
    private val asked get() = if (idle) "" else query.trim()

    /** Something here is being taken. */
    fun served() { if (isOpen && landed.isNotEmpty() && asked == landed) onServed() }

    var listening = false
        set(value) { field = value; refreshField() }

    /** Why something didn't happen. The line that says so elsewhere is covered, so it stands where the name does. */
    var told: String? = null
        set(value) { field = value; refreshField() }

    private var said: String? = null // what was there before the words being said now

    /** Everything there is to take, in order, as [show] left it. */
    protected val items = mutableListOf<View>()
    protected var lit = -1
        private set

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

    /** Whether what was found for [words] is more than the person has already. */
    protected open fun tells(words: String) = true

    /** Enter was pressed with [items] number [at] lit. */
    protected abstract fun take(at: Int)

    protected abstract fun look(item: View, lit: Boolean)

    /** How many are side by side. */
    protected open val across = 1

    /** Whether one is lit before anything is asked for. */
    protected open val offers = true

    /** A strip at the top, with trackpad below, for as long as that has room for what there is to show. */
    protected open val strips get() = false

    var compact = false
        private set

    /** Nothing is asked for, so of all there is it shows one at a time. */
    protected val single get() = compact && asked.isEmpty()

    fun open() {
        if (isOpen) return type()
        whole = carried()
        edit = TextEdit(landed, 0, landed.length) // selected, so typing replaces it
        said = null
        ask(Screen.Event.Opened(kind, searching = true))
        scroll.toTop()
    }

    fun close() { if (isOpen) ask(Screen.Event.Closed(kind)) }

    /** Brings the keys up to type here. */
    fun type() { if (isOpen && !typing) ask(Screen.Event.Opened(kind, searching = true)) }

    /** Puts the keys away and keeps what was found, e.g. to drag one of them to the Dock. */
    fun stopTyping() { if (typing) ask(Screen.Event.Opened(kind, searching = false)) }

    fun follow(screen: Screen) {
        val was = isOpen
        isOpen = screen.open == kind; typing = screen.into == kind
        if (isOpen == was) return refreshField()
        visibility = if (isOpen) VISIBLE else GONE
        if (isOpen) { alpha = 0f; animate().alpha(1f).setDuration(APPEAR_MS).start() } else empty()
    }

    protected open fun empty() { list.removeAllViews(); items.clear() }

    private var under = 0

    /** Whether all that was found leaves at least half of the room to the trackpad. */
    private fun fits(): Boolean {
        val screen = (parent as? View)?.height ?: return false
        list.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        return list.measuredHeight <= (screen - paddingTop - getChildAt(0).height - under) / 2
    }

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

    fun type(c: Char) { if (c != ' ' || query.isNotEmpty()) write(edit.insert(c.toString())) }

    private fun write(to: TextEdit) { onEdit(); said = null; changeTo(to) }

    /** Returns whether it moved. */
    fun moveCaret(right: Boolean): Boolean {
        val to = edit.step(right)
        if (to.start == edit.start && to.end == edit.end) return false
        edit = to
        refreshField()
        return true
    }

    /** What Control does in any text field. False if there is nothing here for it to do, so it is for the monitor. */
    fun shortcut(key: Key.Shortcut): Boolean {
        val here = when (key.edit) {
            Edit.SELECT_ALL -> query.isNotEmpty()
            Edit.COPY, Edit.CUT -> field.selected() != null
            Edit.PASTE -> if (single) { if (lit > 0) { take(lit); return true } else false } else field.copied() != null // the clip in sight
            null -> Modifier.CTRL in key.modifiers && key.char.lowercaseChar() == 'z' && query.isNotEmpty()
        }
        if (here && key.edit == Edit.COPY && landed.isNotEmpty() && field.selected() == landed) field.copy(whole) else if (here) field.type(key)
        return here
    }

    /** As into a field: each guess replaces the one before. Speech ends in a full stop, a search doesn't. */
    fun dictate(words: String, final: Boolean) {
        val heard = words.trim().trimEnd('.', ',', '?', '!')
        if (heard.isNotEmpty()) {
            val before = said ?: (if (query == landed) "" else query.trim()).also { said = it }
            changeTo(TextEdit(if (before.isEmpty()) heard else "$before $heard"))
        }
        if (final) said = null
    }

    /** Returns whether it did anything. If not, that is felt. */
    fun press(keyCode: Int, repeat: Boolean) = does(keyCode, repeat).also { if (!it && !repeat) refuse() }

    private fun does(keyCode: Int, repeat: Boolean): Boolean {
        when (keyCode) {
            AndroidKey.ENTER -> { if (lit !in items.indices) return false; if (!repeat) take(lit) }
            AndroidKey.DEL -> { if (query.isEmpty()) return false; write(edit.backspace()) }
            AndroidKey.ESCAPE -> close()
            AndroidKey.DPAD_DOWN -> return move(across)
            AndroidKey.DPAD_UP -> return move(-across)
            AndroidKey.DPAD_RIGHT -> return if (across > 1 || single) move(1) else moveCaret(true)
            AndroidKey.DPAD_LEFT -> return if (across > 1 || single) move(-1) else moveCaret(false)
            AndroidKey.TAB -> return move(1)
            AndroidKey.PAGE_DOWN -> return move(page())
            AndroidKey.PAGE_UP -> return move(-page())
            AndroidKey.MOVE_HOME -> return reach(0)
            AndroidKey.MOVE_END -> return reach(items.size - 1)
        }
        return true
    }

    private fun refuse() { performHapticFeedback(HapticFeedbackConstants.REJECT, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }

    /** As many as are in sight at once, less a row to keep one's place by. */
    private fun page(): Int {
        val row = list.getChildAt(0)?.height?.takeIf { it > 0 } ?: return across
        return across * ((scroll.height - scroll.paddingBottom) / row - 1).coerceAtLeast(1)
    }

    private fun move(by: Int): Boolean {
        if (items.isEmpty()) return false
        val last = items.size - 1
        return reach(when {
            lit < 0 -> 0
            by <= -across && lit + by < 0 -> lit % across
            by >= across && lit + by > last -> if (lit / across == last / across) lit else last
            else -> (lit + by).coerceIn(0, last)
        })
    }

    /** Lights it, in sight. */
    private fun reach(at: Int): Boolean {
        val moves = at != lit && at in items.indices
        light(at)
        if (!compact) items.getOrNull(at)?.let { item ->
            generateSequence(item) { it.parent as? View }.firstOrNull { it.parent === list }?.let(scroll::show)
        }
        return moves
    }

    private fun light(at: Int) {
        items.getOrNull(lit)?.let { look(it, false) }
        lit = at
        items.getOrNull(at)?.let { look(it, true) }
        for ((i, item) in items.withIndex()) item.visibility = if (single && i != at) GONE else VISIBLE
    }

    private fun changeTo(to: TextEdit) {
        val before = some
        val q = to.text
        if (q == query) { edit = to; return refreshField() }
        edit = to
        fill()
        scroll.toTop()
        // Said once, by the key that led nowhere.
        if (before && !some && q.isNotBlank()) refuse()
    }

    /** Shows what there is now, with number [at] lit. */
    fun fill(at: Int = 0) {
        compact = strips
        idle = false
        some = show(asked)
        if (landed.isNotEmpty() && query == landed && (!some || !tells(landed))) { idle = true; some = show(asked) }
        if (compact && !single && !fits()) { compact = false; show(asked) }
        shape()
        light(if (offers || asked.isNotEmpty()) at.coerceIn(0, maxOf(0, items.size - 1)) else -1)
        nothing.text = if (query.isBlank()) none else "Nothing like it"
        nothing.visibility = if (some) GONE else VISIBLE
        refreshField()
    }

    private fun refreshField() = field.show(edit, typing, some, listening && typing, told)

    protected fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object { const val APPEAR_MS = 150L; val SPACES = Regex("\\s+") }
}
