package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.text.TextUtils
import android.widget.TextView

/** Where a search is typed. */
@SuppressLint("ViewConstructor")
class SearchField(context: Context, name: String, onClear: () -> Unit) : TextBox(context, R.drawable.ic_search, name, onClear) {

    private val words = Words(context)

    init { hold(words) }

    /** [typing]: the keys type here. [found]: something matches. */
    fun show(query: String, typing: Boolean, found: Boolean, listening: Boolean) {
        waits(words, listening)
        words.text = query
        words.setTextColor(if (found) Look.TEXT else Look.MUTED)
        words.inUse = typing
        clearable = query.isNotEmpty()
    }

    @SuppressLint("AppCompatCustomView")
    private inner class Words(context: Context) : TextView(context) {
        var inUse = false
            set(value) { field = value; invalidate() }

        init { isSingleLine = true; ellipsize = TextUtils.TruncateAt.START }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (inUse) drawCaret(canvas, this, (layout ?: return).getLineWidth(0) + density)
        }
    }
}
