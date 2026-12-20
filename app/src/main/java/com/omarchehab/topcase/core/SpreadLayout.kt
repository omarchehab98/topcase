package com.omarchehab.topcase.core

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** A place on the monitor. */
data class Pane(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2

    fun contains(p: Point) = p.x in left..right && p.y in top..bottom

    /** [t] of the way to [to]. */
    fun towards(to: Pane, t: Float) = Pane(left + (to.left - left) * t, top + (to.top - top) * t, right + (to.right - right) * t, bottom + (to.bottom - bottom) * t)
}

/**
 * Where windows go to be seen all at once: side by side, as large as fits, each in its own shape. Those that were
 * at the top or the left stay there, so their ways hardly cross.
 */
object SpreadLayout {
    /** [below] is room under each for its name. The places are in the order of [windows]. */
    fun of(windows: List<Pane>, width: Float, height: Float, gap: Float, below: Float): List<Pane> {
        val n = windows.size
        if (n == 0) return emptyList()
        // As many to a row as makes them largest.
        val cols = (1..n).maxBy { c -> windows.sumOf { (scale(it, width, height, gap, below, c, rows(n, c)) * it.width).toDouble() } }
        val rows = rows(n, cols)
        val cellW = (width - gap * (cols + 1)) / cols
        val cellH = (height - gap * (rows + 1)) / rows
        val places = arrayOfNulls<Pane>(n)
        windows.indices.sortedBy { windows[it].y }.chunked(cols).forEachIndexed { r, row ->
            val start = (width - row.size * cellW - (row.size - 1) * gap) / 2
            row.sortedBy { windows[it].x }.forEachIndexed { c, i ->
                val w = windows[i]; val s = scale(w, width, height, gap, below, cols, rows)
                val x = start + c * (cellW + gap) + cellW / 2
                val y = gap + r * (cellH + gap) + (cellH - below) / 2
                places[i] = Pane(x - w.width * s / 2, y - w.height * s / 2, x + w.width * s / 2, y + w.height * s / 2)
            }
        }
        return places.map { it!! }
    }

    private fun rows(n: Int, cols: Int) = ceil(n / cols.toFloat()).toInt()

    private fun scale(w: Pane, width: Float, height: Float, gap: Float, below: Float, cols: Int, rows: Int) = min(
        min((width - gap * (cols + 1)) / cols / max(w.width, 1f), ((height - gap * (rows + 1)) / rows - below) / max(w.height, 1f)), LARGEST,
    ).coerceAtLeast(0.02f)

    private const val LARGEST = 0.6f // so that even one window is seen to step back
}
