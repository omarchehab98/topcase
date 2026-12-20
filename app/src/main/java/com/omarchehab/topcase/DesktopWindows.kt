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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Moves windows on the monitor. Android has no call for moving another app's window, but the title bar it
 * draws has accessibility actions for it (Android 16). Where those are missing, this does what a hand
 * would: drag the title bar to the side of the screen, or press its maximize button.
 *
 * Those know only halves and full screen. For other widths it drags the window's bottom corners, the only part
 * of its border that takes touch. Each step waits for the last and goes by where the window really is.
 *
 * Two windows side by side are a pair to Android only if it put both in their halves itself. Then they have a resize
 * bar between them, and stay together. So with a neighbor it is left to do that, and then the bar is dragged.
 */
class DesktopWindows(
    private val service: AccessibilityService,
    /** Goes down by [bend] first and then across. Android takes no notice of the first bit of a drag, and this way none of it is lost. */
    private val drag: (displayId: Int, fromX: Float, fromY: Float, toX: Float, toY: Float, bend: Float, ms: Long, done: (Boolean) -> Unit) -> Unit,
    private val aside: (Runnable) -> Unit,
    /** The windows that those in sight cover. Android doesn't report them. */
    private val behind: (sight: List<DeskWindow>) -> List<DeskWindow>,
    /** Runs its argument once no finger is on the trackpad: Android carries out one touch at a time, so either would end the other. */
    private val calm: (() -> Unit) -> Unit = { it() },
    /** After each step: the width gone for and the one it has, in percent of the monitor. 0 if that can't be told. */
    private val onStep: (place: Place, asked: Int, got: Int) -> Unit = { _, _, _ -> },
) {
    private val main = Handler(Looper.getMainLooper())
    private var move: Move? = null
    private var unpaired = 0 // how often Android joined no two windows that it should have on this monitor

    private var narrowest: DeskWindow? = null // where one stopped short of a third

    private fun tiling(monitor: DisplayInfo) = Tiling(monitor.width, monitor.height) { w ->
        narrowest?.let { it.app == w.app && abs((it.right - it.left) - (w.right - w.left)) <= monitor.width * 0.01f } == true
    }

    /** The window in front, or of the app just [opened] once it is. */
    fun meant(displayId: Int, opened: String?) = WindowPicker.meant(on(displayId), opened)

    /** What was learned and under way is of the last monitor. */
    fun forget() { move = null; unpaired = 0; narrowest = null }

    /** Goes straight to where this many [presses] lead, for the app just [opened] if any. Returns whether there was a window to move. */
    fun place(monitor: DisplayInfo, place: Place, presses: Int = 1, opened: String? = null): Boolean {
        val now = move?.takeIf { opened == null || it.app == opened }
        if (now != null && SystemClock.uptimeMillis() - now.startedMs < STALE_MS) { now.press(place, presses); return true }
        val windows = WindowPicker.titled(on(monitor.id))
        val front = windows.firstOrNull() ?: return false
        val sight = windows.map { it.window }
        val to = tiling(monitor).goal(front.window, place, sight + behind(sight), presses)
        return Move(monitor, place, front.window).also { move = it }.go(windows, to, sight + behind(sight))
    }

    /** One press of a window button, carried through. It ends early if its window is no longer in front. */
    private inner class Move(private val monitor: DisplayInfo, private val place: Place, private val from: DeskWindow) {
        val startedMs = SystemClock.uptimeMillis()
        val app get() = from.app
        private var then: Place? = null // pressed meanwhile
        private var presses = 0
        private val tiling = tiling(monitor)
        private var asked = 0
        private var retried = false

        private var toThird = false // by way of the half

        fun press(place: Place, times: Int) {
            // Pressed at the sight of the half, the button asks for what is coming already. Once, so more presses lead on.
            if (toThird && place == this.place && then == null && isAtHalf()) { toThird = false; return }
            presses = if (place == then) presses + times else times
            then = place
        }

        private fun isAtHalf() = WindowPicker.front(on(monitor.id))?.window?.let { tiling.isThere(it, tiling.goal(place, Width.HALF)) } == true

        /** [windows] are those with a title bar, the one to move first. */
        fun go(windows: List<WindowPicker.Titled>, to: Tiling.Goal, known: List<DeskWindow>): Boolean {
            val w = windows[0].window
            val snaps = to.step == place.steps[0]
            toThird = to.step == Width.THIRD && place != Place.CENTER && !tiling.isThere(w, tiling.goal(place, Width.HALF))
            asked = ((to.right - to.left) * 100f / monitor.width).roundToInt()
            if (snaps && tiling.isThere(w, to)) { end(); return true } // full screen is a toggle
            val three = tiling.sharesMiddle(w, place, windows.map { it.window }) // one in the middle, so no two are joined
            if (seam(windows) != null) { if (three) part(w, to) else tug(windows, to, 0); return true }
            if (!snaps && !three && canPair(windows, known) && snap(monitor.id, monitor.width, place)) { pair(w, to); return true }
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

        /** There is a window to join this one to. One that is covered can't be asked yet. */
        private fun canPair(windows: List<WindowPicker.Titled>, known: List<DeskWindow>): Boolean {
            if (unpaired >= TRIES) return false
            val other = beside(windows) ?: return tiling.beside(windows[0].window, place, known) { it } != null
            return actions(service.windowsOnAllDisplays.get(monitor.id).orEmpty(), other) != null
        }

        private fun beside(windows: List<WindowPicker.Titled>) = tiling.beside(windows[0].window, place, windows.drop(1)) { it.window }

        private fun seam(windows: List<WindowPicker.Titled>) = beside(windows)?.let { tiling.seam(windows[0].window, it.window, place, windows[0].titleBar.run { bottom - top } / 2) }

        /** The window is on its way to its half. Once there, and the other one in its own, Android has them joined. */
        private fun pair(w: DeskWindow, to: Tiling.Goal) {
            val across = if (place == Place.LEFT) Place.RIGHT else Place.LEFT
            settle(w, { tiling.isThere(it, tiling.goal(place, place.steps[0])) }) { now ->
                if (seam(now) != null) return@settle tug(now, to, 0)
                val other = beside(now)
                if (other == null || !act(service.windowsOnAllDisplays.get(monitor.id).orEmpty(), other, across)) return@settle dragEdges(now, to, 0, false)
                // That may have brought the other one to the front, which this one was.
                main.postDelayed({ if (move === this) raise(now[0], other.window.app) { settle(now[0].window, { true }) { joined ->
                    if (seam(joined) == null) { unpaired++; dragEdges(joined, to, 0, false) } else { unpaired = 0; tug(joined, to, 0) }
                } } }, BAR_MS)
            }
        }

        /** Drags something sideways. If a touch of the person's ended that, it is done [again] from wherever things are then, once. */
        private fun pull(w: DeskWindow, x: Float, y: Float, toX: Float, bend: Float, ms: Long, again: (List<WindowPicker.Titled>) -> Unit, next: () -> Unit) = calm {
            if (move === this) if (!isInFront(from.app)) failed() else drag(monitor.id, x, y, toX, y, bend, ms) { whole ->
                if (whole) next() else if (retried) failed() else { retried = true; calm { settle(w, { true }, again) } }
            }
        }

        /** The person may have gone to another app meanwhile, which would get the touch. */
        private fun isInFront(vararg apps: String) = WindowPicker.front(on(monitor.id))?.window?.let { it.app in apps } != false

        private fun raise(w: WindowPicker.Titled, beside: String, next: () -> Unit) = calm {
            if (move !== this) return@calm
            if (WindowPicker.front(on(monitor.id))?.window?.id == w.window.id) return@calm next()
            if (!isInFront(from.app, beside)) return@calm failed()
            val (x, y) = grip(monitor.id, w) ?: return@calm failed()
            drag(monitor.id, x, y, x + 1, y, 0f, TAP_MS) { if (it) next() else failed() }
        }

        /** Drags Android's resize bar. Another time, if it stopped on the way. */
        private fun tug(windows: List<WindowPicker.Titled>, to: Tiling.Goal, times: Int) {
            val (w, bar) = windows[0]
            val edge = tiling.inner(place, to)
            val x = seam(windows)
            if (x == null || times == TUGS || tiling.isThere(w, edge)) return arrived(windows, to)
            val y = (w.top + w.bottom) / 2f
            pull(w, x.toFloat(), y, edge.to.toFloat(), bar.bottom - bar.top.toFloat(), BAR_DRAG_MS, { tug(it, to, times) }) {
                settle(w, { tiling.isThere(it, edge) }) { now ->
                    if (!sameSpot(now[0].window, w)) tug(now, to, times + 1)
                    else if (times == 0) dragEdges(now, to, 0, false) else arrived(now, to)
                }
            }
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
            pull(w, x, y, x + edge.to - at, 0f, EDGE_MS, { dragEdges(it, to, if (tiling.isThere(it[0].window, edge)) moved + 1 else moved, joined) }) {
                settle(w, { tiling.isThere(it, edge) }) { now ->
                    // The first edge didn't give, so the second won't either.
                    if (!tiling.same(now[0].window, w) || moved > 0) dragEdges(now, to, moved + 1, joined)
                    else if (joined) part(now[0].window, to) else arrived(now, to)
                }
            }
        }

        private fun arrived(windows: List<WindowPicker.Titled>, to: Tiling.Goal) {
            val w = windows[0].window
            if (tiling.stopsShort(w, to)) narrowest = w
            val wider = if (to.step != null && tiling.same(w, from)) tiling.instead(w, place, to.step) else null
            if (wider != null) go(windows, tiling.goal(place, wider), windows.map { it.window }) else end()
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
        if (act(windows, front, place)) return true
        val bar = parts(windows, front)
        val buttons = bar.filter { it.isClickable }.sortedBy { it.getBoundsInScreen(r); r.left }
        if (place == Place.CENTER) {
            val maximize = buttons.lastOrNull { it.isLongClickable } ?: return false
            return maximize.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        val (x, y) = grip(displayId, front) ?: return false
        drag(displayId, x, y, if (place == Place.LEFT) 1f else width - 1f, y + front.titleBar.bottom - front.titleBar.top, 0f, TITLE_MS) {}
        return true
    }

    /** The title bar's own actions, always in this order. Ids of Android's standard ones start differently. */
    private fun actions(windows: List<AccessibilityWindowInfo>, w: WindowPicker.Titled) = parts(windows, w).firstNotNullOfOrNull { n ->
        n.actionList.filter { it.id ushr 24 == 0x7f && it.label != null }.takeIf { it.size == 3 }?.let { n to it }
    }

    private fun act(windows: List<AccessibilityWindowInfo>, w: WindowPicker.Titled, place: Place): Boolean {
        val (n, own) = actions(windows, w) ?: return false
        val action = when (place) {
            Place.LEFT -> own.firstOrNull { "left" in it.label.toString().lowercase() } ?: own[0]
            Place.RIGHT -> own.firstOrNull { "right" in it.label.toString().lowercase() } ?: own[1]
            Place.CENTER -> own[2]
        }
        // Android does it but answers false. Trying anything else would undo it: full screen is a toggle.
        n.performAction(action.id)
        return true
    }

    /** Where to take hold of a title bar: in the widest gap between its buttons. */
    private fun grip(displayId: Int, w: WindowPicker.Titled): Pair<Float, Float>? {
        val windows = service.windowsOnAllDisplays.get(displayId).orEmpty()
        if (windows.none { it.id == w.titleBar.id }) return null
        val r = Rect()
        val t = w.titleBar
        val edges = parts(windows, w).filter { it.isClickable }.map { it.getBoundsInScreen(r); r.left to r.right }.sortedBy { it.first }
        val gaps = (listOf(t.left to t.left) + edges + listOf(t.right to t.right)).zipWithNext { a, b -> a.second to b.first }
        val (from, to) = gaps.maxBy { it.second - it.first }
        return (from + to) / 2f to (t.top + t.bottom) / 2f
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

    /** Without what Topcase itself shows there. */
    private fun describe(windows: List<AccessibilityWindowInfo>) = windows.filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }.map { w ->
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
        const val BAR_MS = 400L // Android fades the bar in
        const val BAR_DRAG_MS = 300L
        const val TAP_MS = 40L
        const val TUGS = 3
        const val TRIES = 2
        const val LOOK_MS = 60L
        const val UNMOVED_MS = 800L // longer than Android takes to begin
        const val STOOD_MS = 300L // longer than its place comes late
        const val GONE_MS = 1600L
        const val STALE_MS = 10_000L // Android never said how a drag ended
    }
}
