package com.omarchehab.topcase

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.WindowManager

/**
 * Draws the pointer on the monitor so the user can see where they're pointing. Uses a
 * TYPE_ACCESSIBILITY_OVERLAY window attached to that display's context — available to an enabled
 * accessibility service without SYSTEM_ALERT_WINDOW. All view ops run on the main thread.
 */
class PointerOverlay(private val serviceContext: Context, /** It is holding or picking something. */ private val busy: () -> Boolean = { false }) {

    private val main = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var view: PointerView? = null
    private var params: WindowManager.LayoutParams? = null
    private var attachedDisplayId = -1

    private var reader = false

    fun setReader(on: Boolean) = main.post { reader = on; view?.reader = on; showNow() }

    /** Otherwise it goes once the trackpad is left alone, so that a mouse has the only arrow. */
    var stays = true
        set(on) { field = on; show() }

    /** Out of sight, or about to be. */
    var isResting = false
        private set

    fun show() = main.post { showNow() }

    private val hide = object : Runnable {
        override fun run() { if (busy()) { main.postDelayed(this, REST_MS); return }; isResting = true; view?.animate()?.alpha(0f)?.setDuration(FADE_MS) }
    }

    private fun showNow() {
        main.removeCallbacks(hide)
        isResting = false
        view?.run { animate().cancel(); alpha = 1f }
        if (!stays) main.postDelayed(hide, REST_MS)
    }

    fun attach(display: Display) = main.post {
        if (attachedDisplayId == display.displayId && view != null) return@post
        detachNow()
        try {
            val ctx = serviceContext.createDisplayContext(display)
            val wm = ctx.getSystemService(WindowManager::class.java)
            val v = PointerView(ctx).also { it.reader = reader }
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }
            wm.addView(v, p)
            windowManager = wm
            view = v
            params = p
            attachedDisplayId = display.displayId
            showNow()
            Log.i(TAG, "pointer overlay attached to display ${display.displayId}")
        } catch (t: Throwable) {
            Log.e(TAG, "failed to attach pointer overlay", t)
        }
    }

    fun moveTo(x: Float, y: Float) = main.post {
        val wm = windowManager ?: return@post
        val v = view ?: return@post
        val p = params ?: return@post
        showNow()
        p.x = x.toInt()
        p.y = y.toInt()
        runCatching { wm.updateViewLayout(v, p) }
    }


    /** Over what has been shown since. */
    fun raise() = main.post {
        val wm = windowManager ?: return@post
        val v = view ?: return@post
        runCatching { wm.removeViewImmediate(v); wm.addView(v, params) }
    }

    fun detach() = main.post { detachNow() }

    private fun detachNow() {
        val wm = windowManager
        val v = view
        if (wm != null && v != null) runCatching { wm.removeView(v) }
        windowManager = null
        view = null
        params = null
        attachedDisplayId = -1
    }

    private companion object {
        const val TAG = "TopcasePointer"
        const val REST_MS = 2000L
        const val FADE_MS = 200L
    }
}
