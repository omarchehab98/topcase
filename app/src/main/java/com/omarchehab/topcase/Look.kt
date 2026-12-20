package com.omarchehab.topcase

import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable

/**
 * Topcase's colors, dark or light as the phone is. The screen is still; light means something is happening.
 * A color always means the same thing, see docs/VISION.md.
 */
object Look {
    class Palette(
        val appBg: Long, val panelBg: Long, val keyBg: Long, val specialBg: Long, val engaged: Long,
        val previewBg: Long, val previewEdge: Long, val text: Long, val muted: Long,
        val warn: Long, val recording: Long,
        val moving: Long, val clicking: Long, val rightClicking: Long, val scrolling: Long, val dragging: Long,
        val plateTop: Long, val plateBottom: Long, val plateEdgeTop: Long, val plateEdge: Long, val plateDots: Long,
    )

    private val night = Palette(
        appBg = 0xFF0D1117, panelBg = 0xFF090D12, keyBg = 0xFF1B2531, specialBg = 0xFF141B24, engaged = 0xFF2D3B4E,
        previewBg = 0xFF2A3646, previewEdge = 0xFF3D4C5E, text = 0xFFD7DEE7, muted = 0xFF7D8894,
        warn = 0xFFD29922, recording = 0xFFF85149,
        moving = 0xFF8B98A8, clicking = 0xFF58A6FF, rightClicking = 0xFFBC8CFF, scrolling = 0xFF39C5CF, dragging = 0xFFE3A03A,
        plateTop = 0xFF171D26, plateBottom = 0xFF11161D, plateEdgeTop = 0xFF46566A, plateEdge = 0xFF2B3644, plateDots = 0x2CB9C8DA,
    )
    private val day = Palette(
        appBg = 0xFFE9EDF2, panelBg = 0xFFDCE2EA, keyBg = 0xFFFFFFFF, specialBg = 0xFFCBD3DE, engaged = 0xFFA9B8CB,
        previewBg = 0xFFFFFFFF, previewEdge = 0xFFB4C0CE, text = 0xFF1A222D, muted = 0xFF4B5664,
        warn = 0xFF9A6700, recording = 0xFFCF222E,
        moving = 0xFF8B98A8, clicking = 0xFF4C9BFF, rightClicking = 0xFFA475F9, scrolling = 0xFF2FB9C4, dragging = 0xFFE3A03A,
        plateTop = 0xFFF8FAFC, plateBottom = 0xFFEEF2F6, plateEdgeTop = 0xFFC3CDD9, plateEdge = 0xFFA6B3C3, plateDots = 0x2C5B6B7E,
    )
    private var now = night

    var dark = true
        private set

    /** A phone on its side: little height, and a thumb at either end. */
    fun onSide(c: Configuration) = c.screenHeightDp < 500 && c.screenWidthDp >= 640

    /** Views take their colors as they are made, so this comes before any of them. */
    fun follow(c: Configuration) {
        dark = c.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        now = if (dark) night else day
    }

    val APP_BG get() = now.appBg.toInt()
    val PANEL_BG get() = now.panelBg.toInt()
    val KEY_BG get() = now.keyBg.toInt()
    val SPECIAL_BG get() = now.specialBg.toInt()
    /** The trackpad, and nothing else. */
    val PLATE_TOP get() = now.plateTop.toInt()
    val PLATE_BOTTOM get() = now.plateBottom.toInt()
    val PLATE_EDGE_TOP get() = now.plateEdgeTop.toInt()
    val PLATE_EDGE get() = now.plateEdge.toInt()
    val PLATE_DOTS get() = now.plateDots.toInt()
    val ENGAGED get() = now.engaged.toInt() // something that is on
    val PREVIEW_BG get() = now.previewBg.toInt()
    val PREVIEW_EDGE get() = now.previewEdge.toInt()

    /** What lies over the rest, so it has to stand out from any of it. */
    fun raised(density: Float, cornerDp: Int) = GradientDrawable().apply { setColor(PREVIEW_BG); cornerRadius = cornerDp * density; setStroke(density.toInt(), PREVIEW_EDGE) }

    val TEXT get() = now.text.toInt()
    val MUTED get() = now.muted.toInt()

    val WARN get() = now.warn.toInt()
    val RECORDING get() = now.recording.toInt() // the only red

    /** A key under a finger. */
    fun lit(color: Int) = mix(color, CLICKING, 0.28f)

    // The light under a finger.
    val MOVING get() = now.moving.toInt()
    val CLICKING get() = now.clicking.toInt()
    val RIGHT_CLICKING get() = now.rightClicking.toInt()
    val SCROLLING get() = now.scrolling.toInt()
    val DRAGGING get() = now.dragging.toInt()

    fun mix(a: Int, b: Int, t: Float): Int {
        fun part(shift: Int) = ((a ushr shift and 255) * (1 - t) + (b ushr shift and 255) * t).toInt() shl shift
        return (255 shl 24) or part(16) or part(8) or part(0)
    }
}
