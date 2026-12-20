package com.omarchehab.topcase.core

/** Something on the monitor that scrolls up and down, or a window. */
data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    operator fun contains(p: Point) = p.x >= left && p.x < right && p.y >= top && p.y < bottom
    val size get() = (right - left).toLong() * (bottom - top)
    val middle get() = Point((left + right) / 2f, (top + bottom) / 2f)
}

/** A window and what scrolls in it. */
data class Page(val window: Area, val focused: Boolean, val scrolls: List<Area>)

/** Where one finger scrolls in reader mode. Pure. */
object ScrollPicker {
    /** The pointer's place if something there scrolls, else the middle of the largest part that scrolls: in the window it is on, or else in the one in front. [pages] go from front to back. */
    fun at(pointer: Point, pages: List<Page>): Point {
        val under = pages.firstOrNull { pointer in it.window }
        if (under != null && under.scrolls.any { pointer in it }) return pointer
        if (under != null && under.scrolls.isNotEmpty()) return under.scrolls.maxBy { it.size }.middle
        val able = pages.filter { it.scrolls.isNotEmpty() }
        val front = able.firstOrNull { it.focused } ?: able.firstOrNull() ?: return pointer
        return front.scrolls.maxBy { it.size }.middle
    }
}
