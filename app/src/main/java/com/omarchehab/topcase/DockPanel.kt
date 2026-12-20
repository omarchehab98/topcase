package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import com.omarchehab.topcase.core.AppUse
import com.omarchehab.topcase.core.DockApps
import com.omarchehab.topcase.core.DockLayout
import com.omarchehab.topcase.core.Place
import com.omarchehab.topcase.core.Reorder
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Apps to open on the monitor, and where to put the window in front. Works like the Mac's Dock: hold an icon
 * for its [menu], or to drag it. Dropped on the Dock it is pinned there; dragged off, it is removed. The
 * [appList] lists every app, and icons can be dragged from there too.
 */
@SuppressLint("ViewConstructor")
class DockPanel(
    context: Context,
    private val surface: LivingSurface,
    private val catalog: AppCatalog,
    private val prefs: SharedPreferences,
    private val onOpen: (id: String) -> Boolean,
    private val isOpen: (id: String) -> Boolean,
    private val onQuit: (id: String) -> Unit,
    private val onPlace: (Place) -> Unit,
    private val onTyping: (Boolean) -> Unit,
    private val onFull: () -> Unit,
    header: View,
    private val clips: View,
) : LinearLayout(context) {

    val appList: AppList = AppList(context, catalog, { catalog.search.find(it, use, System.currentTimeMillis()) }, ::open, ::liftFound, onTyping)
    val menu = DockMenu(context)
    private val row = DockRow(context, { if (!appList.isShown) openAppList() }, { open(it) }, ::lift)

    private val places = LinearLayout(context)
    private val wide = resources.configuration.screenWidthDp > 600 // room for the header beside the icons
    private val single = Look.onSide(resources.configuration) // everything in one row
    private val placesDp = if (resources.configuration.screenWidthDp < 700) 104 else 150 // its window buttons, after the first two tools

    private val onRead = { changed() }

    private var dock: DockApps
        get() = DockApps.load(prefs.getString(PREF, "").orEmpty())
        set(value) = prefs.edit().putString(PREF, value.save()).apply()

    /** Puts the apps opened most first in a search. */
    private var use = AppUse.load(prefs.getString(PREF_USE, "").orEmpty())
        set(value) { field = value; prefs.edit().putString(PREF_USE, value.save()).apply() }

    init {
        orientation = VERTICAL
        setBackgroundColor(Look.PANEL_BG)
        isClickable = true // so a tap between buttons doesn't click on the monitor
        clipChildren = false
        if (!wide) addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val high = dp(if (single) SINGLE_DP else ROW_DP)
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, high))
        if (wide) addView(header, LayoutParams(LayoutParams.MATCH_PARENT, high).apply { topMargin = -high })
        addView(places.apply {
            addView(place(R.drawable.ic_window_left, "Left", Place.LEFT), cell())
            addView(place(R.drawable.ic_window_full, "Center", Place.CENTER), cell())
            addView(place(R.drawable.ic_window_right, "Right", Place.RIGHT), cell())
        }, if (single) LayoutParams(dp(placesDp), dp(TOOL_DP)).apply { setMargins(dp(2 * TOOL_DP), -(high + dp(TOOL_DP)) / 2, 0, (high - dp(TOOL_DP)) / 2) }
        else LayoutParams(LayoutParams.MATCH_PARENT, dp(PLACES_DP)))
        if (!wide) addView(clips, LayoutParams(LayoutParams.MATCH_PARENT, dp(ROW_DP + PLACES_DP)).apply { topMargin = -dp(ROW_DP + PLACES_DP) })
        catalog.onChanged = onRead
        changed()
        row.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ -> if (r - l != oldR - oldL) post { if (!dragging) arrange() } }
    }

    /** In one row the icons are between the buttons: in the middle of the phone, unless six of them need more. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (single) (row.layoutParams as LayoutParams).apply {
            val room = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            leftMargin = dp(2 * TOOL_DP + placesDp)
            rightMargin = (room - leftMargin - dp((DockApps.MAX_PINNED * DockLayout.PITCH).toInt())).coerceIn(dp(2 * TOOL_DP), leftMargin)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** The catalog outlives the screen. */
    fun release() { if (catalog.onChanged === onRead) catalog.onChanged = {} }

    fun refresh() = dock.let { catalog.refresh(it.pinned + it.recent) }

    private fun changed() {
        if (catalog.apps.isNotEmpty()) {
            val installed = catalog.apps.map { it.id }.toSet()
            dock = dock.only(installed)
            use = use.only(installed)
        }
        if (!dragging && landing == null) arrange()
        if (appList.isShown) appList.fill()
    }

    val divider get() = row.line

    /** All the icons, empty places and window buttons. */
    val tiles get() = row.tiles + List(places.childCount, places::getChildAt)

    /** The clipboard in place of what it covers. */
    fun showClips(show: Boolean) {
        row.visibility = if (show) INVISIBLE else VISIBLE
        places.visibility = if (show && (single || clips.parent === this)) INVISIBLE else VISIBLE
    }

    fun openAppList() {
        // The Dock may only just have been shown, and not have its height yet.
        measure(MeasureSpec.makeMeasureSpec(surface.width, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        appList.open(measuredHeight)
    }

    private fun open(app: AppCatalog.App, purposes: Set<String> = emptySet()) {
        if (!onOpen(app.id)) return
        dock = dock.opened(app.id)
        use = use.opened(app.id, purposes, System.currentTimeMillis())
        appList.close()
        arrange()
    }

    /**
     * Shows the Dock as it is or, while [held] is dragged, as it would be: with a gap among the pinned ones at
     * [gap], or where a recent one was if [home].
     */
    private fun arrange(held: String? = null, gap: Int? = null, home: Boolean = false) {
        // Until the apps are read, theirs are places kept free. An outline would say that nothing was ever there.
        val reading = catalog.apps.isEmpty()
        val lifted = held.takeIf { gap != null || home || dragging }
        val pinned: MutableList<AppCatalog.App?> = (dock.pinned - setOfNotNull(lifted)).map(catalog::app).filter { it != null || reading }.toMutableList()
        val kept = if (reading) pinned.size else 0
        if (gap != null) pinned.add(gap.coerceAtMost(pinned.size), null)
        while (pinned.size < DockApps.SLOTS) pinned.add(null)
        val widthDp = if (row.width > 0) row.width / resources.displayMetrics.density else resources.configuration.screenWidthDp - 2f * SIDE_DP
        val recent = dock.recent.filter { (reading || catalog.app(it) != null) && (it != lifted || home) }
            .take(DockLayout.recentRoom(widthDp, pinned.size)).map { if (it == lifted) null else catalog.app(it) }
        row.show(pinned, recent, gap, held, kept)
    }

    // ---- holding an icon ----

    private var dragging = false
    private var landing: (() -> Unit)? = null

    /** The Dock comes back from under the keys, to drop the icon on. */
    private fun liftFound(app: AppCatalog.App, from: View) { appList.stopTyping(); lift(app, from) }

    /**
     * Picks an icon up. From the Dock its actions open too: let go to use them, or move on to drag it. The icon
     * stays where the finger took hold of it, and the others make way as its middle reaches their places.
     */
    private fun lift(app: AppCatalog.App, from: View) {
        landing?.invoke()
        menu.close()
        val fromDock = row.holds(from)
        val size = dp(DockRow.ICON_DP).toFloat()
        val scale = if (fromDock) row.plan.scale else 1f
        val at = IntArray(2).also(from::getLocationInWindow); val origin = IntArray(2).also(surface::getLocationInWindow)
        val middleX = at[0] - origin[0] + from.width / 2f
        val middleY = at[1] - origin[1] + (if (fromDock) from.height / 2f else from.height * 0.38f)
        val icon = ImageView(context).apply {
            setImageDrawable(app.icon); layout(0, 0, size.toInt(), size.toInt())
            translationX = middleX - size / 2; translationY = middleY - size / 2
            scaleX = scale; scaleY = scale
        }
        surface.overlay.add(icon)
        icon.animate().scaleX(scale * LIFTED).scaleY(scale * LIFTED).setDuration(120).start()
        from.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)

        val wasPinned = dock.pinned.indexOf(app.id).takeIf { it >= 0 }
        val isRecent = fromDock && wasPinned == null
        val others = (dock.pinned - app.id).size
        val room = others < DockApps.MAX_PINNED
        var gap = if (fromDock) wasPinned else null
        var home = isRecent
        dragging = true
        arrange(if (fromDock) app.id else null, gap, home)
        val actions = if (fromDock) actions(app) else emptyList()
        if (actions.isNotEmpty()) menu.open(app.label, actions, middleX, middleY - size * scale / 2)

        val slop = ViewConfiguration.get(context).scaledTouchSlop
        val sx = surface.fingerX; val sy = surface.fingerY
        var moved = false
        var reorder: Reorder? = null
        var entered = fromDock
        // Fingers hide the icons, so it can be held well above them. Only far up is it taken off.
        val above = minOf(dp(FAR_DP), top / 2)
        surface.takeTouch { e, done ->
            if (!moved && hypot(e.x - sx, e.y - sy) > slop) { moved = true; menu.close() }
            val x = middleX + e.x - sx; val y = middleY + e.y - sy
            icon.translationX = x - size / 2; icon.translationY = y - size / 2
            val over = y >= top - (if (entered) above else dp(16))
            if (over) entered = true
            if (moved) {
                icon.alpha = if (over || !fromDock) 1f else 0.5f // off the Dock: about to be removed
                val line = row.plan.divider
                val back = over && isRecent && line != null && x - row.left > line
                val inRow = x - row.left
                val to = if (!over || !room || back) { reorder = null; null } else {
                    val now = reorder ?: (gap?.let { Reorder(middleX - row.left, it) } ?: Reorder(inRow, spot(inRow, others))).also { reorder = it }
                    now.slot = now.slot.coerceAtMost(others)
                    if (gap != null) now.moveTo(inRow, row.plan.centers.take(row.slots)).coerceAtMost(others) else now.slot
                }
                if (to != gap || back != home) {
                    if (to != null) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                    gap = to; home = back
                    arrange(app.id, gap, home)
                }
            }
            if (done) {
                dragging = false
                val to = gap
                val canceled = !moved || e.actionMasked == MotionEvent.ACTION_CANCEL
                when {
                    canceled || home -> Unit
                    to != null -> dock = dock.pin(app.id, to)
                    over -> onFull()
                    fromDock -> dock = dock.remove(app.id)
                }
                land(app.id, icon, size, toDock = fromDock || to != null && !canceled)
            }
        }
    }

    /** The icon glides to its place on the Dock, or fades if it has none. */
    private fun land(id: String, icon: ImageView, size: Float, toDock: Boolean) {
        arrange(id)
        val place = if (toDock) row.placeOf(id) else null
        if (toDock) row.hide(id)
        val end = { if (landing != null) { landing = null; icon.animate().cancel(); surface.overlay.remove(icon); row.unhide(id) } }
        landing = end
        val a = icon.animate().setDuration(DockRow.MOVE_MS).setInterpolator(DockRow.EASE).withEndAction(end)
        if (place == null) a.alpha(0f).scaleX(0.6f).scaleY(0.6f)
        else a.alpha(1f).scaleX(row.plan.scale).scaleY(row.plan.scale)
            .translationX(left + row.left + place - size / 2).translationY(top + row.top + row.height / 2f - size / 2)
        a.start()
    }

    /** Where an icon arriving at [x] goes among the pinned ones, as they are shown now. */
    private fun spot(x: Float, others: Int): Int {
        val places = row.plan.centers.take(row.slots)
        val showsGap = row.gap != null || others < DockApps.SLOTS
        val i = if (showsGap) places.indices.minByOrNull { abs(places[it] - x) } ?: 0 else places.count { it < x }
        return i.coerceAtMost(others)
    }

    private fun actions(app: AppCatalog.App) = buildList {
        if (isOpen(app.id)) add(DockMenu.Item(R.drawable.ic_close, "Quit") { onQuit(app.id) })
        if (app.id in dock.pinned) add(DockMenu.Item(R.drawable.ic_remove, "Unpin") { dock = dock.unpin(app.id); arrange() })
        else if (!dock.full) add(DockMenu.Item(R.drawable.ic_add, "Pin") { dock = dock.pin(app.id, dock.pinned.size); arrange() })
    }

    private fun place(icon: Int, label: String, place: Place) = ImageButton(context).apply {
        setImageResource(icon); setColorFilter(Look.TEXT); contentDescription = label; isFocusable = false
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = dp(ROUND_DP).toFloat() }
        setOnClickListener { onPlace(place) }
    }

    private fun cell() = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(3); marginEnd = dp(3) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREF = "dock_apps"
        private const val PREF_USE = "app_use"
        private const val LIFTED = 1.15f
        private const val FAR_DP = 150
        private const val ROW_DP = 68
        private const val PLACES_DP = 52
        private const val SINGLE_DP = 58
        private const val TOOL_DP = 48
        const val SIDE_DP = 8
        const val ROUND_DP = 12
    }
}
