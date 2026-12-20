package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Where a search is typed with Topcase's own keys, the same everywhere: the magnifier, the words and, with any, "Clear". */
@SuppressLint("ViewConstructor")
class SearchField(context: Context, onClear: () -> Unit) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val words = Words(context)
    private val clear = ImageButton(context).apply {
        setImageResource(R.drawable.ic_close); setColorFilter(Look.MUTED); contentDescription = "Clear"
        background = null; isFocusable = false
        setOnClickListener { onClear() }
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        contentDescription = "Search"
        val side = (48 * density).toInt()
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_search); setColorFilter(Look.MUTED); scaleType = ImageView.ScaleType.CENTER }, LayoutParams(side, side))
        addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(clear, LayoutParams(side, side))
    }

    /** [query] is null while not searching, then [title] shows. [typing]: the keys type here. [found]: something matches. */
    fun show(query: String?, typing: Boolean, found: Boolean, title: String = "") {
        words.text = query?.ifEmpty { "Search" } ?: title
        words.setTextColor(if (query == "" || query != null && !found) Look.MUTED else Look.TEXT)
        words.caret = if (!typing) null else query.isNullOrEmpty()
        clear.visibility = if (query.isNullOrEmpty()) GONE else VISIBLE
    }

    @SuppressLint("AppCompatCustomView")
    private inner class Words(context: Context) : TextView(context) {
        private val ink = Paint().apply { color = Look.CLICKING }

        /** Before the words, or after them; null for none. */
        var caret: Boolean? = null
            set(value) { field = value; invalidate() }

        init {
            textSize = 16f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.START
            setPadding((4 * density).toInt(), 0, (6 * density).toInt(), 0) // room for the caret on either side
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val lines = layout ?: return
            val w = 2 * density
            val x = if (caret ?: return) 0f else (totalPaddingLeft + lines.getLineWidth(0) + density).coerceAtMost(width - w)
            canvas.drawRect(x, totalPaddingTop.toFloat(), x + w, (height - totalPaddingBottom).toFloat(), ink)
        }
    }
}
