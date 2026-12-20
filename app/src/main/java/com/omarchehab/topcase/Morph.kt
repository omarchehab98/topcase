package com.omarchehab.topcase

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewTreeObserver
import com.omarchehab.topcase.core.Box
import com.omarchehab.topcase.core.Pieces
import com.omarchehab.topcase.core.Point
import com.omarchehab.topcase.core.Ripple

/**
 * The Dock and the keyboard are one material. Its icons and buttons come apart into the keys and gather again, in a
 * wave from the finger, lit where it passes.
 *
 * The panels themselves change places at once, so the new one takes touches from the first frame. They are only out
 * of sight while this draws what is between them. Nothing is laid out meanwhile.
 */
@SuppressLint("ViewConstructor")
class Morph(context: Context, private val parts: () -> Parts) : View(context) {

    /** What it is made of. With the clipboard open its top card is among the [keys]. The buttons of both headers are the same, with the switch and the microphone last. */
    class Parts(
        val dock: View, val tiles: List<View>, val divider: View, val dockButtons: List<View>,
        val keyboard: KeyboardPanel, val keys: List<View>, val keyboardButtons: List<View>,
        /** Beside the first of those buttons, with the clipboard open. */
        val search: View? = null,
    )

    private class Tile(val box: Box, val picture: Bitmap, val alpha: Float)
    private class Ground(val xs: List<Float>, val first: Int, val closed: Float, val open: Float)

    private val density = resources.displayMetrics.density
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shape = Path()
    private val rect = RectF()
    private val cut = Rect()
    private val corners = FloatArray(8)

    private var scene: Scene? = null
    private var waiting: Wave? = null

    private class Wave(val toKeys: Boolean, val x: Float, val y: Float, val ms: Long)

    /** Replaced to draw one moment. */
    var clock: () -> Long = SystemClock::uptimeMillis

    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** The panels have just changed places, for a press at [x], [y]. */
    fun turn(toKeys: Boolean, x: Float, y: Float) {
        val p = parts()
        if (!ValueAnimator.areAnimatorsEnabled() || (if (toKeys) p.dock else p.keyboard).width == 0) return finish()
        val wave = Wave(toKeys, x, y, clock())
        p.dock.alpha = 0f; p.keyboard.alpha = 0f
        visibility = VISIBLE
        for (t in ticks) removeCallbacks(t)
        ticks.forEachIndexed { i, t -> postDelayed(t, TICK_MS * (i + 1)) }
        removeCallbacks(last); postDelayed(last, LAND_MS)
        removeCallbacks(over); postDelayed(over, OVER_MS)
        val now = scene
        if (now != null) { now.send(wave); invalidate(); return }
        if (waiting == null) viewTreeObserver.addOnPreDrawListener(laidOut)
        waiting = wave
    }

