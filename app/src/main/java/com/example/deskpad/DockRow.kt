package com.example.deskpad

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.example.deskpad.core.DockLayout

/** The Dock's icons. They glide to their places and sizes when one comes, goes or moves. */
@SuppressLint("ViewConstructor")
class DockRow(
    context: Context,
    private val onOpen: (AppCatalog.App) -> Unit,
    private val onLift: (AppCatalog.App) -> Unit,
) : FrameLayout(context) {

    private class Cell(val view: FrameLayout, val image: ImageView)

    private val cells = HashMap<String, Cell>()
    private val line = View(context).apply { setBackgroundColor(Look.ENGAGED); alpha = 0f }
    private var pinned = emptyList<AppCatalog.App?>()
    private var recent = emptyList<AppCatalog.App>()
    var plan = DockLayout(0f, 1f, 0, 0)
        private set

    init {
        clipChildren = false
        addView(line, LayoutParams(dp(1), dp(30), Gravity.CENTER_VERTICAL))
    }

    /** A null in [pinned] is a gap held open for the icon being dragged. */
    fun show(pinned: List<AppCatalog.App?>, recent: List<AppCatalog.App>) {
        this.pinned = pinned; this.recent = recent
        arrange(animate = isLaidOut && width > 0)
    }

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
            if (animate) v.animate().alpha(0f).setDuration(MOVE_MS).withEndAction { removeView(v) }.start() else removeView(v)
        }
        for ((i, app) in apps.withIndex()) {
            if (app == null) continue
            val x = plan.centers[i] - dp(CELL_DP) / 2f
            val known = cells[app.id]
            val cell = known ?: make(app).also { cells[app.id] = it; it.view.translationX = x; it.view.alpha = 0f }
            cell.image.setImageDrawable(app.icon)
            if (animate) {
                cell.view.animate().translationX(x).alpha(1f).setDuration(MOVE_MS).start()
                cell.image.animate().scaleX(plan.scale).scaleY(plan.scale).setDuration(MOVE_MS).start()
            } else {
                cell.view.animate().cancel(); cell.image.animate().cancel()
                cell.view.translationX = x; cell.view.alpha = 1f
                cell.image.scaleX = plan.scale; cell.image.scaleY = plan.scale
            }
        }
        val at = plan.divider
        if (at != null && line.alpha == 0f) line.translationX = at
        line.animate().alpha(if (at == null) 0f else 1f).translationX(at ?: line.translationX).setDuration(if (animate) MOVE_MS else 0).start()
    }

    private fun make(app: AppCatalog.App): Cell {
        val image = ImageView(context)
        val view = FrameLayout(context).apply {
            clipChildren = false; contentDescription = app.label
            addView(image, LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER))
            setOnClickListener { onOpen(app) }
            setOnLongClickListener { onLift(app); true }
        }
        addView(view, LayoutParams(dp(CELL_DP), LayoutParams.MATCH_PARENT))
        return Cell(view, image)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val ICON_DP = 46
        private const val CELL_DP = 54
        private const val MOVE_MS = 180L
    }
}
