package com.omarchehab.topcase

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What was copied, as a stack of cards with the newest on top. A swipe to the left takes the top card off, a faster one
 * several; to the right they come back.
 */
@SuppressLint("ViewConstructor")
class ClipDeck(
    context: Context,
    private val onPaste: (String) -> Unit,
    private val onHold: (String, TextView) -> Unit,
) : FrameLayout(context) {

    private class Card(val clip: String, val view: TextView, val ground: GradientDrawable)

    private var cards = emptyList<Card>()
    private var at = 0f // the number of the card on top; in between while they move
    private var settling: ValueAnimator? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var speed: VelocityTracker? = null
    private var downX = 0f
    private var downAt = 0f
    private var dragging = false

    val top: String? get() = cards.getOrNull(at.roundToInt())?.clip
    val topCard: TextView? get() = cards.getOrNull(at.roundToInt())?.view

    private val cardWidth get() = (width - 2 * dp(PEEK_DP)).coerceAtLeast(1)
    private val step get() = (cardWidth + dp(PEEK_DP)).toFloat()

    /** [fresh]: the first one has just been copied, and lands on the stack. [marked] is what was searched for. */
    fun show(clips: List<String>, fresh: Boolean, marked: String) {
        settling?.cancel()
        val before = top; val first = cards.firstOrNull()?.clip
        removeAllViews()
        cards = clips.map { make(it, marked) }
        for (c in cards.asReversed()) addView(c.view, LayoutParams(cardWidth, LayoutParams.MATCH_PARENT))
        val stays = clips.indexOf(before).takeIf { it >= 0 } ?: at.roundToInt()
        val newer = clips.firstOrNull() != first && clips.indexOf(first) != -1 // than all that was here, so it is what shows
        at = if (newer || marked.isNotEmpty()) 0f else stays.coerceIn(0, maxOf(0, clips.size - 1)).toFloat()
        if (fresh && isShown && clips.size > 1) { at = 1f; settle(0) }
        place()
    }

    fun toTop() { settling?.cancel(); at = 0f; place() }

    private fun make(clip: String, marked: String): Card {
        val ground = GradientDrawable().apply { cornerRadius = dp(12).toFloat() }
        val view = TextView(context).apply {
            text = excerpt(clip, marked)
            setTextColor(Look.MUTED); textSize = 12f; typeface = Typeface.MONOSPACE // so it isn't taken for keys
            includeFontPadding = false
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(2), dp(14), dp(2))
            background = ground
            isHapticFeedbackEnabled = false // the popover has its own
        }
        return Card(clip, view, ground).also { card ->
            view.setOnClickListener { val i = cards.indexOf(card); if (i == at.roundToInt()) onPaste(clip) else settle(i) }
            view.setOnLongClickListener { onHold(clip, view); true }
        }
    }

    /** The beginning, or the part around what was searched for, marked. */
    private fun excerpt(clip: String, marked: String): CharSequence {
        val text = clip.trim()
        val found = if (marked.isEmpty()) -1 else text.indexOf(marked, ignoreCase = true)
        val from = if (found > BEFORE) found - BEFORE / 2 else 0
        val shown = (if (from > 0) "…" else "") + text.substring(from, minOf(text.length, from + LONGEST))
        if (found < 0) return shown
        val start = found - from + if (from > 0) 1 else 0
        return SpannableString(shown).apply { setSpan(BackgroundColorSpan(Look.ENGAGED), start, minOf(length, start + marked.length), 0) }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        place()
    }

    /** The cards have their size from the first frame, which [ClipWave] takes them from. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (MeasureSpec.getSize(widthMeasureSpec) - 2 * dp(PEEK_DP)).coerceAtLeast(1); val h = MeasureSpec.getSize(heightMeasureSpec)
        for (c in cards) {
            c.view.layoutParams.width = w
            val lines = ((h - c.view.paddingTop - c.view.paddingBottom) / c.view.lineHeight).coerceAtLeast(1)
            if (c.view.maxLines != lines) c.view.maxLines = lines
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun place() {
        val w = cardWidth.toFloat()
        for ((i, c) in cards.withIndex()) {
            val d = i - at
            val shown = d > -1f && d < BEHIND + 1
            c.view.visibility = if (shown) VISIBLE else INVISIBLE
            if (!shown) continue
            val under = d.coerceAtLeast(0f)
            c.view.pivotX = w; c.view.pivotY = height / 2f
            c.view.translationX = if (d < 0) d * step else minOf(under, BEHIND.toFloat()) * dp(PEEK_DP)
            val size = 1 - SHRINK * under
            c.view.scaleX = size; c.view.scaleY = size
            c.view.alpha = (BEHIND + 1 - under).coerceIn(0f, 1f)
            c.ground.setColor(Look.mix(Look.KEY_BG, Look.PANEL_BG, (DIM * under).coerceAtMost(1f)))
            c.view.setTextColor((Look.MUTED and 0xFFFFFF) or ((255 * (1 - under).coerceIn(0f, 1f)).toInt() shl 24))
        }
    }

    private fun moveTo(x: Float) {
        val before = at.roundToInt()
        at = x
        if (at.roundToInt() != before && at.roundToInt() in cards.indices) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        place()
    }

    private fun settle(to: Int) {
        settling?.cancel()
        settling = ValueAnimator.ofFloat(at, to.toFloat()).apply {
            duration = DockRow.MOVE_MS + 40; interpolator = DockRow.EASE
            addUpdateListener { moveTo(it.animatedValue as Float) }
            start()
        }
    }

    // ---- the finger ----

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        follow(e)
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility") // the cards are what is clicked
    override fun onTouchEvent(e: MotionEvent): Boolean { follow(e); return true }

    private fun follow(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                settling?.cancel()
                speed?.recycle(); speed = VelocityTracker.obtain()
                downX = e.x; downAt = at; dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.x - downX) > slop && cards.size > 1) { dragging = true; downX = e.x; parent?.requestDisallowInterceptTouchEvent(true) }
                if (dragging) {
                    val x = downAt - (e.x - downX) / step; val last = cards.size - 1f
                    moveTo(if (x < 0) x * PULL else if (x > last) last + (x - last) * PULL else x)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val v = speed?.run { addMovement(e); computeCurrentVelocity(1000); xVelocity } ?: 0f
                speed?.recycle(); speed = null
                val from = downAt.roundToInt()
                var to = (at - v * CARRY_S / step).roundToInt()
                if (dragging && to == from && abs(v) > dp(FLICK_DP)) to = if (v < 0) from + 1 else from - 1
                if (cards.isNotEmpty() && (dragging || at != from.toFloat())) settle(to.coerceIn(0, cards.size - 1))
                dragging = false
                return
            }
        }
        speed?.addMovement(e)
    }

    override fun onDetachedFromWindow() { settling?.cancel(); super.onDetachedFromWindow() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val PEEK_DP = 12    // how much of the next card shows
        const val BEHIND = 2      // how many show behind the top one
        const val SHRINK = 0.08f
        const val DIM = 0.3f
        const val PULL = 0.25f    // past either end
        const val CARRY_S = 0.25f // how far a flick goes on
        const val FLICK_DP = 250
        const val LONGEST = 1200
        const val BEFORE = 40
    }
}
