package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Found

/**
 * Every app, over the whole screen above the Dock. Tap to open, hold to drag onto the Dock. Its title is also where
 * a search is typed: press it, or pull the list down, and the keys come up in place of the Dock.
 */
@SuppressLint("ViewConstructor")
class AppList(
    context: Context,
    private val catalog: AppCatalog,
    private val find: (String) -> List<Found>,
    private val onOpen: (AppCatalog.App, purposes: Set<String>) -> Unit,
    private val onLift: (AppCatalog.App, View) -> Unit,
    private val onTyping: (Boolean) -> Unit,
) : LinearLayout(context) {

    private val list = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = RowScroll(context, dp(ROW_DP)).apply { isFocusable = false; clipToPadding = false; addView(list); onPull = ::pulled }
    private val back = ImageButton(context).apply {
        setImageResource(R.drawable.ic_back); setColorFilter(Look.MUTED)
        background = null; isFocusable = false
        setOnClickListener { back() }
    }
    private val title = TextView(context).apply { textSize = 16f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.START }
    private val caret = View(context).apply { setBackgroundColor(Look.TEXT) }
    private val glass = ImageView(context).apply { setImageResource(R.drawable.ic_search); setColorFilter(Look.MUTED) }

    /** What is searched for; null while not searching. */
    private var query: String? = null
    private var found = emptyList<Pair<AppCatalog.App, Found>>()
    private var all: List<AppCatalog.App>? = null // what the list holds, when that is every app

    /** The keys are up, and type here. */
    var typing = false
        private set

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true
        setBackgroundColor(Look.PAD_BG)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(10)) // the back arrow is where the menu icon was
            addView(back, LayoutParams(dp(48), dp(48)))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; contentDescription = "Search"
                setPadding(dp(6), 0, dp(12), 0)
                addView(title, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, 0f))
                addView(caret, LayoutParams(dp(2), dp(22)).apply { marginStart = dp(1) })
                addView(View(context), LayoutParams(0, 0, 1f))
                addView(glass, LayoutParams(dp(24), dp(24)))
                setOnClickListener { search() }
            }, LayoutParams(0, dp(48), 1f))
        })
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        refreshTitle()
    }

    /** [covered]: height of the Dock, which lies over the bottom of this. */
    fun open(covered: Int) {
        cover(covered)
        fill()
        scroll.toTop()
        visibility = VISIBLE
    }

    fun cover(height: Int) = scroll.setPadding(dp(8), 0, dp(8), height + dp(8))

    fun close() { visibility = GONE; endSearch(); list.removeAllViews(); all = null }

    /** Out of the search first, then out of the list. */
    fun back() { if (query == null) close() else { endSearch(); fill(); scroll.toTop() } }

    // ---- search ----

    private fun search() {
        if (typing) return
        typing = true
        onTyping(true)
        if (query == null) changeTo("") else refreshTitle()
    }

    private fun pulled() {
        if (typing) return
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        search()
    }

    /** Puts the keys away and keeps what was found, e.g. to drag one of them to the Dock. */
    fun stopTyping() {
        if (!typing) return
        typing = false
        refreshTitle()
        onTyping(false)
    }

    private fun endSearch() {
        query = null; found = emptyList()
        stopTyping()
        refreshTitle()
    }

    fun type(c: Char) { if (c != ' ' || !query.isNullOrEmpty()) changeTo(query.orEmpty() + c) }

    /** Enter opens the first app; backspace with nothing left to erase ends the search. */
    fun press(keyCode: Int, repeat: Boolean) {
        val q = query.orEmpty()
        when (keyCode) {
            AndroidKey.ENTER -> found.firstOrNull()?.let { (app, why) -> onOpen(app, why.purposes) }
            AndroidKey.DEL -> if (q.isNotEmpty()) changeTo(q.dropLast(1)) else if (!repeat) back()
        }
    }

    private fun changeTo(q: String) {
        val some = found.isNotEmpty()
        query = q
        fill()
        scroll.toTop()
        // Said once, by the key that led nowhere. The empty list says the rest.
        if (some && found.isEmpty() && q.isNotBlank()) performHapticFeedback(HapticFeedbackConstants.REJECT, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    private fun refreshTitle() {
        title.text = query ?: "Applications"
        title.setTextColor(if (!query.isNullOrBlank() && found.isEmpty()) Look.MUTED else Look.TEXT)
        caret.visibility = if (typing) VISIBLE else GONE
        glass.visibility = if (typing) GONE else VISIBLE
        back.contentDescription = if (query == null) "Close applications" else "Close search"
    }

    fun fill() {
        val q = query.orEmpty()
        val byId = catalog.apps.associateBy { it.id }
        found = if (q.isBlank()) emptyList() else find(q).mapNotNull { f -> byId[f.id]?.let { it to f } }
        refreshTitle()
        if (q.isBlank() && all === catalog.apps) return // beginning a search changes nothing yet
        all = catalog.apps.takeIf { q.isBlank() }
        list.removeAllViews()
        val columns = if (resources.configuration.screenWidthDp > 600) 8 else 5
        val shown = if (q.isBlank()) catalog.apps.map { it to emptySet<String>() } else found.map { (app, f) -> app to f.purposes }
        for (apps in shown.chunked(columns)) list.addView(LinearLayout(context).apply {
            for ((app, purposes) in apps) addView(tile(app, purposes, first = app === found.firstOrNull()?.first), cell())
            repeat(columns - apps.size) { addView(View(context), cell()) }
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(ROW_DP)))
    }

    /** The [first] one found is lit: it is what Enter opens. */
    private fun tile(app: AppCatalog.App, purposes: Set<String>, first: Boolean) = LinearLayout(context).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER; contentDescription = app.label
        if (first) background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(16).toFloat() }
        addView(ImageView(context).apply { setImageDrawable(app.icon) }, LayoutParams(dp(48), dp(48)))
        addView(TextView(context).apply {
            text = app.label; setTextColor(if (first) Look.TEXT else Look.MUTED); textSize = 11f
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setOnClickListener { onOpen(app, purposes) }
        isHapticFeedbackEnabled = false // the lift has its own
        setOnLongClickListener { onLift(app, it); true }
    }

    private fun cell() = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object { const val ROW_DP = 92 }
}
