package com.omarchehab.topcase

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.util.Log
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import com.omarchehab.topcase.core.Pane
import com.omarchehab.topcase.core.Point
import com.omarchehab.topcase.core.SpreadLayout

/**
 * Every open app at once, on the monitor: a card lifts off where each window is and they spread out, to pick one. It lies
 * over the windows, which stay as they are, so nothing depends on how fast Android can move them.
 */
class Spread(private val service: Context, /** A mouse or a finger on the monitor itself. */ private val onPick: (Point) -> Unit) {
    class Card(val app: AppCatalog.App, val from: Pane)

    private var view: SpreadView? = null
    private var manager: WindowManager? = null
    private var params: WindowManager.LayoutParams? = null

    val isOpen get() = view?.leaving == false

    private var asked: Any? = null

    /** Finding the windows takes a moment. What is returned tells whether they are still wanted then. */
    fun ask(): () -> Boolean { val mine = Any(); asked = mine; return { asked === mine } }

    /** [cards] are front to back. [above] puts what belongs on top of it there again. */
    fun open(display: Display, width: Float, height: Float, density: Float, cards: List<Card>, above: () -> Unit) {
        remove()
        try {
            val context = service.createDisplayContext(display)
            val wm = context.getSystemService(WindowManager::class.java)
            val v = SpreadView(context, width, height, density, cards, onPick)
            val p = WindowManager.LayoutParams(
                width.toInt(), height.toInt(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.START; fitInsetsTypes = 0 }
            wm.addView(v, p)
            view = v; manager = wm; params = p
            above()
            v.go(1f) {}
        } catch (e: RuntimeException) { // the monitor has just gone
            Log.e("TopcaseSpread", "can't show the windows: ${e.javaClass.simpleName}")
            remove()
        }
    }

    fun hover(at: Point) { view?.hover(at) }

    /** The app whose card is there. */
    fun at(p: Point) = view?.at(p)

    /** The cards go back to where they came from, the [picked] one over the others. */
    fun close(picked: Card? = null) {
        asked = null
        val v = view?.takeIf { !it.leaving } ?: return
        v.leaving = true
        v.picked = picked
        params?.let { it.flags = it.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE; runCatching { manager?.updateViewLayout(v, it) } } // what is clicked next is a window
        v.go(0f) { if (view === v) remove() }
    }

    fun remove() {
        asked = null
        val v = view ?: return
        v.stop()
        runCatching { manager?.removeView(v) }
        view = null; manager = null; params = null
    }
}

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class SpreadView(context: Context, width: Float, height: Float, private val density: Float, private val cards: List<Spread.Card>, private val onPick: (Point) -> Unit = {}) : View(context) {
    private val places = SpreadLayout.of(cards.map { it.from }, width, height, GAP_DP * density, NAME_DP * density)
    private val icons = cards.map { it.app.icon }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 16 * density }
    private var motion: ValueAnimator? = null
    private var lit = -1

    /** 0 where the windows are, 1 spread out. */
    var spread = 0f
        private set
    var leaving = false
    var picked: Spread.Card? = null

    fun at(p: Point) = cards.getOrNull(places.indexOfFirst { it.contains(p) })

    fun hover(p: Point) {
        val now = places.indexOfFirst { it.contains(p) }
        if (now != lit) { lit = now; invalidate() }
    }

    override fun onHoverEvent(e: MotionEvent): Boolean { hover(Point(e.x, e.y)); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        hover(Point(e.x, e.y))
        if (e.actionMasked == MotionEvent.ACTION_UP) onPick(Point(e.x, e.y))
        return true
    }

    /** Turns around from wherever it is. */
    fun go(to: Float, then: () -> Unit) {
        stop()
        motion = ValueAnimator.ofFloat(spread, to).apply {
            duration = MOVE_MS; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { spread = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                private var cut = false
                override fun onAnimationCancel(a: Animator) { cut = true }
                override fun onAnimationEnd(a: Animator) { if (!cut) then() }
            })
            start()
        }
    }

    fun stop() { motion?.cancel(); motion = null }

    override fun onDraw(c: Canvas) {
        val shown = (spread * 4).coerceAtMost(1f) // the cards are there before they have gone far
        fill.color = Look.APP_BG; fill.alpha = (235 * spread).toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val order = cards.indices.reversed().sortedBy { cards[it] === picked } // what was in front stays in front
        for (i in order) {
            val b = cards[i].from.towards(places[i], spread)
            val round = ROUND_DP * density
            fill.color = Look.KEY_BG; fill.alpha = (255 * shown).toInt()
            c.drawRoundRect(b.left, b.top, b.right, b.bottom, round, round, fill)
            edge.color = if (i == lit) Look.CLICKING else Look.PREVIEW_EDGE; edge.alpha = (255 * shown).toInt()
            edge.strokeWidth = (if (i == lit) 3 else 1) * density
            c.drawRoundRect(b.left, b.top, b.right, b.bottom, round, round, edge)
            val half = minOf(ICON_DP * density, b.width * 0.5f, b.height * 0.5f) / 2
            icons[i].apply { alpha = (255 * shown).toInt(); setBounds((b.x - half).toInt(), (b.y - half).toInt(), (b.x + half).toInt(), (b.y + half).toInt()) }.draw(c)
            name.color = if (i == lit) Look.TEXT else Look.MUTED; name.alpha = (255 * ((spread - 0.5f) * 2).coerceIn(0f, 1f)).toInt()
            val label = cards[i].app.label
            val fits = name.breakText(label, true, b.width, null)
            c.drawText(if (fits < label.length) label.take((fits - 1).coerceAtLeast(1)) + "…" else label, b.x, b.bottom + 24 * density, name)
        }
    }

    private companion object {
        const val MOVE_MS = 280L
        const val GAP_DP = 40
        const val NAME_DP = 32
        const val ICON_DP = 96
        const val ROUND_DP = 12
    }
}
