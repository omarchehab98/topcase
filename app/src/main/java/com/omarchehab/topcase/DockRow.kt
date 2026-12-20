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

/** The Dock's icons. They glide to their places and sizes when one comes, goes or moves. */
@SuppressLint("ViewConstructor")
class DockRow(
    context: Context,
    private val onAdd: () -> Unit,
    private val onOpen: (AppCatalog.App) -> Unit,
    private val onLift: (AppCatalog.App, View) -> Unit,
) : FrameLayout(context) {

    private class Cell(val view: FrameLayout, val image: ImageView)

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

    val tiles: List<View> get() = (cells.values + outlines.filter { it.view.isClickable }).filter { it.view.alpha > 0 }.map { it.image }

    fun holds(v: View) = v.parent === this

    /** The middle of an app's place, if it is on the Dock. */
    fun placeOf(id: String) = (pinned + recent).indexOfFirst { it?.id == id }.takeIf { it >= 0 }?.let { plan.centers[it] }

    /** Out of sight while its double glides here. */
    fun hide(id: String) { cells[id]?.image?.alpha = 0f }
    fun unhide(id: String) { cells[id]?.image?.alpha = 1f }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        arrange(animate = false)
    }

    private fun arrange(animate: Boolean) {
        plan = DockLayout(width.toFloat(), resources.displayMetrics.density, pinned.size, recent.size)
        val apps = pinned + recent
        val ids = apps.mapNotNull { it?.id }.toSet()
        for (id in cells.keys - ids) cells.remove(id)!!.view.let { v ->
            v.isClickable = false
            if (id == held) { v.animate().cancel(); v.alpha = 0f; v.post { removeView(v) } } // still handling its touch
            else if (animate) v.animate().alpha(0f).setDuration(MOVE_MS).withEndAction { removeView(v) }.start() else removeView(v)
        }
        for ((i, app) in apps.withIndex()) {
            if (app == null) continue
            val x = plan.centers[i] - dp(CELL_DP) / 2f
            val known = cells[app.id]
            val cell = known ?: make(app).also { cells[app.id] = it; 
                it.view.translationX = x; it.view.alpha = if (app.id == held) 1f else 0f
                it.image.scaleX = plan.scale; it.image.scaleY = plan.scale
            }
            settle(cell, x, 1f, animate)
        }
        val empty = pinned.indices.filter { pinned[it] == null && it != gap && it >= kept }
        while (outlines.size < empty.size) outlines += makeOutline()
        for ((n, cell) in outlines.withIndex()) {
            val i = empty.getOrNull(n)
            cell.view.isClickable = i != null
            cell.view.importantForAccessibility = if (i != null) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (i == null) { settle(cell, cell.view.translationX, 0f, animate); continue }
            val x = plan.centers[i] - dp(CELL_DP) / 2f
            if (cell.view.alpha == 0f) cell.view.translationX = x
            settle(cell, x, 0.45f, animate)
        }
        val at = plan.divider
        if (at != null && line.alpha == 0f) line.translationX = at
        line.animate().alpha(if (at == null) 0f else 1f).translationX(at ?: line.translationX).setDuration(if (animate) MOVE_MS else 0).start()
    }

    private fun settle(cell: Cell, x: Float, alpha: Float, animate: Boolean) {
        val ms = if (animate) MOVE_MS else 0
        cell.view.animate().cancel(); cell.image.animate().cancel()
        if (ms == 0L) {
            cell.view.translationX = x; cell.view.alpha = alpha
            cell.image.scaleX = plan.scale; cell.image.scaleY = plan.scale
            return
        }
        cell.view.animate().translationX(x).alpha(alpha).setDuration(ms).setInterpolator(EASE).start()
        cell.image.animate().scaleX(plan.scale).scaleY(plan.scale).setDuration(ms).setInterpolator(EASE).start()
    }

    private fun makeOutline(): Cell {
        val image = ImageView(context).apply {
            setImageResource(R.drawable.ic_add); setColorFilter(Look.MUTED); scaleType = ImageView.ScaleType.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1) + 1, Look.MUTED, dp(4).toFloat(), dp(4).toFloat())
            }
        }
        val view = FrameLayout(context).apply {
            clipChildren = false; contentDescription = "Add an application"; alpha = 0f
            addView(image, LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER))
            setOnClickListener { onAdd() }
        }
        addView(view, 0, LayoutParams(dp(CELL_DP), LayoutParams.MATCH_PARENT))
        return Cell(view, image)
    }

    private fun make(app: AppCatalog.App): Cell {
        val image = ImageView(context).apply { setImageDrawable(app.icon) }
        val view = FrameLayout(context).apply {
            clipChildren = false; contentDescription = app.label
            addView(image, LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER))
            setOnClickListener { onOpen(app) }
            isHapticFeedbackEnabled = false // the lift has its own
            setOnLongClickListener { onLift(app, it); true }
        }
        addView(view, LayoutParams(dp(CELL_DP), LayoutParams.MATCH_PARENT))
        return Cell(view, image)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val ICON_DP = 46
        private const val CELL_DP = 54
        const val MOVE_MS = 220L
        val EASE = DecelerateInterpolator(2f) // off at once, so icons make way without lagging behind the finger
    }
}
