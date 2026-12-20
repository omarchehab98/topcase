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
import com.omarchehab.topcase.core.Ripple

/**
 * The clipboard is the same material as the Dock and the keyboard, see [Morph]: the keys it has no use for gather into its
 * own, and come apart again, in a wave from the finger. Touches go to what is there next from the first frame.
 */
@SuppressLint("ViewConstructor")
class ClipWave(context: Context) : View(context) {

    /** [cards] are the keys in [pane]; [covered] is what they stand in for, held by [behind]. Made before they change places. */
    inner class Parts(val pane: View, val cards: List<KeyButton>, val behind: List<View>, val covered: List<KeyButton>) {
        /** Where those were that are about to go. */
        val places = (if (pane.visibility == VISIBLE) cards else covered).associateWith { boxOf(it, parent) }
    }

    private val density = resources.displayMetrics.density
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shape = Path()
    private val rect = RectF()
    private val cut = Rect()
    private val corners = FloatArray(8)

    private class Wave(val open: Boolean, val x: Float, val y: Float, val ms: Long)

    private var parts: Parts? = null
    private var scene: Scene? = null
    private var waiting: Wave? = null

    /** Replaced to draw one moment. */
    var clock: () -> Long = SystemClock::uptimeMillis

    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** The clipboard has just opened or closed, for a press at [x], [y]. */
    fun turn(open: Boolean, x: Float, y: Float, with: Parts) {
        if (!ValueAnimator.areAnimatorsEnabled() || with.cards.isEmpty() || with.covered.isEmpty()) return finish()
        val running = scene?.takeIf { parts?.covered == with.covered && parts?.cards == with.cards }
        if (running == null) { finish(); parts = with }
        val wave = Wave(open, x, y, clock())
        show(if (open) 0f else 1f)
        visibility = VISIBLE
        for (t in ticks + last + over) removeCallbacks(t)
        ticks.forEachIndexed { i, t -> postDelayed(t, Morph.TICK_MS * (i + 1)) }
        postDelayed(last, Morph.LAND_MS)
        postDelayed(over, Morph.OVER_MS)
        if (running != null) { running.send(wave); invalidate(); return }
        viewTreeObserver.addOnPreDrawListener(laidOut)
        waiting = wave
    }

    private val laidOut = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            viewTreeObserver.removeOnPreDrawListener(this)
            val wave = waiting ?: return true
            waiting = null
            scene = parts?.let { Scene(it, wave.open) }?.also { it.send(wave) }
            invalidate()
            return true
        }
    }

    /** To the end, at once. */
    fun finish() {
        parts?.let { p -> p.pane.alpha = 1f; for (v in p.behind) v.alpha = 1f }
        if (waiting != null) viewTreeObserver.removeOnPreDrawListener(laidOut)
        parts = null; scene = null; waiting = null
        for (t in ticks + last + over) removeCallbacks(t)
        visibility = GONE
    }

    private val ticks = List(3) { Runnable { buzz(HapticFeedbackConstants.CLOCK_TICK) } }
    private val last = Runnable { buzz(HapticFeedbackConstants.GESTURE_END) }
    private val over = Runnable { finish() } // also if nothing is drawn

    private fun buzz(what: Int) = performHapticFeedback(what, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)

    /** The views themselves come in as the pieces land on them, and with them what isn't a piece. 1 is the clipboard. */
    private fun show(x: Float) {
        val p = parts ?: return
        p.pane.alpha = ramp(x, LANDING, 1f)
        for (v in p.behind) v.alpha = ramp(1 - x, LANDING, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        val s = scene ?: return
        s.draw(canvas, clock())
        if (s.resting) post(over) else postInvalidateOnAnimation()
    }

    private class Card(val box: Box, val picture: Bitmap, val round: Float, val face: Int)

    private inner class Scene(p: Parts, opening: Boolean) {
        private val cards = p.cards.map { Card(p.places[it] ?: boxOf(it, parent), pictureOf(it), it.round, it.face) }
        private val views = p.covered
        private val boxes = views.map { p.places[it] ?: boxOf(it, parent) }
        private val pieces = Pieces.cut(cards.map { it.box }, boxes)
        private val springs = Ripple(boxes.map { it.middle }, if (opening) 1f else 0f) // 0 is the clipboard

        val resting get() = springs.resting

        fun send(w: Wave) = springs.send(if (w.open) 0f else 1f, w.x, w.y, w.ms)

        fun draw(canvas: Canvas, now: Long) {
            springs.moveTo(now)
            show(1 - (views.indices.sumOf { springs[it].coerceIn(0f, 1f).toDouble() } / views.size).toFloat())
            for (i in pieces.indices) drawPiece(canvas, i)
        }

        private fun drawPiece(canvas: Canvas, i: Int) {
            val x = springs[i]; val t = x.coerceIn(0f, 1f)
            val part = pieces[i].part; val card = cards[pieces[i].tile]
            val key = views[i]
            val home = card.box.run { Box(left + part.left * (right - left), top + part.top * (bottom - top), left + part.right * (right - left), top + part.bottom * (bottom - top)) }
            val at = home.toward(boxes[i], x)
            rect.set(at.left, at.top, at.right, at.bottom)

            // Where it was cut it has sharp corners, so that at rest no cut shows.
            val small = key.round
            fun corner(n: Int, outer: Boolean) { val r = (if (outer) card.round else 0f).let { it + (small - it) * t }; corners[2 * n] = r; corners[2 * n + 1] = r }
            val l = part.left < 0.001f; val u = part.top < 0.001f; val r = part.right > 0.999f; val d = part.bottom > 0.999f
            corner(0, l && u); corner(1, r && u); corner(2, r && d); corner(3, l && d)
            val lap = 0.6f * (1 - t)
            if (!l) rect.left -= lap; if (!u) rect.top -= lap; if (!r) rect.right += lap; if (!d) rect.bottom += lap
            shape.rewind(); shape.addRoundRect(rect, corners, Path.Direction.CW)
            plate.color = Look.mix(Look.mix(card.face, key.face, t), Look.CLICKING, Morph.LIGHT * springs.speed(i))
            plate.alpha = (255 * ramp(t, 0f, 0.25f)).toInt()
            canvas.drawPath(shape, plate)

            val seen = 1 - ramp(t, 0.2f, 0.6f)
            if (seen > 0) drawCut(canvas, card.picture, part, seen)
            val label = ramp(t, 0.45f, 0.95f)
            if (label > 0) {
                val by = minOf(rect.width() / key.width, rect.height() / key.height)
                canvas.save()
                canvas.translate(rect.centerX(), rect.centerY()); canvas.scale(by, by); canvas.translate(-key.width / 2f, -key.height / 2f)
                key.drawLabel(canvas, label)
                canvas.restore()
            }
        }

        private fun drawCut(canvas: Canvas, from: Bitmap, part: Box, alpha: Float) {
            cut.set((part.left * from.width).toInt(), (part.top * from.height).toInt(), Math.round(part.right * from.width), Math.round(part.bottom * from.height))
            picture.alpha = (255 * alpha).toInt()
            canvas.drawBitmap(from, cut, rect, picture)
        }
    }

    private companion object {
        const val LANDING = 0.8f
    }
}
