package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.omarchehab.topcase.core.Found

/** Every app. Tap to open, hold to drag onto the Dock, which comes back for that. */
@SuppressLint("ViewConstructor")
class AppList(
    context: Context,
    private val catalog: AppCatalog,
    private val find: (String) -> List<Found>,
    private val onOpen: (AppCatalog.App, purposes: Set<String>) -> Unit,
    private val onLift: (AppCatalog.App, View) -> Unit,
    onChange: (Finder) -> Unit,
) : Finder(context, "Applications", "", onChange) {

    private var found = emptyList<Pair<AppCatalog.App, Found>>()
    private var shown: Any? = null // what the list holds, when that is every app

    override fun close() { shown = null; super.close() }

    override fun take() { found.firstOrNull()?.let { (app, why) -> onOpen(app, why.purposes) } }

    override fun show(query: String): Boolean {
        val byId = catalog.apps.associateBy { it.id }
        found = if (query.isEmpty()) emptyList() else find(query).mapNotNull { f -> byId[f.id]?.let { it to f } }
        val columns = (room / dp(CELL_DP)).coerceAtLeast(3)
        val now = if (query.isEmpty()) catalog.apps to columns else null
        val apps = if (query.isEmpty()) catalog.apps.map { it to emptySet<String>() } else found.map { (app, f) -> app to f.purposes }
        if (now != null && now == shown) return true
        shown = now
        list.removeAllViews()
        for (some in apps.chunked(columns)) list.addView(LinearLayout(context).apply {
            for ((app, purposes) in some) addView(tile(app, purposes, first = app === found.firstOrNull()?.first), cell())
            repeat(columns - some.size) { addView(View(context), cell()) }
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(ROW_DP)))
        return apps.isNotEmpty() || query.isEmpty()
    }

    /** The [first] one found is lit: it is what Enter opens. */
    private fun tile(app: AppCatalog.App, purposes: Set<String>, first: Boolean) = LinearLayout(context).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER; contentDescription = app.label
        if (first) background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(DockPanel.ROUND_DP).toFloat() }
        addView(ImageView(context).apply { setImageDrawable(app.icon) }, LayoutParams(dp(48), dp(48)))
        addView(TextView(context).apply {
            text = app.label; setTextColor(if (first) Look.TEXT else Look.MUTED); textSize = 12f
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setOnClickListener { onOpen(app, purposes) }
        isHapticFeedbackEnabled = false // the lift has its own
        setOnLongClickListener { onLift(app, it); true }
    }

    private fun cell() = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)

    private companion object { const val ROW_DP = 92; const val CELL_DP = 68 }
}
