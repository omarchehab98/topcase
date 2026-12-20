package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.omarchehab.topcase.core.Find
import com.omarchehab.topcase.core.Screen

/**
 * What was copied, the one used last first. Tap to paste, hold for more. The arrows go through them one by one, above the
 * trackpad, and a search lists what it finds, there too while it is short. Each keeps its number.
 */
@SuppressLint("ViewConstructor")
class ClipList(
    context: Context,
    /** What matches a search, newest first; all of it for an empty one. */
    private val clips: (query: String) -> List<String>,
    private val onPaste: (String) -> Unit,
    private val onHold: (String, View) -> Unit,
    ask: (Screen.Event) -> Unit,
) : Finder(context, Find.CLIPS, "Clipboard", "Text you copy or cut here is kept here", ask) {

    private var found = emptyList<String>()

    override val strips get() = true

    private var touched = false
    private var due = false

    /** A row being touched stays, or the touch would be lost. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) touched = true
        val took = super.dispatchTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            touched = false
            if (due) post(::renew) // a click comes after this
        }
        return took
    }

    /** The clips have changed. */
    fun renew() {
        due = touched
        if (!due && isOpen) fill()
    }

    /** [delete]s one and stays where it was, so several can go one after the other. */
    fun lose(delete: () -> Unit) {
        val at = lit
        delete()
        fill(at)
    }

    override fun take(at: Int) { found.getOrNull(at)?.let(onPaste) }

    override fun look(item: View, lit: Boolean) {
        item.background = GradientDrawable().apply { setColor(if (lit) Look.KEY_BG else Look.SPECIAL_BG); cornerRadius = dp(DockPanel.ROUND_DP).toFloat() }
        ((item as LinearLayout).getChildAt(1) as TextView).setTextColor(if (lit) Look.TEXT else Look.MUTED)
    }

    override fun show(query: String): Boolean {
        val all = clips("")
        found = if (query.isEmpty()) all else clips(query)
        list.removeAllViews(); items.clear()
        val words = query.split(' ').filter { it.isNotEmpty() }
        for (clip in found) row(clip, (all.indexOf(clip) + 1).let { if (single) "$it / ${all.size}" else "$it" }, words).let { list.addView(it); items += it }
        return found.isNotEmpty()
    }

    /** A clip pasted into the draft comes along as itself, when another is wanted. */
    override fun tells(words: String) = found.any { it.trim().replace(Regex("\\s+"), " ") != words }

    private fun row(clip: String, number: String, words: List<String>) = LinearLayout(context).apply {
        gravity = Gravity.TOP
        setPadding(dp(12), dp(14), dp(12), dp(14))
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_clipboard); setColorFilter(Look.MUTED) }, LayoutParams(dp(20), dp(20)))
        addView(small(excerpt(clip, words), Look.TEXT).apply {
            if (single) setLines(STRIP_LINES) else maxLines = if (compact) STRIP_LINES else LINES // the trackpad below stays where it is
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.MONOSPACE // so it isn't taken for one of Topcase's own words
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(12), dp(2), dp(12), 0) })
        addView(small(number, Look.MUTED), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        look(this, lit = false)
        setOnClickListener { onPaste(clip) }
        isHapticFeedbackEnabled = false // the menu has its own
        setOnLongClickListener { onHold(clip, it); true }
    }

    private fun small(words: CharSequence, color: Int) = TextView(context).apply { text = words; setTextColor(color); textSize = 12f; includeFontPadding = false }

    /** The beginning, or the part around what was searched for, marked. */
    private fun excerpt(clip: String, words: List<String>): CharSequence {
        val text = clip.trim()
        val at = words.map { text.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0
        val from = if (at > BEFORE) at - BEFORE / 2 else 0
        val shown = (if (from > 0) "…" else "") + text.substring(from, minOf(text.length, from + LONGEST))
        return SpannableString(shown).apply {
            for (w in words) shown.indexOf(w, ignoreCase = true).let { if (it >= 0) setSpan(BackgroundColorSpan(Look.ENGAGED), it, it + w.length, 0) }
        }
    }

    private companion object {
        const val LINES = 4
        const val STRIP_LINES = 2
        const val LONGEST = 600
        const val BEFORE = 60
    }
}