    /** The new panel has its place by now. */
    private val laidOut = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            viewTreeObserver.removeOnPreDrawListener(this)
            val wave = waiting ?: return true
            waiting = null
            scene = Scene(parts(), !wave.toKeys).also { it.send(wave) }
            invalidate()
            return true
        }
    }

    /** To the end, at once. */
    fun finish() {
        val p = parts()
        p.dock.alpha = 1f; p.keyboard.alpha = 1f
        scene = null; waiting = null
        for (t in ticks + last + over) removeCallbacks(t)
        visibility = GONE
    }

    private val ticks = List(3) { Runnable { buzz(HapticFeedbackConstants.CLOCK_TICK) } }
    private val last = Runnable { buzz(HapticFeedbackConstants.GESTURE_END) }
    private val over = Runnable { finish() } // also if nothing is drawn

    private fun buzz(what: Int) = performHapticFeedback(what, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)

    override fun onDraw(canvas: Canvas) {
        val s = scene ?: return
        s.draw(canvas, clock())
        if (s.resting) post(over) else postInvalidateOnAnimation()
    }

    private inner class Scene(private val p: Parts, fromKeys: Boolean) {
        private val keys = p.keys.map { boxOf(it, parent) }
        private val tiles = p.tiles.map { Tile(boxOf(it, parent), pictureOf(it), (it.parent as View).alpha) }
        private val cards = p.keys.map { if (it is KeyButton) null else pictureOf(it) }
        private val pieces = Pieces.cut(tiles.map { it.box }, keys)
        private val buttons = p.dockButtons.map { boxOf(it, parent).middle }.zip(p.keyboardButtons.map { boxOf(it, parent).middle }).let { all ->
            // One that the clipboard left out has no place yet; they all rise alike.
            all.mapIndexed { n, (a, b) -> if (p.keyboardButtons[n].width > 0) a to b else a to Point(a.x, all[0].second.y) }
        }
        private val search = p.search?.let { boxOf(it, parent) }
        private val divider = boxOf(p.divider, parent)
        private val low = height.toFloat()
        private val places = ArrayList<Point>()
        private val grounds: List<Ground>
        private val springs: Ripple

        init {
            keys.mapTo(places) { it.middle }
            buttons.mapTo(places) { (a, b) -> Point((a.x + b.x) / 2, (a.y + b.y) / 2) }
            val closed = p.dock.top.toFloat(); val open = p.keyboard.top.toFloat()
            fun ground(left: Float, right: Float, count: Int, to: Float): Ground {
                val xs = List(count) { left + (right - left) * it / (count - 1) }
                return Ground(xs, places.size, closed, to).also { xs.mapTo(places) { Point(it, (closed + open) / 2) } }
            }
            val w = width.toFloat()
            grounds = if (p.keyboard.half == 0) listOf(ground(0f, w, 9, open)) else listOf(
                ground(p.keyboard.gapLeft, p.keyboard.gapRight, 7, low + 2 * density), // sinks away, and is trackpad
                ground(0f, p.keyboard.gapLeft, 5, open), ground(p.keyboard.gapRight, w, 5, open),
            )
            springs = Ripple(places, if (fromKeys) 1f else 0f)
        }

        val resting get() = springs.resting

        fun send(w: Wave) = springs.send(if (w.toKeys) 1f else 0f, w.x, w.y, w.ms)

        fun draw(canvas: Canvas, now: Long) {
            springs.moveTo(now)
            drawGround(canvas)
            drawDivider(canvas)
            for (i in pieces.indices) drawPiece(canvas, i)
            drawButtons(canvas)
        }

        private fun topOf(g: Ground, i: Int) = g.closed + (g.open - g.closed) * springs[g.first + i]

        private fun drawGround(canvas: Canvas) {
            plate.color = Look.PANEL_BG
            for ((n, g) in grounds.withIndex()) {
                val ys = List(g.xs.size) { topOf(g, it) }
                // The halves get their inner corners as the middle sinks below them.
                val middle = grounds[0]
                val round = if (n == 0) 0f else {
                    val (own, other) = if (n == 1) ys.last() to topOf(middle, 0) else ys.first() to topOf(middle, middle.xs.size - 1)
                    (other - own).coerceIn(0f, KeyboardPanel.ROUND_DP * density)
                }
                shape.rewind()
                shape.moveTo(g.xs[0], low)
                if (n == 2) { shape.lineTo(g.xs[0], ys[0] + round); shape.quadTo(g.xs[0], ys[0], g.xs[0] + round, ys[0]) } else shape.lineTo(g.xs[0], ys[0])
                for (i in 1 until ys.size - 1) shape.quadTo(g.xs[i], ys[i], (g.xs[i] + g.xs[i + 1]) / 2, (ys[i] + ys[i + 1]) / 2)
                if (n == 1) { shape.lineTo(g.xs.last() - round, ys.last()); shape.quadTo(g.xs.last(), ys.last(), g.xs.last(), ys.last() + round) } else shape.lineTo(g.xs.last(), ys.last())
                shape.lineTo(g.xs.last(), low)
                shape.close()
                canvas.drawPath(shape, plate)
            }
        }

        private fun drawDivider(canvas: Canvas) {
            val x = springs[grounds[0].first + grounds[0].xs.size / 2]
            plate.color = Look.ENGAGED
            plate.alpha = (255 * p.divider.alpha * (1 - ramp(x, 0f, 0.3f))).toInt()
            canvas.drawRect(divider.left, divider.top, divider.right, divider.bottom, plate)
        }

        private fun drawPiece(canvas: Canvas, i: Int) {
            val x = springs[i]; val t = x.coerceIn(0f, 1f)
            val piece = pieces[i]; val tile = tiles[piece.tile]; val part = piece.part
            val view = p.keys[i]; val key = view as? KeyButton
            val home = tile.box.run { Box(left + part.left * (right - left), top + part.top * (bottom - top), left + part.right * (right - left), top + part.bottom * (bottom - top)) }
            val at = home.toward(keys[i], x)
            rect.set(at.left, at.top, at.right, at.bottom)

            // Where it was cut it has sharp corners, so that at rest no cut shows.
            val big = DockPanel.ROUND_DP * density; val small = key?.round ?: big
            fun corner(n: Int, outer: Boolean) { val r = (if (outer) big else 0f).let { it + (small - it) * t }; corners[2 * n] = r; corners[2 * n + 1] = r }
            val l = part.left < 0.001f; val u = part.top < 0.001f; val r = part.right > 0.999f; val d = part.bottom > 0.999f
            corner(0, l && u); corner(1, r && u); corner(2, r && d); corner(3, l && d)
            val lap = 0.6f * (1 - t) // over the next piece, or a hair of the ground shows between them
            if (!l) rect.left -= lap; if (!u) rect.top -= lap; if (!r) rect.right += lap; if (!d) rect.bottom += lap
            shape.rewind(); shape.addRoundRect(rect, corners, Path.Direction.CW)
            plate.color = Look.mix(Look.mix(Look.KEY_BG, key?.face ?: Look.KEY_BG, t), Look.CLICKING, LIGHT * springs.speed(i))
            plate.alpha = (255 * ramp(t, 0f, 0.25f)).toInt()
            canvas.drawPath(shape, plate)

            val seen = tile.alpha * (1 - ramp(t, 0.2f, 0.6f))
            if (seen > 0) {
                val w = tile.picture.width; val h = tile.picture.height
                cut.set((part.left * w).toInt(), (part.top * h).toInt(), Math.round(part.right * w), Math.round(part.bottom * h))
                picture.alpha = (255 * seen).toInt()
                canvas.drawBitmap(tile.picture, cut, rect, picture)
            }
            val label = ramp(t, 0.45f, 0.95f)
            if (label > 0) {
                val by = minOf(rect.width() / view.width, rect.height() / view.height)
                canvas.save()
                canvas.translate(rect.centerX(), rect.centerY()); canvas.scale(by, by); canvas.translate(-view.width / 2f, -view.height / 2f)
                if (key != null) key.drawLabel(canvas, label) else { picture.alpha = (255 * label).toInt(); canvas.drawBitmap(cards[i]!!, 0f, 0f, picture) }
                canvas.restore()
            }
        }

        private fun drawButtons(canvas: Canvas) {
            for ((n, way) in buttons.withIndex()) {
                val x = springs[keys.size + n]
                val (a, b) = way
                canvas.save()
                canvas.translate(a.x + (b.x - a.x) * x, a.y + (b.y - a.y) * x)
                if (n == buttons.size - 2) drawSwitch(canvas, x, 1 + 0.15f * springs.speed(keys.size + n)) else {
                    val v = p.keyboardButtons[n].let { if (it.width > 0) it else p.dockButtons[n] }
                    canvas.translate(-v.width / 2f, -v.height / 2f)
                    if (p.keyboardButtons[n].visibility == VISIBLE) v.draw(canvas)
                }
                canvas.restore()
            }
            val field = search ?: return
            if (p.search!!.visibility != VISIBLE) return // closed: the other buttons are back in its place
            val x = springs[keys.size]; val (a, b) = buttons[0]
            val seen = ramp(x, 0.4f, 1f)
            if (seen <= 0) return
            val top = field.top + (a.y - b.y) * (1 - x)
            canvas.saveLayerAlpha(field.left, top, field.right, top + field.bottom - field.top, (255 * seen).toInt())
            canvas.translate(field.left, top)
            p.search.draw(canvas)
            canvas.restore()
        }

        /** Its icon does what the panels do: the keys gather into the Dock. Numbers are those of the two icons. */
        private fun drawSwitch(canvas: Canvas, x: Float, by: Float) {
            val one = density * by
            canvas.scale(one, one); canvas.translate(-12f, -12f)
            line.color = Look.MUTED; line.strokeWidth = 2f
            plate.color = Look.MUTED
            val frame = Box(3f, 6f, 21f, 18f).toward(Box(4f, 5f, 20f, 19f), x)
            canvas.drawRoundRect(frame.left, frame.top, frame.right, frame.bottom, 1f, 1f, line)
            fun dot(from: Box, to: Int) = from.toward(Box(7f + 3.75f * to, 14f, 9.5f + 3.75f * to, 16.5f), x).let { canvas.drawRect(it.left, it.top, it.right, it.bottom, plate) }
            for (row in 0..1) for (c in 0..4) dot(Box(5f + 3 * c, 8f + 3 * row, 7f + 3 * c, 10f + 3 * row), (c + 1) / 2 - c / 4)
            dot(Box(8f, 14f, 16f, 16f), 1)
        }
    }

    companion object {
        const val LIGHT = 0.45f
        const val TICK_MS = 45L
        const val LAND_MS = 260L
        const val OVER_MS = 700L
    }
}
