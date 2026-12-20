package com.omarchehab.topcase

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import com.omarchehab.topcase.core.GestureRecognizer
import com.omarchehab.topcase.core.Interaction
import com.omarchehab.topcase.core.InteractionTracker
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.PadPhase

/**
 * Soft light under each finger, colored by what the touch is doing. It shines on whatever is there, fades
 * when the fingers lift, and swells first for a click, so that can be told from simply letting go.
 * On a control it gathers: smaller and brighter.
 */
class TouchGlow(density: Float) {

    private class Spot(val x: Float, val y: Float)
    private class Fading(val spot: Spot, val kind: Interaction, val since: Long, val size: Float)

    private val radius = 80 * density
    private val tracker = InteractionTracker().apply { dragReachPx = GestureRecognizer.DRAG_REACH_DP * density }
    var reader by tracker::reader
    private var fingers = emptyList<Spot>()
    private val fading = ArrayDeque<Fading>()
    private var kind = Interaction.MOVE
    private var down = false
    private var gatherSince = 0L // 0 when not on a control
    private val paints = Interaction.entries.associateWith { k ->
        val c = color(k)
        Paint().apply {
            // A circle of radius 1, scaled when drawn.
            shader = RadialGradient(0f, 0f, 1f, intArrayOf(c, fade(c, 0.45f), fade(c, 0f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            blendMode = if (Look.dark) BlendMode.PLUS else BlendMode.MULTIPLY // light on dark, ink on light
        }
    }

    /** [pressing]: null on the pad; on a control, whether lifting now would press it. */
    fun touch(e: MotionEvent, frame: PadFrame, pressing: Boolean?, dragging: Boolean = false) {
        val seen = tracker.onFrame(frame)
        kind = if (dragging) Interaction.DRAG else when (pressing) { null -> seen; true -> Interaction.CLICK; false -> Interaction.MOVE }
        if (frame.phase == PadPhase.DOWN) down = true
        if (pressing != true) gatherSince = 0L else if (gatherSince == 0L) gatherSince = frame.timeMs
        if (!down) return // a finger left over after the gesture ended does nothing, so it doesn't glow
        fingers = List(e.pointerCount) { Spot(e.getX(it), e.getY(it)) }
        if (frame.phase == PadPhase.UP && (!tracker.holding || pressing != null)) {
            down = false
            for (f in fingers) fading.addLast(Fading(f, kind, frame.timeMs, gather(frame.timeMs)))
            while (fading.size > MAX_FADING) fading.removeFirst()
            fingers = emptyList()
            gatherSince = 0L
        }
    }

    /** A key press: light that is already spreading as the finger lands. */
    fun burst(x: Float, y: Float, now: Long) {
        fading.addLast(Fading(Spot(x, y), Interaction.CLICK, now, KEY_SIZE))
        while (fading.size > MAX_FADING) fading.removeFirst()
    }

    /** The finger at rest holds something now. */
    fun hold() { tracker.onRest(); if (down) kind = tracker.current }

    fun clear() { fingers = emptyList(); fading.clear(); down = false; gatherSince = 0L }

    private fun gathered(now: Long) = if (gatherSince == 0L) 0f else ((now - gatherSince) / GATHER_MS).coerceIn(0f, 1f)
    private fun gather(now: Long) = 1f - 0.45f * gathered(now)

    /** Returns whether it needs drawing again. */
    fun draw(canvas: Canvas, now: Long): Boolean {
        while (fading.isNotEmpty() && now - fading.first().since > FADE_MS) fading.removeFirst()
        for (f in fading) {
            val t = ((now - f.since) / FADE_MS.toFloat()).coerceIn(0f, 1f)
            val tapped = f.kind == Interaction.CLICK || f.kind == Interaction.RIGHT_CLICK
            val size = if (tapped) f.size + 0.5f * (1 - (1 - t) * (1 - t)) else f.size
            spot(canvas, f.spot, f.kind, size, (if (tapped) TAP_ALPHA else HOLD_ALPHA) * (1 - t))
        }
        val g = gathered(now)
        for (f in fingers) spot(canvas, f, kind, gather(now), HOLD_ALPHA + (TAP_ALPHA - HOLD_ALPHA) * g)
        return fading.isNotEmpty() || (fingers.isNotEmpty() && gatherSince != 0L && g < 1f)
    }

    private fun spot(canvas: Canvas, s: Spot, kind: Interaction, size: Float, alpha: Float) {
        val paint = paints.getValue(kind)
        paint.alpha = (alpha * 255).toInt()
        canvas.save()
        canvas.translate(s.x, s.y)
        canvas.scale(radius * size, radius * size)
        canvas.drawCircle(0f, 0f, 1f, paint)
        canvas.restore()
    }

    companion object {
        const val FADE_MS = 350L
        private const val KEY_SIZE = 0.4f
        private const val GATHER_MS = 120f
        private const val HOLD_ALPHA = 0.5f
        private const val TAP_ALPHA = 0.9f
        private const val MAX_FADING = 10

        private fun fade(c: Int, a: Float) = Color.argb((a * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

        fun color(kind: Interaction) = when (kind) {
            Interaction.MOVE -> Look.MOVING
            Interaction.CLICK -> Look.CLICKING
            Interaction.RIGHT_CLICK -> Look.RIGHT_CLICKING
            Interaction.SCROLL -> Look.SCROLLING
            Interaction.DRAG -> Look.DRAGGING
        }
    }
}
