package com.omarchehab.topcase.core

/**
 * Which apps have a window on the monitor. Android doesn't report windows that are fully covered, so one that
 * disappears counts as open while others cover the place where it was. Minimized looks like closed.
 * The window buttons go by it too: an app that opens over the whole screen still has its neighbors behind it.
 */
class OpenApps {
    private var known = emptyMap<String, List<DeskWindow>>()

    /** [windows] is everything reported on the monitor, without the home screen, which lies behind it all. */
    fun see(windows: List<DeskWindow>) {
        val now = windows.filter { it.app.isNotEmpty() && it.app != WindowPicker.SYSTEM_UI }.groupBy { it.app }
        known = now + known.filter { (app, was) -> app !in now && was.any { covered(it, windows) } }
    }

    /** One window of each, front to back as far as that is known. */
    val windows get() = known.values.map { all -> all.maxBy { (it.right - it.left) * (it.bottom - it.top) } }

    operator fun contains(app: String) = app in known

    /** The windows of other apps than these in [sight], where they were last seen. The latest seen come first. */
    fun behind(sight: List<DeskWindow>): List<DeskWindow> =
        sight.mapTo(HashSet()) { it.app }.let { apps -> known.filterKeys { it !in apps }.values.flatten() }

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
