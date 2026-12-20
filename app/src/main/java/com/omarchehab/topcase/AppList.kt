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
import com.omarchehab.topcase.core.Find
import com.omarchehab.topcase.core.Found
import com.omarchehab.topcase.core.Screen

/** Every app. Tap to open, hold to drag onto the Dock, which comes back for that. */
@SuppressLint("ViewConstructor")
class AppList(
    context: Context,
    private val catalog: AppCatalog,
    private val find: (String) -> List<Found>,
    private val onOpen: (AppCatalog.App, purposes: Set<String>) -> Unit,
    private val onLift: (AppCatalog.App, View) -> Unit,
    ask: (Screen.Event) -> Unit,
) : Finder(context, Find.APPS, "Applications", "", ask) {

    private var apps = emptyList<Pair<AppCatalog.App, Set<String>>>() // each with what it was found to be for
    private var shown: Any? = null // what the list holds, when that is every app

    override fun empty() { shown = null; super.empty() }

    override fun take(at: Int) { apps.getOrNull(at)?.let { (app, purposes) -> onOpen(app, purposes) } }

    override val across get() = (room / dp(CELL_DP)).coerceAtLeast(3)

    override val offers get() = false // all of them are no answer

    override fun look(item: View, lit: Boolean) {
        item.background = if (lit) GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(DockPanel.ROUND_DP).toFloat() } else null
        ((item as LinearLayout).getChildAt(1) as TextView).setTextColor(if (lit) Look.TEXT else Look.MUTED)
    }

    override fun show(query: String): Boolean {
        val byId = catalog.apps.associateBy { it.id }
        val columns = across
        val now = if (query.isEmpty()) catalog.apps to columns else null
        apps = if (query.isEmpty()) catalog.apps.map { it to emptySet() } else find(query).mapNotNull { f -> byId[f.id]?.let { it to f.purposes } }
        if (now != null && now == shown) return true
        shown = now
        list.removeAllViews(); items.clear()
        for (some in apps.chunked(columns)) list.addView(LinearLayout(context).apply {
            for ((app, purposes) in some) tile(app, purposes).let { addView(it, cell()); items += it }
            repeat(columns - some.size) { addView(View(context), cell()) }
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(ROW_DP)))
        return apps.isNotEmpty() || query.isEmpty()
    }

    private fun tile(app: AppCatalog.App, purposes: Set<String>) = LinearLayout(context).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER; contentDescription = app.label
        addView(ImageView(context).apply { setImageDrawable(app.icon) }, LayoutParams(dp(48), dp(48)))
        addView(TextView(context).apply {
            text = app.label; setTextColor(Look.MUTED); textSize = 12f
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
