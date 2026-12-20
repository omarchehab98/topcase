package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * What the trackpad looks like: a plate set into the phone, with an edge, as on a laptop. Only the trackpad has it, so
 * wherever it is, the finger moves the pointer, and wherever it isn't, it doesn't. It takes no touches: the edges of the phone
 * are trackpad too.
 */
@SuppressLint("ViewConstructor")
class Plate(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val at = RectF()
    private val ground = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density }

    init { dots.shader = BitmapShader(tile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }

    /** Where it is now, or null for nowhere, and whether it is still on its way, along with the panels. */
    var place: () -> Pair<RectF?, Boolean> = { null to false }

    private fun lay(r: RectF) {
        if (r == at) return
        at.set(r)
        // Lit from above, as a thing lying on a desk is.
        ground.shader = LinearGradient(0f, r.top, 0f, r.bottom, Look.PLATE_TOP, Look.PLATE_BOTTOM, Shader.TileMode.CLAMP)
        edge.shader = LinearGradient(0f, r.top, 0f, r.bottom, Look.PLATE_EDGE_TOP, Look.PLATE_EDGE, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val (to, moves) = place()
        if (moves) postInvalidateOnAnimation()
        lay(to ?: return at.setEmpty())
        val round = ROUND_DP * density
        canvas.drawRoundRect(at, round, round, ground)
        canvas.drawRoundRect(at, round, round, dots)
        val half = edge.strokeWidth / 2
        canvas.drawRoundRect(at.left + half, at.top + half, at.right - half, at.bottom - half, round - half, round - half, edge)
    }

    /** A grid of dots, which says "surface" from the corner of an eye, and stays out of the way of words. */
    private fun tile(): Bitmap {
        val side = (STEP_DP * density).toInt()
        return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawCircle(side / 2f, side / 2f, DOT_DP * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Look.PLATE_DOTS })
        }
    }

    private companion object {
        const val ROUND_DP = 24
        const val STEP_DP = 10
        const val DOT_DP = 0.9f
    }
}
