package com.omarchehab.topcase

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.omarchehab.topcase.core.Box

/** Where [v] is within [above], whatever a finger on it does to its size. */
internal fun boxOf(v: View, above: Any?): Box {
    var x = 0f; var y = 0f
    var p: View = v
    while (p !== above) { x += p.left + p.translationX; y += p.top + p.translationY; p = p.parent as? View ?: break }
    val sx = if (v.parent?.parent is DockRow) v.scaleX else 1f // an icon has the Dock's size
    val dx = v.width * (sx - 1) / 2; val dy = v.height * (sx - 1) / 2
    return Box(x - dx, y - dy, x + v.width + dx, y + v.height + dy)
}

internal fun pictureOf(v: View): Bitmap =
    Bitmap.createBitmap(maxOf(1, v.width), maxOf(1, v.height), Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }

internal fun ramp(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
