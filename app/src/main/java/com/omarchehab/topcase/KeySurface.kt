package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.omarchehab.topcase.core.KeyPicker
import com.omarchehab.topcase.core.KeySpot
import kotlin.math.abs

/**
 * The area with the keys. It takes every touch itself and gives it to the key that was meant ([KeyPicker]).
 *  - Fast typing: pressing the next key types the previous one, so letters never swap or get lost.
 *  - Sliding from one character to another types the one under the finger at the end.
 *  - Sliding along the space bar moves the caret.
 */
@SuppressLint("ViewConstructor")
class KeySurface(
    context: Context,
    private val odds: () -> Odds?,
    /** Returns whether it could. */
    private val moveCaret: (right: Boolean) -> Boolean,
) : LinearLayout(context) {

    /** How likely each letter is now, and whether a word has begun. */
    class Odds(val midWord: Boolean, val of: (Char) -> Float)

    private class Finger(var key: KeyButton?, var x: Float) { var sliding = false }

    private val fingers = HashMap<Int, Finger>()
    private val density = resources.displayMetrics.density

    init { orientation = VERTICAL; isClickable = true }

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility") // keys handle their own clicks
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                for (f in fingers.values) { f.key?.finish(); f.key = null }
                val key = keyAt(e.getX(i), e.getY(i), odds())
                fingers[e.getPointerId(i)] = Finger(key, e.getX(i))
                key?.press()
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) {
                fingers[e.getPointerId(p)]?.let { moved(it, e.getX(p), e.getY(p)) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingers.remove(e.getPointerId(i))?.key?.finish()
            MotionEvent.ACTION_CANCEL -> { for (f in fingers.values) f.key?.release(); fingers.clear() }
        }
        return true
    }

    private fun moved(f: Finger, x: Float, y: Float) {
        if (f.sliding) {
            while (abs(x - f.x) >= STEP_DP * density) {
                val right = x > f.x
                f.x += (if (right) STEP_DP else -STEP_DP) * density
                if (moveCaret(right)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
            }
            return
        }
        val key = f.key ?: return
        if (key.movesCaret) {
            if (abs(x - f.x) < SLIDE_DP * density) return
            key.release(); f.key = null
            f.sliding = true; f.x = x
            return
        }
        val spot = spot(key)
        val slop = SLOP_DP * density
        if (x in spot.left - slop..spot.right + slop && y in spot.top - slop..spot.bottom + slop) return
        key.release()
        f.key = if (key.isCharacter) keyAt(x, y, null)?.takeIf { it.isCharacter }?.also { it.press(quiet = true) } else null
    }

    private fun keyAt(x: Float, y: Float, odds: Odds?): KeyButton? {
        val keys = all
        return KeyPicker.pick(keys.map(::spot), x, y, AIM_UP_DP * density, MAX_GAP_DP * density, odds?.of, odds?.midWord == true)?.let { keys[it] }
    }

    val all: List<KeyButton> get() = mutableListOf<KeyButton>().also { collect(this, it) }

    /** Only what is shown: a hidden row keeps its old place, on top of the keys that moved there. */
    private fun collect(g: ViewGroup, out: MutableList<KeyButton>) {
        for (v in (0 until g.childCount).map(g::getChildAt).filter { it.visibility == VISIBLE }) when (v) {
            is KeyButton -> if (v.width > 0) out += v
            is ViewGroup -> if (v.visibility == VISIBLE) collect(v, out)
        }
    }

    private fun spot(key: KeyButton): KeySpot {
        var x = 0f; var y = 0f
        var v: View = key
        while (v !== this) { x += v.left; y += v.top; v = v.parent as? View ?: break }
        val c = key.text.singleOrNull()?.takeIf { key.isCharacter }
        val kind = if (c != null && c in '0'..'9') KeySpot.Kind.DIGIT else if (key.deletes) KeySpot.Kind.BACKSPACE else KeySpot.Kind.OTHER
        return KeySpot(x, y, x + key.width, y + key.height, c?.takeIf { it.lowercaseChar() in 'a'..'z' }, kind)
    }

    private companion object {
        const val AIM_UP_DP = 3f
        const val MAX_GAP_DP = 24f
        const val SLOP_DP = 8f
        const val SLIDE_DP = 14f // before a press on space becomes a slide
        const val STEP_DP = 9f   // per character
    }
}
