package com.example.deskpad

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import com.example.deskpad.core.DockApps
import com.example.deskpad.core.DockLayout
import com.example.deskpad.core.Place
import kotlin.math.hypot

/**
 * Apps to open on the monitor, and where to put the window in front. Works like the Mac's Dock: hold an icon
 * to drag it. Dropped on the Dock it is pinned there; dragged off, it is removed. The [selector] lists
 * every app, and icons can be dragged from there too.
 */
@SuppressLint("ViewConstructor")
class DockPanel(
    context: Context,
    private val surface: LivingSurface,
    private val catalog: AppCatalog,
    private val prefs: SharedPreferences,
    private val onOpen: (id: String) -> Boolean,
    private val onPlace: (Place) -> Unit,
    private val say: (String) -> Unit,
) : LinearLayout(context) {

    val selector = AppSelector(context, catalog, ::open) { lift(it, fromDock = false) }
    private val row = DockRow(context, { if (!selector.isShown) openSelector() }, ::open) { lift(it, fromDock = true) }

    private var dock: DockApps
        get() = DockApps.load(prefs.getString(PREF, "").orEmpty())
        set(value) = prefs.edit().putString(PREF, value.save()).apply()

    init {
        orientation = VERTICAL
        setBackgroundColor(Look.PANEL_BG)
        isClickable = true // so a tap between buttons doesn't click on the monitor
        clipChildren = false
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(68)))
        addView(LinearLayout(context).apply {
            addView(place(R.drawable.ic_window_left, "Left half", Place.LEFT), cell())
            addView(place(R.drawable.ic_window_full, "Full screen", Place.FULL), cell())
            addView(place(R.drawable.ic_window_right, "Right half", Place.RIGHT), cell())
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(52)))
        arrange()
    }

    fun refresh() = catalog.refresh {
        if (catalog.apps.isEmpty()) return@refresh
        dock = dock.only(catalog.apps.map { it.id }.toSet())
        arrange()
        if (selector.isShown) selector.fill()
    }

    fun openSelector() = selector.open(height)

    private fun open(app: AppCatalog.App) {
        if (!onOpen(app.id)) return
        dock = dock.opened(app.id)
        selector.close()
        arrange()
    }

    /** Shows the Dock as it is, or as it would be with [dragged] lifted and a gap at [gap]. */
    private fun arrange(dragged: String? = null, gap: Int? = null) {
        val byId = catalog.apps.associateBy { it.id }
        val pinned: MutableList<AppCatalog.App?> = (dock.pinned - setOfNotNull(dragged)).mapNotNull { byId[it] }.toMutableList()
        if (gap != null) pinned.add(gap, null)
        while (pinned.size < DockApps.PLACES) pinned.add(null)
        val widthDp = resources.configuration.screenWidthDp - 2f * SIDE_DP
        val recent = (dock.recent - setOfNotNull(dragged)).mapNotNull { byId[it] }.take(DockLayout.recentRoom(widthDp, pinned.size))
        row.show(pinned, recent, gap)
    }

    // ---- dragging ----

    private fun lift(app: AppCatalog.App, fromDock: Boolean) {
        val size = dp(DockRow.ICON_DP) * 1.25f
        val ghost = ImageView(context).apply { setImageDrawable(app.icon); layout(0, 0, size.toInt(), size.toInt()) }
        surface.overlay.add(ghost)
        val room = !dock.remove(app.id).full
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var from: Pair<Float, Float>? = null
        var moved = false
        var gap: Int? = if (fromDock) dock.pinned.indexOf(app.id).takeIf { it >= 0 } else null
        arrange(app.id, gap)

        surface.takeTouch { e, done ->
            val start = from ?: Pair(e.x, e.y).also { from = it }
            if (hypot(e.x - start.first, e.y - start.second) > slop) moved = true
            val over = e.y >= top - dp(12)
            // Above the finger, so it can be seen.
            ghost.translationX = e.x - size / 2
            ghost.translationY = e.y - size * 0.9f
            ghost.alpha = if (over || !fromDock) 1f else 0.5f // off the Dock: about to be removed
            if (moved) {
                val at = if (over && room) spot(e.x, app.id) else null
                if (at != gap) {
                    gap = at
                    arrange(app.id, gap)
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                }
            }
            if (done) {
                val at = gap
                when {
                    !moved || e.actionMasked == MotionEvent.ACTION_CANCEL -> Unit
                    over && at != null -> dock = dock.pin(app.id, at)
                    over -> say("The Dock holds ${DockApps.MAX_PINNED} apps. Drag one off first")
                    fromDock -> dock = dock.remove(app.id)
                }
                surface.overlay.remove(ghost)
                arrange()
            }
        }
    }

    /** Which place among the pinned icons, leaving out the dragged one, [x] points at. */
    private fun spot(x: Float, dragged: String): Int {
        val others = (dock.pinned - dragged).size
        val places = maxOf(others, DockApps.PLACES)
        val shown = DockLayout(row.width.toFloat(), resources.displayMetrics.density, places, (row.plan.centers.size - places).coerceAtLeast(0))
        return shown.centers.take(others).count { it < x - row.left }
    }

    private fun place(icon: Int, label: String, place: Place) = ImageButton(context).apply {
        setImageResource(icon); setColorFilter(Look.TEXT); contentDescription = label; isFocusable = false
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(12).toFloat() }
        setOnClickListener { onPlace(place) }
    }

    private fun cell() = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(3); marginEnd = dp(3) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREF = "dock_apps"
        const val SIDE_DP = 8
    }
}
