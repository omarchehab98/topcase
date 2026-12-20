package com.omarchehab.topcase

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import com.omarchehab.topcase.core.TextEdit

/**
 * The draft, right above the Dock or the keyboard. The caret shows while the keys are its.
 */
@SuppressLint("ViewConstructor")
class DraftCard(
    context: Context,
    onTouch: () -> Unit,
    /** The finger has chosen a place in it. */
    onTap: () -> Unit,
    onChange: (TextEdit) -> Unit,
    copy: (String) -> Unit,
    copied: () -> String?,
    onClear: () -> Unit,
) : TextBox(context, R.drawable.ic_text, "Draft", lines = true, onClear) {

    init {
        visibility = GONE
        this.onTouch = onTouch; this.onChange = onChange; this.copy = copy; this.copied = copied
        field.setOnClickListener { onTap() }
    }

    /** Space to keep at the left and right, for the halves of the keyboard. With the Dock too, so it stays where it is. */
    var between: Pair<Int, Int>? = null

    /** There is nothing in it to touch, so a finger there is on what is behind it. */
    var untouchable = true
        private set

    override fun dispatchTouchEvent(e: MotionEvent) =
        if (e.actionMasked == MotionEvent.ACTION_DOWN && untouchable) false else super.dispatchTouchEvent(e)

    /** [offered]: it shows with nothing in it yet, as the place where typing goes. [aside]: kept, but out of sight while the keys type elsewhere. */
    fun show(draft: TextEdit, inUse: Boolean, listening: Boolean, offered: Boolean, aside: Boolean) {
        val shown = !aside && (draft.text.isNotEmpty() || listening || offered)
        if (shown && visibility == GONE) { alpha = 0f; ObjectAnimator.ofFloat(this, View.ALPHA, 1f).setDuration(APPEAR_MS).start() }
        visibility = if (shown) VISIBLE else GONE
        untouchable = draft.text.isEmpty() && !listening
        clearable = draft.text.isNotEmpty() && !listening // it is next to the button that stops, and can't be undone
        field.isEnabled = draft.text.isNotEmpty()
        field.setTextColor(if (inUse) Look.TEXT else Look.MUTED)
        waits(listening)
        // Above the panel on a short screen it has one line and half the width, so there is trackpad to click a field with.
        val short = resources.configuration.screenHeightDp < SHORT_DP && between == null
        val lines = if (short) 1 else 5
        if (field.maxLines != lines) field.maxLines = lines
        val wide = if (short) resources.displayMetrics.widthPixels / 2 else LayoutParams.MATCH_PARENT
        (layoutParams as? MarginLayoutParams)?.let {
            val left = dp(14) + (between?.first ?: 0); val right = dp(14) + (between?.second ?: 0)
            if (it.width == wide && it.leftMargin == left && it.rightMargin == right) return@let
            it.width = wide; it.leftMargin = left; it.rightMargin = right
            layoutParams = it
        }
        write(draft, inUse)
    }

    /** Turns a word and a space before the caret into the end of a sentence, if that is what is there. */
    fun endSentence(): Boolean {
        val at = field.selectionStart
        if (at != field.selectionEnd || at < 2 || field.text[at - 1] != ' ' || !field.text[at - 2].isLetterOrDigit()) return false
        field.text.insert(at - 1, ".")
        return true
    }

    private companion object {
        const val SHORT_DP = 500
        const val APPEAR_MS = 150L
    }
}
