package com.example.deskpad

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.deskpad.core.DockApps
import com.example.deskpad.core.Place

/**
 * Apps to open on the monitor, and where to put the window in front. The window row stays at the bottom and
 * the list of all apps grows upwards, so nothing under a thumb moves.
 */
@SuppressLint("ViewConstructor")
class DockPanel(
    context: Context,
    private val catalog: AppCatalog,
    private val prefs: SharedPreferences,
    private val onOpen: (id: String) -> Boolean,
    private val onPlace: (Place) -> Unit,
) : LinearLayout(context) {

    private val all = ScrollView(context).apply { visibility = GONE; isFocusable = false }
    private val row = LinearLayout(context)
    private lateinit var allButton: ImageButton

    private var dock: DockApps
        get() = DockApps.load(prefs.getString(PREF, "").orEmpty())
        set(value) = prefs.edit().putString(PREF, value.save()).apply()

    init {
        orientation = VERTICAL
        setBackgroundColor(Look.PANEL_BG)
        isClickable = true // so a tap between buttons doesn't click on the monitor
        addView(all, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(64)))
        addView(LinearLayout(context).apply {
            addView(place(R.drawable.ic_window_left, "Left half", Place.LEFT), cell())
            addView(place(R.drawable.ic_window_full, "Full screen", Place.FULL), cell())
            addView(place(R.drawable.ic_window_right, "Right half", Place.RIGHT), cell())
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(52)))
        fill()
    }

    fun refresh() = catalog.refresh {
        var d = dock.only(catalog.apps.map { it.id }.toSet())
        if (d.slots.isEmpty()) d = DockApps(catalog.everyday().take(DockApps.SIZE))
        dock = d
        fill()
    }

    fun closeAll() = showAll(false)

    private fun fill() {
        row.removeAllViews()
        val byId = catalog.apps.associateBy { it.id }
        val slots = dock.slots.mapNotNull { byId[it] }
        for (app in slots) row.addView(ImageButton(context).apply {
            setImageDrawable(app.icon); contentDescription = app.label
            scaleType = ImageView.ScaleType.FIT_CENTER; background = null; isFocusable = false
            setPadding(0, dp(9), 0, dp(9))
            setOnClickListener { open(app.id) }
        }, cell())
        repeat(DockApps.SIZE - slots.size) { row.addView(View(context), cell()) } // so places don't shift as it fills
        allButton = ImageButton(context).apply {
            background = null; isFocusable = false
            setOnClickListener { showAll(all.visibility != VISIBLE) }
        }
        row.addView(allButton, cell())
        showAll(all.visibility == VISIBLE)
    }

    private fun showAll(show: Boolean) {
        all.visibility = if (show) VISIBLE else GONE
        allButton.setImageResource(if (show) R.drawable.ic_down else R.drawable.ic_apps)
        allButton.setColorFilter(if (show) Look.TEXT else Look.MUTED)
        allButton.contentDescription = if (show) "Fewer apps" else "All apps"
        all.removeAllViews()
        if (!show) return
        val columns = if (resources.configuration.screenWidthDp > 600) 8 else 5
        val list = LinearLayout(context).apply { orientation = VERTICAL }
        val rows = catalog.apps.chunked(columns)
        for (apps in rows) list.addView(LinearLayout(context).apply {
            for (app in apps) addView(tile(app), cell())
            repeat(columns - apps.size) { addView(View(context), cell()) }
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(TILE_DP)))
        all.addView(list)
        val room = resources.configuration.screenHeightDp * 0.45f
        all.layoutParams.height = dp(minOf(rows.size * TILE_DP, room.toInt()))
        all.scrollTo(0, 0)
    }

    private fun tile(app: AppCatalog.App) = LinearLayout(context).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER; contentDescription = app.label
        addView(ImageView(context).apply { setImageDrawable(app.icon) }, LayoutParams(dp(44), dp(44)))
        addView(TextView(context).apply {
            text = app.label; setTextColor(Look.MUTED); textSize = 11f
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setOnClickListener { open(app.id) }
    }

    private fun open(id: String) {
        if (!onOpen(id)) return
        dock = dock.opened(id)
        all.visibility = GONE
        fill()
    }

    private fun place(icon: Int, label: String, place: Place) = ImageButton(context).apply {
        setImageResource(icon); setColorFilter(Look.TEXT); contentDescription = label; isFocusable = false
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(12).toFloat() }
        setOnClickListener { onPlace(place) }
    }

    private fun cell() = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(3); marginEnd = dp(3) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val PREF = "dock_apps"
        const val TILE_DP = 84
    }
}
