package com.omarchehab.topcase.core

/**
 * Which apps have a window on the monitor. Android doesn't report windows that are fully covered, so one that
 * disappears counts as open while others cover the place where it was. Minimized looks like closed.
 */
class OpenApps {
    private var known = emptyMap<String, List<DeskWindow>>()

    /** [windows] is everything reported on the monitor, without the home screen, which lies behind it all. */
    fun see(windows: List<DeskWindow>) {
        val now = windows.filter { it.app.isNotEmpty() && it.app != WindowPicker.SYSTEM_UI }.groupBy { it.app }
        known = known.filter { (app, was) -> app !in now && was.any { covered(it, windows) } } + now
    }

    operator fun contains(app: String) = app in known

    fun clear() { known = emptyMap() }

    private class Area(val l: Int, val t: Int, val r: Int, val b: Int)

    private fun covered(w: DeskWindow, by: List<DeskWindow>): Boolean {
        var left = listOf(Area(w.left, w.top, w.right, w.bottom))
        for (c in by) left = left.flatMap { a ->
            if (c.right <= a.l || c.left >= a.r || c.bottom <= a.t || c.top >= a.b) return@flatMap listOf(a)
            val t = maxOf(a.t, c.top); val b = minOf(a.b, c.bottom)
            listOf(Area(a.l, a.t, a.r, t), Area(a.l, b, a.r, a.b), Area(a.l, t, c.left, b), Area(c.right, t, a.r, b))
                .filter { it.r > it.l && it.b > it.t }
        }
        return left.isEmpty()
    }
}
