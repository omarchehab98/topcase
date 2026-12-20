package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.omarchehab.topcase.core.FanLayout
import com.omarchehab.topcase.core.GestureRecognizer
import com.omarchehab.topcase.core.Interaction
import com.omarchehab.topcase.core.InteractionTracker
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.PadPhase
import kotlin.math.hypot

/**
 * The far controls, brought to the finger: lift it after moving the pointer, clicking, or reading on in reader
 * mode, and they fan out around it. Tap one, or go on and they are gone.
 *
 * They come only once the next tap or stroke would have begun, and can be tapped only once they could have been
 * seen, so whatever follows at once goes to the monitor as if they weren't there.
 *
 * They lie on the trackpad and it keeps every touch. Only a tap on one is kept from the monitor; a touch that
 * starts there and moves is the trackpad's from its first point.
 */
@SuppressLint("ViewConstructor")
class Fan(
    context: Context,
    private val buttons: () -> List<Button>,
    /** The free trackpad, or null if this is no time to open. */
    private val room: () -> RectF?,
    private val log: (String) -> Unit,
) : FrameLayout(context) {

    class Button(val icon: Int, val label: String, val run: () -> Unit)

    private val density = resources.displayMetrics.density
    private val touch = InteractionTracker().apply { dragReachPx = GestureRecognizer.DRAG_REACH_DP * resources.displayMetrics.density }
    private var liftX = 0f
    private var liftY = 0f
    private var downX = 0f
    private var downY = 0f
    private var openedMs = 0L
    private var tappedMs = 0L
    private var again = false // a second tap on a button that is gone
    private var shown = emptyMap<View, Button>()
    private var pressed: View? = null
    private val held = ArrayList<PadFrame>() // of a touch on a button, until it is a tap or not

    private val lifted = Runnable { open() }
    private val unused = Runnable { close() }

    val isOpen get() = shown.isNotEmpty()
    var reader by touch::reader

    /** Sees the trackpad's touches first and hands on, through [pass], those that are its own. */
    fun onFrame(f: PadFrame, pass: (PadFrame) -> Unit) {
        touch.onFrame(f)
        val lone = f.pointerCount == 1
        if (f.phase == PadPhase.DOWN && lone) again = f.timeMs - tappedMs < AGAIN_MS && hypot(f.x - downX, f.y - downY) <= SIZE_DP * density
        if (again) return
        if (f.phase == PadPhase.DOWN && lone) {
            removeCallbacks(lifted); removeCallbacks(unused)
            downX = f.x; downY = f.y
            pressed = shown.keys.takeIf { f.timeMs - openedMs >= SEEN_MS }
                ?.firstOrNull { hypot(f.x - middleX(it), f.y - middleY(it)) <= SIZE_DP * density / 2 }
            pressed?.animate()?.scaleX(0.9f)?.scaleY(0.9f)?.setDuration(60)?.start() ?: close()
        }
        val on = pressed
        if (on != null) {
            held += f
            val still = lone && hypot(f.x - downX, f.y - downY) <= SLOP_DP * density
            if (still && f.phase != PadPhase.UP) return
            pressed = null
            val touch = held.toList(); held.clear()
            val button = shown[on]
            close()
            if (still && button != null && !f.cancelled) {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                log("fan-tap")
                tappedMs = f.timeMs
                button.run()
            } else touch.forEach(pass)
            return
        }
        if (f.phase == PadPhase.UP && lone && (touch.movedPointer || touch.current == Interaction.CLICK || reader && touch.current == Interaction.SCROLL)) {
            liftX = f.x; liftY = f.y
            postDelayed(lifted, WAIT_MS)
        }
        pass(f)
    }

    private fun open() {
        val room = room() ?: return
        if (isOpen) return
        val size = (SIZE_DP * density).toInt()
        val all = buttons()
        val at = FanLayout.around(liftX.coerceIn(room.left, room.right) - room.left, liftY.coerceIn(room.top, maxOf(room.top, room.bottom)), all.size, REACH_DP * density, size / 2f + 6 * density, room.width(), room.top, room.bottom)
            .map { it.copy(x = it.x + room.left) }
        if (at.isEmpty()) return
        shown = all.withIndex().associate { (i, b) ->
            val v = ImageView(context).apply {
                setImageResource(b.icon); setColorFilter(Look.TEXT)
                scaleType = ImageView.ScaleType.CENTER; contentDescription = b.label
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Look.KEY_BG) }
                translationX = liftX - size / 2; translationY = liftY - size / 2
                alpha = 0f; scaleX = 0.4f; scaleY = 0.4f
                tag = at[i]
            }
            addView(v, LayoutParams(size, size))
            v.animate().translationX(at[i].x - size / 2).translationY(at[i].y - size / 2).alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(i * 25L).setDuration(200).setInterpolator(OvershootInterpolator(1.2f)).start()
            v to b
        }
        openedMs = SystemClock.uptimeMillis()
        postDelayed(unused, UNUSED_MS)
        log("fan-open")
    }

    fun close() {
        removeCallbacks(unused)
        for (v in shown.keys) v.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setStartDelay(0).setDuration(120)
            .setInterpolator(DecelerateInterpolator()).withEndAction { removeView(v) }.start()
        shown = emptyMap()
    }

    /** The trackpad is going away: forget the touch too. */
    fun stop() { removeCallbacks(lifted); pressed = null; held.clear(); close() }

    private fun middleX(v: View) = (v.tag as com.omarchehab.topcase.core.Point).x
    private fun middleY(v: View) = (v.tag as com.omarchehab.topcase.core.Point).y

    companion object {
        /**
         * Longer than a second tap may take, so double clicks and drags are through. From recorded use: 11 of 16 taps after a move, and half the strokes, begin before this. Waiting longer would
         * flicker less and feel slower.
         */
        const val WAIT_MS = 400L
        /** Nobody aims at something sooner than this after it appears. */
        const val SEEN_MS = 200L
        const val AGAIN_MS = 350L // a second tap comes sooner
        const val UNUSED_MS = 4000L
        private const val SLOP_DP = 8
        private const val SIZE_DP = 52
        private const val REACH_DP = 84 // most clicks after a move land within 25 of it
    }
}
