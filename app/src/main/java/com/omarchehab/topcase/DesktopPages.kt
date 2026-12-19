package com.omarchehab.topcase

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.omarchehab.topcase.core.Area
import com.omarchehab.topcase.core.Page

/** Reads what scrolls in the windows on the monitor. Takes the apps a moment, so not on the main thread. */
object DesktopPages {
    private const val MAX_MS = 300L
    private const val MAX_NODES = 1500

    fun of(windows: List<AccessibilityWindowInfo>): List<Page> {
        val deadline = SystemClock.uptimeMillis() + MAX_MS
        var left = MAX_NODES
        fun visit(n: AccessibilityNodeInfo, out: MutableList<Area>) {
            if (left-- <= 0 || SystemClock.uptimeMillis() > deadline || !n.isVisibleToUser) return
            if (n.isScrollable && !sideways(n)) out += area(n::getBoundsInScreen)
            for (i in 0 until n.childCount) n.getChild(i)?.let { visit(it, out) }
        }
        return windows.filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY } // the pointer
            .map { w -> Page(area(w::getBoundsInScreen), w.isFocused, ArrayList<Area>().also { out -> w.root?.let { visit(it, out) } }) }
    }

    private fun sideways(n: AccessibilityNodeInfo): Boolean {
        val can = n.actionList.map { it.id }
        fun any(vararg ids: Int) = ids.any { it in can }
        return any(android.R.id.accessibilityActionScrollLeft, android.R.id.accessibilityActionScrollRight) &&
            !any(android.R.id.accessibilityActionScrollUp, android.R.id.accessibilityActionScrollDown)
    }

    private fun area(bounds: (Rect) -> Unit) = Rect().also(bounds).let { Area(it.left, it.top, it.right, it.bottom) }
}
