package com.omarchehab.topcase

/**
 * Topcase's colors. The screen is dark and still; light means something is happening.
 * A color always means the same thing, see docs/VISION.md.
 */
object Look {
    val APP_BG = 0xFF0D1117.toInt()
    val PAD_BG = 0xFF0B0F15.toInt()
    val PANEL_BG = 0xFF090D12.toInt()
    val SURFACE = 0xFF151C26.toInt()
    val KEY_BG = 0xFF1B2531.toInt()
    val SPECIAL_BG = 0xFF141B24.toInt()
    val ENGAGED = 0xFF2D3B4E.toInt() // a modifier that is on

    val TEXT = 0xFFD7DEE7.toInt()
    val MUTED = 0xFF7D8894.toInt()

    val GOOD = 0xFF3FB950.toInt()
    val WARN = 0xFFD29922.toInt()
    val RECORDING = 0xFFF85149.toInt() // the only red

    /** A key under a finger. */
    fun lit(color: Int) = mix(color, CLICKING, 0.28f)

    // The light under a finger.
    val MOVING = 0xFF8B98A8.toInt()
    val CLICKING = 0xFF58A6FF.toInt()
    val RIGHT_CLICKING = 0xFFBC8CFF.toInt()
    val SCROLLING = 0xFF39C5CF.toInt()
    val DRAGGING = 0xFFE3A03A.toInt()

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun part(shift: Int) = ((a ushr shift and 255) * (1 - t) + (b ushr shift and 255) * t).toInt() shl shift
        return (255 shl 24) or part(16) or part(8) or part(0)
    }
}
