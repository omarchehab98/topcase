package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.omarchehab.topcase.core.DeskWindow
import com.omarchehab.topcase.core.Place
import com.omarchehab.topcase.core.WindowPicker

/**
 * Moves windows on the monitor. Android has no call for moving another app's window, but the title bar it
 * draws has accessibility actions for it (Android 16). Where those are missing, this does what a hand
 * would: drag the title bar to the side of the screen, or press its maximize button.
 */
class DesktopWindows(
    private val service: AccessibilityService,
    private val drag: (displayId: Int, fromX: Float, fromY: Float, toX: Float, toY: Float) -> Unit,
) {
    /** Returns whether there was a window to move. */
    fun place(displayId: Int, width: Int, place: Place): Boolean {
        val windows = service.windowsOnAllDisplays.get(displayId).orEmpty()
        val r = Rect()
        val front = WindowPicker.front(describe(windows)) ?: return false
        val bar = parts(windows, front)

        for (n in bar) {
            // The title bar's own actions, always in this order. Ids of Android's standard ones start differently.
            val own = n.actionList.filter { it.id ushr 24 == 0x7f && it.label != null }
            if (own.size != 3) continue
            val action = when (place) {
                Place.LEFT -> own.firstOrNull { "left" in it.label.toString().lowercase() } ?: own[0]
                Place.RIGHT -> own.firstOrNull { "right" in it.label.toString().lowercase() } ?: own[1]
                Place.FULL -> own[2]
            }
            // Android does it but answers false. Trying anything else would undo it: full screen is a toggle.
            n.performAction(action.id)
            return true
        }

        val buttons = bar.filter { it.isClickable }.sortedBy { it.getBoundsInScreen(r); r.left }
        if (place == Place.FULL) {
            val maximize = buttons.lastOrNull { it.isLongClickable } ?: return false
            return maximize.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        // Grab it in the widest gap between its buttons.
        val t = front.titleBar
        val edges = buttons.map { b -> Rect().also(b::getBoundsInScreen) }.map { it.left to it.right }
        val gaps = (listOf(t.left to t.left) + edges + listOf(t.right to t.right)).zipWithNext { a, b -> a.second to b.first }
        val (from, to) = gaps.maxBy { it.second - it.first }
        val y = (t.top + t.bottom) / 2f
        drag(displayId, (from + to) / 2f, y, if (place == Place.LEFT) 1f else width - 1f, y + t.bottom - t.top)
        return true
    }

    /** Closes an app's windows with their close button. False if none is in sight: covered ones aren't reported. */
    fun close(displayId: Int, app: String): Boolean {
        val windows = service.windowsOnAllDisplays.get(displayId).orEmpty()
        val r = Rect()
        var closed = false
        for (w in WindowPicker.titled(describe(windows)).filter { it.window.app == app }) {
            val buttons = parts(windows, w).filter { it.isClickable }.sortedBy { it.getBoundsInScreen(r); r.left }
            // It comes after maximize, the only one that can be held.
            val maximize = buttons.indexOfLast { it.isLongClickable }
            val close = if (maximize >= 0) buttons.getOrNull(maximize + 1) else null
            if (close != null) { close.performAction(AccessibilityNodeInfo.ACTION_CLICK); closed = true }
        }
        return closed
    }

    /** Everything reported on a display, front to back. */
    fun on(displayId: Int) = describe(service.windowsOnAllDisplays.get(displayId).orEmpty())

    private fun describe(windows: List<AccessibilityWindowInfo>) = windows.map { w ->
        val r = Rect().also(w::getBoundsInScreen)
        DeskWindow(w.id, w.root?.packageName?.toString().orEmpty(), r.left, r.top, r.right, r.bottom)
    }

    private fun parts(windows: List<AccessibilityWindowInfo>, w: WindowPicker.Titled) = ArrayList<AccessibilityNodeInfo>().also { out ->
        windows.first { it.id == w.titleBar.id }.root?.let { collect(it, out) }
    }

    private fun collect(n: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        out += n
        for (i in 0 until n.childCount) n.getChild(i)?.let { collect(it, out) }
    }
}
