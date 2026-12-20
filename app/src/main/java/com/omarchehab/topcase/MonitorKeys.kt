package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
import com.omarchehab.topcase.core.DeskWindow
import com.omarchehab.topcase.core.InputSink
import com.omarchehab.topcase.core.KeyAct
import com.omarchehab.topcase.core.Point

/**
 * What the keys do on the monitor while no field takes them. Key events need a field's input connection, so this
 * does what they would have done: through what is on screen, Android's global actions, or else a touch at the
 * pointer.
 *
 * Global actions go to the focused display. If that is the phone, Back would leave Topcase itself, so the monitor
 * is given focus first.
 */
class MonitorKeys(
    private val service: AccessibilityService,
    private val sink: () -> InputSink,
    private val desk: () -> Desk?,
    private val front: (displayId: Int) -> DeskWindow?,
    /** Called before a touch that may move input focus to the monitor. */
    private val onTouch: () -> Unit,
    /** Called once a key has put input focus on something. */
    private val onFocus: () -> Unit,
) {
    class Desk(val displayId: Int, val height: Float, val density: Float, val pointer: Point)

    private val main = Handler(Looper.getMainLooper())
    private var turn = 0              // a new key or touch ends what the last one was still doing
    private var arrowsScroll = false  // nothing took focus when the key now held went down
    private var reaching = false      // for the monitor's input focus
    private var whenReached: (() -> Unit)? = null
    private var pagedMs = 0L
    private val letGo = Runnable { sink().scrollEnd() }

    fun stop() { turn++; whenReached = null }

    /** A finger has the monitor from here on, so nothing a key began may end what it does. */
    fun touched() {
        stop()
        if (main.hasCallbacks(letGo)) { main.removeCallbacks(letGo); letGo.run() }
    }

    fun press(act: KeyAct, repeat: Boolean) {
        val d = desk() ?: return
        if (!repeat) stop()
        when (act) {
            KeyAct.BACK -> focused(d) { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
            KeyAct.PAGE_UP, KeyAct.PAGE_DOWN -> page(d, down = act == KeyAct.PAGE_DOWN, repeat)
            KeyAct.TOP, KeyAct.BOTTOM -> toEnd(d, down = act == KeyAct.BOTTOM)
            KeyAct.UP, KeyAct.DOWN -> upOrDown(d, act, repeat)
            KeyAct.LEFT, KeyAct.RIGHT, KeyAct.PRESS -> if (act != KeyAct.PRESS || !clickFocused(d)) focused(d) { dpad(act) }
            KeyAct.SPACE -> if (!clickFocused(d)) page(d, down = true, repeat)
            KeyAct.NEXT, KeyAct.PREVIOUS -> focused(d) { moveFocus(d, forward = act == KeyAct.NEXT) }
            else -> Unit
        }
    }

    // ---- focus ----

    private fun windows(d: Desk) = service.windowsOnAllDisplays.get(d.displayId).orEmpty()

    private fun focusedNode(d: Desk) = windows(d).focusInUse()

    /** Runs [then] with input focus on the monitor. Only a touch moves it there, so this makes one that clicks nothing. */
    private fun focused(d: Desk, then: () -> Unit) {
        if (windows(d).any { it.isFocused }) return then()
        whenReached = then
        if (reaching) return
        reaching = true
        onTouch()
        // In the front window, so no other one comes forward.
        val front = front(d.displayId)?.takeUnless { d.pointer.x.toInt() in it.left until it.right && d.pointer.y.toInt() in it.top until it.bottom }
        val x = front?.let { (it.left + it.right) / 2f } ?: d.pointer.x
        val y = front?.let { (it.top + it.bottom) / 2f } ?: d.pointer.y
        sink().catchScroll(d.displayId, x, y)
        sink().scrollEnd()
        main.postDelayed({
            reaching = false
            val last = whenReached
            whenReached = null
            if (desk() != null && windows(d).any { it.isFocused }) last?.invoke()
        }, TOUCH_MS)
    }

    /** Brings input focus back to the monitor. Returns whether that takes a moment. */
    fun reach(): Boolean {
        val d = desk() ?: return false
        if (windows(d).any { it.isFocused }) return false
        focused(d) {}
        return true
    }

    private fun clickFocused(d: Desk): Boolean {
        val n = focusedNode(d)?.takeIf { it.isClickable } ?: return false
        if (!n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
        onFocus()
        return true
    }

    /** Tab. Android has no action for it, so this goes through what can take focus in the order it is laid out. */
    private fun moveFocus(d: Desk, forward: Boolean) {
        val root = windows(d).inUse()?.root ?: return
        val stops = ArrayList<AccessibilityNodeInfo>()
        each(root) { if (it.isFocusable && it.isEnabled && it.isVisibleToUser && it.className != WEB_VIEW) stops += it }
        if (stops.isEmpty()) return
        val at = stops.indexOfLast { it.isFocused }
        for (step in 1..minOf(stops.size, FOCUS_TRIES)) {
            val i = if (forward) at + step else (if (at < 0) stops.size else at) - step
            if (stops[i.mod(stops.size)].performAction(AccessibilityNodeInfo.ACTION_FOCUS)) return onFocus()
        }
    }

    private fun dpad(act: KeyAct): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val done = service.performGlobalAction(
            when (act) {
                KeyAct.UP -> AccessibilityService.GLOBAL_ACTION_DPAD_UP
                KeyAct.DOWN -> AccessibilityService.GLOBAL_ACTION_DPAD_DOWN
                KeyAct.LEFT -> AccessibilityService.GLOBAL_ACTION_DPAD_LEFT
                KeyAct.RIGHT -> AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT
                else -> AccessibilityService.GLOBAL_ACTION_DPAD_CENTER
            }
        )
        if (done) onFocus()
        return done
    }

    /** Moves the focus, and scrolls where there is none. */
    private fun upOrDown(d: Desk, act: KeyAct, repeat: Boolean) {
        val line = { scrollBy(d, (if (act == KeyAct.DOWN) LINE_DP else -LINE_DP) * d.density) }
        if (repeat && arrowsScroll) return line()
        arrowsScroll = false
        focused(d) {
            dpad(act)
            val mine = turn
            main.postDelayed({
                if (mine == turn && desk() != null && focusedNode(d) == null) { arrowsScroll = true; line() }
            }, SETTLE_MS)
        }
    }

    // ---- scrolling ----

    private fun page(d: Desk, down: Boolean, repeat: Boolean) {
        val now = SystemClock.uptimeMillis()
        val n = scroller(d, down)
        if (repeat && now - pagedMs < (if (n != null) PAGE_MS else PAGE_BY_TOUCH_MS)) return
        pagedMs = now
        if (n != null) scroll(n, down) else scrollBy(d, (if (down) PAGE else -PAGE) * d.height)
    }

    /** All the way, unless something else is pressed or touched first. */
    private fun toEnd(d: Desk, down: Boolean) {
        val n = scroller(d, down)
            ?: return sink().flick(d.displayId, d.pointer.x, d.pointer.y, if (down) -TO_END_SPEED else TO_END_SPEED)
        val rows = n.collectionInfo?.rowCount ?: 0
        val toRow = AccessibilityAction.ACTION_SCROLL_TO_POSITION
        if (rows > 0 && toRow in n.actionList) {
            val row = Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, if (down) rows - 1 else 0) }
            if (n.performAction(toRow.id, row)) return
        }
        val mine = turn
        fun on(left: Int) {
            if (mine != turn || desk() == null || left == 0 || !scroll(n, down)) return
            main.postDelayed({ n.refresh(); on(left - 1) }, PAGE_MS)
        }
        on(MAX_PAGES)
    }

    /** A touch at the pointer moves the content by [dy], down if positive. */
    private fun scrollBy(d: Desk, dy: Float) {
        sink().scroll(d.displayId, d.pointer.x, d.pointer.y, 0f, -dy)
        main.removeCallbacks(letGo)
        main.postDelayed(letGo, HELD_MS) // one touch while the key is held
    }

    /** What scrolls up and down under the pointer, else the largest such thing in that window. */
    private fun scroller(d: Desk, down: Boolean): AccessibilityNodeInfo? {
        val x = d.pointer.x.toInt(); val y = d.pointer.y.toInt()
        val r = Rect()
        fun under(n: AccessibilityNodeInfo): Boolean { n.getBoundsInScreen(r); return r.contains(x, y) }
        val root = windows(d).firstNotNullOfOrNull { w ->
            w.getBoundsInScreen(r)
            if (w.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && r.contains(x, y)) w.root else null
        } ?: return null
        val found = ArrayList<AccessibilityNodeInfo>()
        each(root) { if (it.isVisibleToUser && scrollsVertically(it)) found += it }
        val here = found.filter(::under).asReversed() // innermost first
        return here.firstOrNull { offered(it, down) != null } ?: here.firstOrNull()
            ?: found.maxByOrNull { it.getBoundsInScreen(r); r.width().toLong() * r.height() }
    }

    private fun scrollsVertically(n: AccessibilityNodeInfo): Boolean {
        if (offered(n, true) == null && offered(n, false) == null) return false
        val actions = n.actionList
        if (VERTICAL.any { it in actions }) return true
        val list = n.collectionInfo
        return SIDEWAYS.none { it in actions } && !(list != null && list.rowCount == 1 && list.columnCount > 1) &&
            n.className?.let { "Horizontal" in it || "ViewPager" in it } != true
    }

    private fun offered(n: AccessibilityNodeInfo, down: Boolean): AccessibilityAction? =
        n.actionList.let { has -> (if (down) DOWNWARD else UPWARD).firstOrNull { it in has } }

    private fun scroll(n: AccessibilityNodeInfo, down: Boolean) = offered(n, down)?.let { n.performAction(it.id) } == true

    /** Every node from [n] down, parents first. */
    private fun each(n: AccessibilityNodeInfo, visit: (AccessibilityNodeInfo) -> Unit) {
        var left = MAX_NODES
        fun go(at: AccessibilityNodeInfo) {
            if (left-- <= 0) return
            visit(at)
            for (i in 0 until at.childCount) at.getChild(i)?.let(::go)
        }
        go(n)
    }

    private companion object {
        val DOWNWARD = listOf(AccessibilityAction.ACTION_PAGE_DOWN, AccessibilityAction.ACTION_SCROLL_DOWN, AccessibilityAction.ACTION_SCROLL_FORWARD)
        val UPWARD = listOf(AccessibilityAction.ACTION_PAGE_UP, AccessibilityAction.ACTION_SCROLL_UP, AccessibilityAction.ACTION_SCROLL_BACKWARD)
        val VERTICAL = DOWNWARD.take(2) + UPWARD.take(2)
        val SIDEWAYS = listOf(
            AccessibilityAction.ACTION_SCROLL_LEFT, AccessibilityAction.ACTION_SCROLL_RIGHT,
            AccessibilityAction.ACTION_PAGE_LEFT, AccessibilityAction.ACTION_PAGE_RIGHT,
        )
        const val WEB_VIEW = "android.webkit.WebView" // holds the real stops
        const val TOUCH_MS = 300L       // for the touch to end and the focus to move
        const val SETTLE_MS = 100L
        const val HELD_MS = 120L        // longer than a held key's pause between repeats
        const val PAGE_MS = 120L
        const val PAGE_BY_TOUCH_MS = 600L
        const val PAGE = 0.8f
        const val LINE_DP = 48f
        const val TO_END_SPEED = 24000f // px/s
        const val MAX_PAGES = 60        // some lists have no end
        const val FOCUS_TRIES = 8
        const val MAX_NODES = 3000
    }
}
