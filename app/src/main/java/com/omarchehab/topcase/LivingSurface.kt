package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.PadPhase
import kotlin.math.hypot

/**
 * The whole screen. It sees every touch first, so the light and the press behave the same everywhere and
 * no control needs code for them.
 *
 * Whatever the first finger lands on owns the touch until the last finger lifts:
 *  - the pad: it stays a trackpad wherever it wanders. Controls don't react, not even to
 *    a second finger, and there is one soft tick on reaching them, for someone not looking.
 *  - a control: it gives under the finger and gathers the light. Sliding off lets it go. In a list there is
 *    no tap to feel, since the finger may only be scrolling.
 *  - neither, or a list as it scrolls: no light. A light that follows the finger is how a trackpad looks.
 */
@SuppressLint("ViewConstructor")
class LivingSurface(context: Context) : FrameLayout(context) {

    private val glow = TouchGlow(resources.displayMetrics.density)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    /** Where a touch is a trackpad touch. */
    var pad: View? = null

    /** Panels full of controls, which tick once as a whole rather than at each key. */
    var panels: List<View> = emptyList()

    /** The keys press themselves, so a touch there only gets its light: a burst under each finger as it lands. */
    var keys: View? = null

    /** One finger scrolls, and shines like it. */
    var reader by glow::reader

    /** A finger landed on a control. */
    var onControl: () -> Unit = {}

