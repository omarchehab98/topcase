package com.example.deskpad

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import com.example.deskpad.core.Interaction
import com.example.deskpad.core.InteractionTracker
import com.example.deskpad.core.PadFrame
import com.example.deskpad.core.PadPhase

/**
 * Soft light under each finger, colored by what the touch is doing. It fades when the fingers lift, and
 * a click swells first so it can be told from simply letting go.
 */
class TouchGlow(density: Float) {

    private class Spot(val x: Float, val y: Float)
    private class Fading(val spot: Spot, val kind: Interaction, val since: Long)

    private val radius = 80 * density
    private val tracker = InteractionTracker()
    private var fingers = emptyList<Spot>()
    private val fading = ArrayDeque<Fading>()
    private var kind = Interaction.MOVE
    private var down = false
    private val paints = Interaction.entries.associateWith { k ->
        val c = color(k)
        Paint().apply {
            // A circle of radius 1, scaled when drawn.
            shader = RadialGradient(0f, 0f, 1f, intArrayOf(c, fade(c, 0.45f), fade(c, 0f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        }
    }

    fun touch(e: MotionEvent, frame: PadFrame) {
        kind = tracker.onFrame(frame)
        if (frame.phase == PadPhase.DOWN) down = true
        if (!down) return // a finger left over after the gesture ended does nothing, so it doesn't glow
        fingers = List(e.pointerCount) { Spot(e.getX(it), e.getY(it)) }
        if (frame.phase == PadPhase.UP) {
            down = false
            for (f in fingers) fading.addLast(Fading(f, kind, frame.timeMs))
            while (fading.size > MAX_FADING) fading.removeFirst()
            fingers = emptyList()
        }
    }

    /** Returns whether it needs drawing again. */
    fun draw(canvas: Canvas, now: Long): Boolean {
        while (fading.isNotEmpty() && now - fading.first().since > FADE_MS) fading.removeFirst()
        for (f in fading) {
            val t = ((now - f.since) / FADE_MS.toFloat()).coerceIn(0f, 1f)
            val tapped = f.kind == Interaction.CLICK || f.kind == Interaction.RIGHT_CLICK
            val size = if (tapped) 1f + 0.5f * (1 - (1 - t) * (1 - t)) else 1f
            spot(canvas, f.spot, f.kind, size, (if (tapped) TAP_ALPHA else HOLD_ALPHA) * (1 - t))
        }
        for (f in fingers) spot(canvas, f, kind, 1f, HOLD_ALPHA)
        return fading.isNotEmpty()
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
        private const val HOLD_ALPHA = 0.5f
        private const val TAP_ALPHA = 0.9f
        private const val MAX_FADING = 10

        private fun fade(c: Int, a: Float) = Color.argb((a * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

        /** Red is left out: it means recording. */
        fun color(kind: Interaction) = when (kind) {
            Interaction.MOVE -> 0xFF8B98A8.toInt()        // gray
            Interaction.CLICK -> 0xFF58A6FF.toInt()       // blue
            Interaction.RIGHT_CLICK -> 0xFFBC8CFF.toInt() // purple
            Interaction.SCROLL -> 0xFF39C5CF.toInt()      // teal
            Interaction.DRAG -> 0xFFE3A03A.toInt()        // amber
        }
    }
}
