package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * An invisible strip over the phone's status bar. Apps can't switch the notification shade off, but an
 * accessibility overlay is drawn above the status bar, so the swipe that would open it lands here.
 */
class TopEdgeGuard(private val service: AccessibilityService) {

    private var strip: View? = null
    private var height = 0

    @SuppressLint("ClickableViewAccessibility") // it only passes touches on
    fun set(newHeight: Int, onTouch: (MotionEvent) -> Unit) {
        strip?.let { if (newHeight == height) { it.setOnTouchListener { _, e -> onTouch(e); true }; return } }
        val wm = service.getSystemService(WindowManager::class.java)
        strip?.let { runCatching { wm.removeViewImmediate(it) } }
        strip = null
        height = newHeight
        if (newHeight <= 0) return
        val v = View(service).apply { setOnTouchListener { _, e -> onTouch(e); true } }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, newHeight,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSPARENT,
        ).apply {
            gravity = Gravity.TOP
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        try { wm.addView(v, p); strip = v } catch (t: Throwable) { Log.e("TopcaseTopEdge", "no top edge guard", t) }
    }
}
