package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.omarchehab.topcase.core.DockLayout

/** The Dock's icons. They glide to their places and sizes when one comes, goes or moves. An open app has a bar under it. */
@SuppressLint("ViewConstructor")
class DockRow(
    context: Context,
    private val onAdd: () -> Unit,
    private val onOpen: (AppCatalog.App) -> Unit,
    private val onLift: (AppCatalog.App, View) -> Unit,
    private val isOpen: (id: String) -> Boolean,
) : FrameLayout(context) {

    /** [tile] has the size of the icons; a recent app's [image] is smaller, inside a [frame]. The [bar] is under an app that is open. */
    private class Cell(val view: FrameLayout, val tile: FrameLayout, val image: ImageView, val frame: View?, val bar: View?)

    private val cells = HashMap<String, Cell>()
    private val outlines = ArrayList<Cell>() // of empty places
    val line = View(context).apply { setBackgroundColor(Look.ENGAGED); alpha = 0f }
    private var pinned = emptyList<AppCatalog.App?>()
    private var recent = emptyList<AppCatalog.App?>()
    var gap: Int? = null
        private set
    private var held: String? = null
    private var kept = 0
    var plan = DockLayout(0f, 1f, 0, 0)
        private set

    init {
        clipChildren = false
        addView(line, LayoutParams(dp(1), dp(30), Gravity.CENTER_VERTICAL))
    }

    /**
     * A null in [pinned] is an empty place, outlined unless it is the one at [gap], held open for the dragged
     * icon. A null in [recent] is also held open. [held] is the icon being dragged or landing, which appears
     * and disappears at once since its double is over it. The first [kept] places are never outlined.
     */
    fun show(pinned: List<AppCatalog.App?>, recent: List<AppCatalog.App?>, gap: Int?, held: String?, kept: Int) {
        this.kept = kept; this.pinned = pinned; this.recent = recent; this.gap = gap; this.held = held
        arrange(animate = isLaidOut && width > 0)
    }

    /** How many slots there are for pinned icons. */
    val slots get() = pinned.size

    val tiles: List<View> get() = (cells.values + outlines.filter { it.view.isClickable }).filter { it.view.alpha > 0 }.map { it.tile }

    fun holds(v: View) = v.parent === this

    /** The middle of an app's place, if it is on the Dock. */
    fun placeOf(id: String) = (pinned + recent).indexOfFirst { it?.id == id }.takeIf { it >= 0 }?.let { plan.centers[it] }

    /** How large an app's icon is there. */
    fun scaleOf(id: String) = plan.scale * if (recent.any { it?.id == id }) INSET else 1f

    /** Out of sight while its double glides here. */
    fun hide(id: String) { cells[id]?.image?.alpha = 0f }
    fun unhide(id: String) { cells[id]?.image?.alpha = 1f }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        arrange(animate = false)
    }

    /** Shows which apps are open now. */
    fun mark() {
        for ((id, cell) in cells) {
            val open = isOpen(id)
            if (cell.view.isActivated == open) continue
            cell.view.isActivated = open
            cell.view.stateDescription = if (open) "Open" else null
            cell.bar?.animate()?.alpha(if (open) 1f else 0f)?.setDuration(MOVE_MS)?.start()
        }
    }

    private fun arrange(animate: Boolean) {
        val density = resources.displayMetrics.density
        // In a low row the icons leave room for their bars.
        val largest = if (height == 0) Float.MAX_VALUE else (height / density - 2 * (BAR_GAP_DP + BAR_DP + 1)) / ICON_DP
        plan = DockLayout(width.toFloat(), density, pinned.size, recent.size, largest)
        val apps = pinned + recent
        val ids = apps.mapNotNull { it?.id }.toSet()
        for (id in cells.keys - ids) cells.remove(id)!!.view.let { v ->
            v.isClickable = false
            if (id == held) { v.animate().cancel(); v.alpha = 0f; v.post { removeView(v) } } // still handling its touch
            else if (animate) v.animate().alpha(0f).setDuration(MOVE_MS).withEndAction { removeView(v) }.start() else removeView(v)
        }
        for ((i, app) in apps.withIndex()) {
            if (app == null) continue
            val inset = i >= pinned.size
            val known = cells[app.id]
            val cell = known ?: make(app).also { cells[app.id] = it }
            val x = widen(cell, i)
            if (known == null) {
                cell.view.translationX = x; cell.view.alpha = if (app.id == held) 1f else 0f
                cell.tile.scaleX = plan.scale; cell.tile.scaleY = plan.scale
                cell.bar?.translationY = barAt()
                frame(cell, inset, 0)
            }
            settle(cell, x, 1f, animate)
            frame(cell, inset, if (animate) MOVE_MS else 0)
        }
        val empty = pinned.indices.filter { pinned[it] == null && it != gap && it >= kept }
        while (outlines.size < empty.size) outlines += makeOutline()
        for ((n, cell) in outlines.withIndex()) {
            val i = empty.getOrNull(n)
            cell.view.isClickable = i != null
            cell.view.importantForAccessibility = if (i != null) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (i == null) { settle(cell, cell.view.translationX, 0f, animate); continue }
            val x = widen(cell, i)
            if (cell.view.alpha == 0f) cell.view.translationX = x
            settle(cell, x, 0.45f, animate)
        }
        val at = plan.divider
        if (at != null && line.alpha == 0f) line.translationX = at
        mark()
        line.animate().alpha(if (at == null) 0f else 1f).translationX(at ?: line.translationX).setDuration(if (animate) MOVE_MS else 0).start()
    }

    /** Gives [cell] all the room of place [i] to press. Returns where it goes. */
    private fun widen(cell: Cell, i: Int): Float {
        val w = plan.pitch.toInt()
        val p = cell.view.layoutParams
        if (p.width != w) { cell.view.translationX += (p.width - w) / 2f; p.width = w; cell.view.layoutParams = p }
        return plan.centers[i] - w / 2f
    }

    private fun frame(cell: Cell, inset: Boolean, ms: Long) {
        val size = if (inset) INSET else 1f; val alpha = if (inset) 1f else 0f
        val frame = cell.frame ?: return
        frame.animate().cancel()
        if (ms == 0L) { frame.alpha = alpha; cell.image.scaleX = size; cell.image.scaleY = size; return }
        frame.animate().alpha(alpha).setDuration(ms).start()
        cell.image.animate().scaleX(size).scaleY(size).setDuration(ms).setInterpolator(EASE).start()
    }

    /** Below the icon's frame, whatever its size now. */
    private fun barAt() = (ICON_DP / 2f * plan.scale + BAR_GAP_DP + BAR_DP / 2f) * resources.displayMetrics.density

    private fun settle(cell: Cell, x: Float, alpha: Float, animate: Boolean) {
        val ms = if (animate) MOVE_MS else 0
        cell.view.animate().cancel(); cell.tile.animate().cancel(); cell.image.animate().cancel()
        if (ms == 0L) {
            cell.view.translationX = x; cell.view.alpha = alpha
            cell.tile.scaleX = plan.scale; cell.tile.scaleY = plan.scale
            cell.bar?.translationY = barAt()
            return
        }
        cell.view.animate().translationX(x).alpha(alpha).setDuration(ms).setInterpolator(EASE).start()
        cell.tile.animate().scaleX(plan.scale).scaleY(plan.scale).setDuration(ms).setInterpolator(EASE).start()
        cell.bar?.translationY = barAt()
    }

    private fun makeOutline(): Cell {
        val image = ImageView(context).apply {
            setImageResource(R.drawable.ic_add); setColorFilter(Look.MUTED); scaleType = ImageView.ScaleType.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1) + 1, Look.MUTED, dp(4).toFloat(), dp(4).toFloat())
            }
        }
        val tile = tile(image)
        val view = FrameLayout(context).apply {
            clipChildren = false; contentDescription = "Add an application"; alpha = 0f
            addView(tile, LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER))
            setOnClickListener { onAdd() }
        }
        addView(view, 0, LayoutParams(dp(CELL_DP), LayoutParams.MATCH_PARENT))
        return Cell(view, tile, image, null, null)
    }

    private fun make(app: AppCatalog.App): Cell {
        val image = ImageView(context).apply { setImageDrawable(app.icon) }
        val frame = View(context).apply {
            background = GradientDrawable().apply { cornerRadius = dp(13).toFloat(); setStroke(dp(1) + 1, Look.ENGAGED) }
        }
        val tile = tile(frame, image)
        val bar = View(context).apply { alpha = 0f; background = GradientDrawable().apply { setColor(Look.TEXT); cornerRadius = dp(BAR_DP).toFloat() } }
        val view = FrameLayout(context).apply {
            clipChildren = false; contentDescription = app.label
            addView(tile, LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER))
            addView(bar, LayoutParams(dp(BAR_WIDTH_DP), dp(BAR_DP), Gravity.CENTER))
            setOnClickListener { onOpen(app) }
            isHapticFeedbackEnabled = false // the lift has its own
            setOnLongClickListener { onLift(app, it); true }
        }
        addView(view, LayoutParams(dp(CELL_DP), LayoutParams.MATCH_PARENT))
        return Cell(view, tile, image, frame, bar)
    }

    private fun tile(vararg parts: View) = FrameLayout(context).apply { for (p in parts) addView(p, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val ICON_DP = 46
        private const val CELL_DP = 54 // until it has a place
        private const val INSET = 0.72f
        // As in Android's taskbar, where it is 12 by 2 under an icon of 40.
        private const val BAR_WIDTH_DP = 14
        private const val BAR_DP = 2
        private const val BAR_GAP_DP = 3
        const val MOVE_MS = 220L
        val EASE = DecelerateInterpolator(2f) // off at once, so icons make way without lagging behind the finger
    }
}