    /** The warning on wandering from the pad onto a control. */
    var tick: () -> Unit = {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    /** A click on the monitor: one tap for left, and two, as from two fingers, for right. */
    fun clicked(left: Boolean) {
        tap()
        if (!left) postDelayed(::tap, SECOND_TAP_MS)
    }

    private fun tap() {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    /** Something was picked up on the monitor: felt as holding an icon is, not as a click. */
    fun pickedUp() {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        glow.hold()
        invalidate()
    }

    private val frames = PadFrames()
    private var control: View? = null
    private var letGo = true
    private var onPad = false
    private var onKeys = false
    private var inList = false // the control is in something that scrolls
    private var downX = 0f
    private var downY = 0f
    private var over: View? = null

    /** Where the first finger was last. */
    var fingerX = 0f
        private set
    var fingerY = 0f
        private set

    /** Whether fingers are down. */
    var touched = false
        private set

    init {
        // Otherwise a second finger landing on a button would press it during a scroll.
        isMotionEventSplittingEnabled = false
    }

    /**
     * Whether the pad is in view. A swipe from an edge is the pointer's then. With anything over the whole of the pad,
     * such as the app list or an open menu, Android has its gestures: "back" from the sides, its notifications from the top.
     */
    var padInView = true
        private set
    var onPadInView: () -> Unit = {}

    private fun covers(v: View) = v.visibility == VISIBLE && v.isClickable && v.width == width && v.height == height &&
        (v as? Popover)?.coversPad != false

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val over = pad?.let(::indexOfChild) ?: -1
        val now = (over + 1 until childCount).map(::getChildAt).none(::covers)
        if (changed || now != padInView) systemGestureExclusionRects = if (now) listOf(Rect(0, 0, width, height)) else emptyList()
        if (now != padInView) { padInView = now; post { onPadInView() } }
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        touched = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
        fingerX = e.x; fingerY = e.y
        val taker = taken
        if (taker != null) {
            // The drag ends with the first finger to lift; the rest of the touch does nothing.
            val done = e.actionMasked != MotionEvent.ACTION_MOVE && e.actionMasked != MotionEvent.ACTION_POINTER_DOWN
            if (!dropped) {
                glow.touch(e, PadFrame(if (done) PadPhase.UP else PadPhase.MOVE, e.pointerCount, e.x, e.y, e.eventTime), null, dragging = true)
                taker(e, done)
                dropped = done
            }
            if (!touched) taken = null
            invalidate()
            return true
        }
        follow(e)
        return super.dispatchTouchEvent(e)
    }

    private var taken: ((MotionEvent, Boolean) -> Unit)? = null
    private var dropped = false

    /**
     * Gives the rest of the touch under way to [onTouch], e.g. to drag an icon. Whatever had it is told it was
     * canceled, so a list stops scrolling. The second argument is true for the last event.
     */
    fun takeTouch(onTouch: (MotionEvent, done: Boolean) -> Unit) {
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        control?.let { if (!letGo) release(it) }
        control = null
        dropped = false
        taken = onTouch
    }

    private fun follow(e: MotionEvent) {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = viewAt(this, x, y)
                onPad = hit === pad && (pad as? TrackpadView)?.takes?.invoke(x) != false
                if (!onPad) onControl()
                onKeys = hit != null && keys?.let { holds(it, hit) } == true
                control = hit?.takeIf { it !== pad && !onKeys && it.width < width } // not a backdrop
                over = null
                downX = x; downY = y
                inList = control?.let(::scrolls) == true
                control?.let(::press)
            }
            MotionEvent.ACTION_MOVE -> if (onPad) {
                val now = viewAt(this, x, y)?.takeIf { it !== pad }?.let { v -> panels.firstOrNull { it.isShown && holds(it, v) } ?: v }
                if (now != null && now !== over) tick()
                over = now
            }
        }
        if (onKeys) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                glow.burst(e.getX(e.actionIndex), e.getY(e.actionIndex), e.eventTime)
            }
            invalidate()
            return
        }
        val frame = frames.of(e)
        val held = control
        val scrolled = inList && hypot(x - downX, y - downY) > slop
        val on = held != null && !letGo && !scrolled && e.actionMasked != MotionEvent.ACTION_CANCEL && within(held, x, y)
        // The light goes out as a list begins to scroll, and then there is none to move.
        if (onPad || held != null) glow.touch(e, if (scrolled) frame.copy(phase = PadPhase.UP) else frame, if (held == null) null else on)
        if (held != null && !letGo && (!on || e.actionMasked == MotionEvent.ACTION_UP)) release(held)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) control = null
        invalidate()
    }

    private fun press(v: View) {
        letGo = false
        val by = if (v is EditText) 1f else if (v.width > width / 2) 0.98f else 0.9f // text stays put under a finger placing the caret
        v.animate().scaleX(by).scaleY(by).setDuration(60).setInterpolator(null).start()
        if (!inList) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    private fun release(v: View) {
        letGo = true
        v.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(OvershootInterpolator()).start()
    }

    /** The light shines over everything, so a finger is never without it. */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (glow.draw(canvas, SystemClock.uptimeMillis())) postInvalidateOnAnimation()
    }

    /** The topmost control at a point, or the pad, or null for something that takes no touches. */
    private fun viewAt(group: ViewGroup, x: Float, y: Float): View? {
        for (i in group.childCount - 1 downTo 0) {
            val v = group.getChildAt(i)
            val cx = x + group.scrollX - v.left; val cy = y + group.scrollY - v.top
            if (v.visibility != VISIBLE || cx < 0 || cy < 0 || cx >= v.width || cy >= v.height) continue
            if (v is KeyboardPanel && v.inGap(cx) || v is DraftCard && v.untouchable) continue
            (v as? ViewGroup)?.let { g -> viewAt(g, cx, cy) }?.let { return it }
            if (v === pad || v.isClickable) return v
        }
        return null
    }

    private fun holds(panel: View, v: View): Boolean {
        var p: Any? = v
        while (p is View) { if (p === panel) return true; p = p.parent }
        return false
    }

    private fun scrolls(v: View): Boolean {
        var p = v.parent
        while (p is View) { if (p is ScrollView || p is HorizontalScrollView) return true; p = p.parent }
        return false
    }

    private fun within(v: View, x: Float, y: Float): Boolean {
        val a = IntArray(2); val b = IntArray(2)
        v.getLocationInWindow(a); getLocationInWindow(b)
        val left = a[0] - b[0]; val top = a[1] - b[1]
        return x >= left - slop && y >= top - slop && x <= left + v.width + slop && y <= top + v.height + slop
    }

    private companion object { const val SECOND_TAP_MS = 90L }
}
