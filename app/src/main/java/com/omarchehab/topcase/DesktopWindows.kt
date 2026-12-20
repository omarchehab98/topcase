package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.omarchehab.topcase.core.DeskWindow
import com.omarchehab.topcase.core.DisplayInfo
import com.omarchehab.topcase.core.Place
import com.omarchehab.topcase.core.Tiling
import com.omarchehab.topcase.core.Width
import com.omarchehab.topcase.core.WindowPicker
import kotlin.math.roundToInt

/**
 * Moves windows on the monitor. Android has no call for moving another app's window, but the title bar it
 * draws has accessibility actions for it (Android 16). Where those are missing, this does what a hand
 * would: drag the title bar to the side of the screen, or press its maximize button.
 *
 * Those know only halves and full screen. For other widths it drags the window's bottom corners, the only part
 * of its border that takes touch. Each step waits for the last and goes by where the window really is.
 */
class DesktopWindows(
    private val service: AccessibilityService,
    private val drag: (displayId: Int, fromX: Float, fromY: Float, toX: Float, toY: Float, ms: Long, done: (Boolean) -> Unit) -> Unit,
    private val aside: (Runnable) -> Unit,
    /** The windows that those in sight cover. Android doesn't report them. */
    private val behind: (sight: List<DeskWindow>) -> List<DeskWindow>,
    /** After each step: the width gone for and the one it has, in percent of the monitor. 0 if that can't be told. */
    private val onStep: (place: Place, asked: Int, got: Int) -> Unit = { _, _, _ -> },
) {
    private val main = Handler(Looper.getMainLooper())
    private var move: Move? = null

    /** The window in front, or of the app just [opened] once it is. */
    fun meant(displayId: Int, opened: String?) = WindowPicker.meant(on(displayId), opened)

    /** Goes straight to where this many [presses] lead. Returns whether there was a window to move. */
    fun place(monitor: DisplayInfo, place: Place, presses: Int = 1): Boolean {
        val now = move
        if (now != null && SystemClock.uptimeMillis() - now.startedMs < STALE_MS) { now.press(place, presses); return true }
        val windows = WindowPicker.titled(on(monitor.id))
        val front = windows.firstOrNull() ?: return false
        val sight = windows.map { it.window }
        val to = Tiling(monitor.width, monitor.height).goal(front.window, place, sight + behind(sight), presses)
        return Move(monitor, place, front.window).also { move = it }.go(windows, to)
    }

    /** One press of a window button, carried through. It ends early if its window is no longer in front. */
    private inner class Move(private val monitor: DisplayInfo, private val place: Place, private val from: DeskWindow) {
        val startedMs = SystemClock.uptimeMillis()
        private var then: Place? = null // pressed meanwhile
        private var presses = 0
        private val tiling = Tiling(monitor.width, monitor.height)
        private var asked = 0

        fun press(place: Place, times: Int) {
            presses = if (place == then) presses + times else times
            then = place
        }

        /** [windows] are those with a title bar, the one to move first. */
        fun go(windows: List<WindowPicker.Titled>, to: Tiling.Goal): Boolean {
            val w = windows[0].window
            val snaps = to.step == place.steps[0]
            asked = ((to.right - to.left) * 100f / monitor.width).roundToInt()
            if (snaps && tiling.isThere(w, to)) { end(); return true } // full screen is a toggle
            if (!snaps && !tiling.isAt(w, place)) { // it has to be there before it can be sized
                if (!snap(monitor.id, monitor.width, place)) { failed(); return false }
                settle(w, { tiling.isThere(it, tiling.goal(place, place.steps[0])) }) { now ->
                    if (tiling.same(now[0].window, w)) end() // it won't go there
                    else dragEdges(now, to, 0, tiling.isJoined(now[0].window, now.map { it.window }, place))
                }
                return true
            }
            if (!snaps) { dragEdges(windows, to, 0, tiling.isJoined(w, windows.map { it.window }, place)); return true }
            if (!snap(monitor.id, monitor.width, place)) { failed(); return false }
            settle(w, { tiling.isThere(it, to) }) { arrived(it, to) }
            return true
        }

        /** Full screen parts a window from the one it is joined to. A big jump to look at, so only where its edge won't give. */
        private fun part(w: DeskWindow, to: Tiling.Goal) {
            if (!snap(monitor.id, monitor.width, Place.CENTER)) return failed()
            settle(w, { tiling.isThere(it, tiling.goal(Place.CENTER, Width.FULL)) }) {
                if (tiling.same(it[0].window, w)) end() else dragEdges(it, to, 0, false)
            }
        }

        private fun dragEdges(windows: List<WindowPicker.Titled>, to: Tiling.Goal, moved: Int, joined: Boolean) {
            val (w, bar) = windows[0]
            val edge = tiling.edge(w, place, to, moved) ?: return arrived(windows, to)
            val inside = (bar.bottom - bar.top) / 5f // about 8dp; the corner reaches 22dp into the window
            val at = if (edge.left) w.left else w.right
            val x = if (edge.left) at + inside else at - inside
            val y = w.bottom - inside
            drag(monitor.id, x, y, x + edge.to - at, y, EDGE_MS) { whole ->
                if (!whole) failed() else settle(w, { tiling.isThere(it, edge) }) { now ->
                    // The first edge didn't give, so the second won't either.
                    if (!tiling.same(now[0].window, w) || moved > 0) dragEdges(now, to, moved + 1, joined)
                    else if (joined) part(now[0].window, to) else arrived(now, to)
                }
            }
        }

        private fun arrived(windows: List<WindowPicker.Titled>, to: Tiling.Goal) {
            val w = windows[0].window
            val wider = if (to.step != null && tiling.same(w, from)) tiling.instead(w, place, to.step) else null
            if (wider != null) go(windows, tiling.goal(place, wider)) else end()
        }

        /**
         * Waits until the window has stopped changing, or clearly isn't going to. Android tells its place late: just
         * after a move it can stand still at one it has already left. So that is only believed at once where the window
         * [isThere]; anywhere else it has to stay a while.
         */
        private fun settle(before: DeskWindow, isThere: (DeskWindow) -> Boolean, next: (List<WindowPicker.Titled>) -> Unit) {
            val since = SystemClock.uptimeMillis()
            var changed = since
            var last: DeskWindow? = null
            lateinit var look: Runnable
            fun seen(windows: List<WindowPicker.Titled>) {
                if (move !== this) return
                // By app: some start over at a new size, and their window with them.
                val now = windows.firstOrNull()?.window?.takeIf { it.app == from.app }
                val waited = SystemClock.uptimeMillis() - since
                val still = now != null && last?.let { sameSpot(now, it) } == true
                if (!still) changed = SystemClock.uptimeMillis()
                val stood = SystemClock.uptimeMillis() - changed
                if (still && (isThere(now!!) || if (sameSpot(now, before)) waited >= UNMOVED_MS else stood >= STOOD_MS)) {
                    onStep(place, asked, ((now.right - now.left) * 100f / monitor.width).roundToInt())
                    return next(windows)
                }
                last = now
                if (waited < GONE_MS) main.postDelayed(look, LOOK_MS) else failed()
            }
            // Not on the main thread: an app busy with its new size would hold up the trackpad.
            look = Runnable {
                aside {
                    val windows = runCatching { WindowPicker.titled(on(monitor.id)) }.getOrDefault(emptyList())
                    main.post { seen(windows) }
                }
            }
            main.postDelayed(look, LOOK_MS)
        }

        private fun sameSpot(a: DeskWindow, b: DeskWindow) =
            a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom

        private fun failed() { onStep(place, asked, 0); end() }

        private fun end() {
            if (move !== this) return
            move = null
            then?.let { place(monitor, it, presses) }
        }
    }

    /** Puts the front window in a half or over the full screen, the way Android does it. */
    private fun snap(displayId: Int, width: Int, place: Place): Boolean {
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
                Place.CENTER -> own[2]
            }
            // Android does it but answers false. Trying anything else would undo it: full screen is a toggle.
            n.performAction(action.id)
            return true
        }

        val buttons = bar.filter { it.isClickable }.sortedBy { it.getBoundsInScreen(r); r.left }
        if (place == Place.CENTER) {
            val maximize = buttons.lastOrNull { it.isLongClickable } ?: return false
            return maximize.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        // Grab it in the widest gap between its buttons.
        val t = front.titleBar
        val edges = buttons.map { b -> Rect().also(b::getBoundsInScreen) }.map { it.left to it.right }
        val gaps = (listOf(t.left to t.left) + edges + listOf(t.right to t.right)).zipWithNext { a, b -> a.second to b.first }
        val (from, to) = gaps.maxBy { it.second - it.first }
        val y = (t.top + t.bottom) / 2f
        drag(displayId, (from + to) / 2f, y, if (place == Place.LEFT) 1f else width - 1f, y + t.bottom - t.top, TITLE_MS) {}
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

    private companion object {
        const val TITLE_MS = 450L
        const val EDGE_MS = 180L
        const val LOOK_MS = 60L
        const val UNMOVED_MS = 800L // longer than Android takes to begin
        const val STOOD_MS = 300L // longer than its place comes late
        const val GONE_MS = 1600L
        const val STALE_MS = 10_000L // Android never said how a drag ended
    }
}
