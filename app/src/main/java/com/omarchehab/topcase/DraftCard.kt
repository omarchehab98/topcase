package com.omarchehab.topcase

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.text.TextWatcher
import android.view.ActionMode
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.textclassifier.TextClassifier
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Key
import com.omarchehab.topcase.core.KeyMapper
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.TextEdit

/**
 * The draft, right above the Dock or the keyboard. A real text field, so a finger can place the caret and select as anywhere else,
 * but written by Topcase's own keys: the system keyboard never opens for it. The caret shows while the keys are its.
 */
@SuppressLint("ViewConstructor")
class DraftCard(
    context: Context,
    /** A finger landed on the text. */
    private val onTouch: () -> Unit,
    /** The finger has chosen a place in it. */
    onTap: () -> Unit,
    private val onChange: (TextEdit) -> Unit,
    private val copy: (String) -> Unit,
    private val copied: () -> String?,
    onClear: () -> Unit,
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val keys = KeyMapper()
    private var showing = false // it changes because the draft did, not the other way around
    private val field = Field(context)
    private val clear = ImageButton(context)

    init {
        gravity = Gravity.TOP
        visibility = GONE
        isClickable = true // a near miss isn't a click on the monitor
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = 12 * density }
        field.setOnClickListener { onTap() }
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_text); setColorFilter(Look.MUTED) },
            LayoutParams(dp(20), dp(20)).apply { setMargins(dp(14), dp(13), 0, 0) })
        field.setPadding(dp(10), dp(12), 0, dp(12))
        addView(field, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(clear.apply {
            setImageResource(R.drawable.ic_close); setColorFilter(Look.MUTED); contentDescription = "Clear"
            setBackgroundColor(Color.TRANSPARENT); isFocusable = false
            setOnClickListener { onClear() }
        }, LayoutParams(dp(48), dp(48)))
    }

    /** Space to keep at the left and right, for the halves of the keyboard. With the Dock too, so it stays where it is. */
    var between: Pair<Int, Int>? = null

    /** There is nothing in it to touch, so a finger there is on what is behind it. */
    val untouchable get() = clear.visibility != VISIBLE

    override fun dispatchTouchEvent(e: MotionEvent) =
        if (e.actionMasked == MotionEvent.ACTION_DOWN && untouchable) false else super.dispatchTouchEvent(e)

    /** [offered]: it shows with nothing in it yet, as the place where typing goes. */
    fun show(draft: TextEdit, inUse: Boolean, listening: Boolean, offered: Boolean) {
        val shown = draft.text.isNotEmpty() || listening || offered
        if (shown && visibility == GONE) { alpha = 0f; ObjectAnimator.ofFloat(this, View.ALPHA, 1f).setDuration(APPEAR_MS).start() }
        visibility = if (shown) VISIBLE else GONE
        clear.visibility = if (draft.text.isEmpty() && !listening) INVISIBLE else VISIBLE
        showing = true
        field.isEnabled = draft.text.isNotEmpty()
        if (inUse != field.isFocused) if (inUse) field.requestFocus() else field.clearFocus()
        field.inUse = inUse
        field.setTextColor(if (inUse) Look.TEXT else Look.MUTED)
        val wait = if (listening) "Listening…" else null
        if (field.hint != wait) field.hint = wait
        // Above the panel on a short screen it has one line and half the width, so there is trackpad to click a field with.
        val short = resources.configuration.screenHeightDp < SHORT_DP && between == null
        val lines = if (short) 1 else 5
        if (field.maxLines != lines) field.maxLines = lines
        val wide = if (short) resources.displayMetrics.widthPixels / 2 else LayoutParams.MATCH_PARENT
        (layoutParams as? MarginLayoutParams)?.let {
            val left = dp(12) + (between?.first ?: 0); val right = dp(12) + (between?.second ?: 0)
            if (it.width == wide && it.leftMargin == left && it.rightMargin == right) return@let
            it.width = wide; it.leftMargin = left; it.rightMargin = right
            layoutParams = it
        }
        field.become(draft)
        showing = false
    }

    /** Do what [key] does in a text field. */
    fun type(key: Key) {
        when (key) {
            is Key.Text -> field.insert(key.text)
            is Key.Caret -> field.press(if (key.right) AndroidKey.DPAD_RIGHT else AndroidKey.DPAD_LEFT, emptySet())
            is Key.Press ->
                if (key.code == AndroidKey.ENTER) field.insert("\n") else field.press(key.code, key.modifiers)
            is Key.Shortcut -> when (key.char.lowercaseChar()) {
                'a' -> type(Key.Edit.SELECT_ALL)
                'c' -> type(Key.Edit.COPY)
                'x' -> type(Key.Edit.CUT)
                'v' -> type(Key.Edit.PASTE)
                'z' -> field.onTextContextMenuItem(if (Modifier.SHIFT in key.modifiers) android.R.id.redo else android.R.id.undo)
            }
            Key.Edit.SELECT_ALL -> Selection.selectAll(field.text)
            Key.Edit.COPY -> field.selected()?.let(copy)
            Key.Edit.CUT -> field.selected()?.let { copy(it); field.insert("") }
            Key.Edit.PASTE -> copied()?.let(field::insert)
        }
    }

    /** Turns a word and a space before the caret into the end of a sentence, if that is what is there. */
    fun endSentence(): Boolean {
        val at = field.selectionStart
        if (at != field.selectionEnd || at < 2 || field.text[at - 1] != ' ' || !field.text[at - 2].isLetterOrDigit()) return false
        field.text.insert(at - 1, ".")
        return true
    }

    @SuppressLint("AppCompatCustomView")
    private inner class Field(context: Context) : EditText(context) {
        private var ready = false // Android reports a selection before this class exists
        private val ink = Paint().apply { color = Look.CLICKING }

        var inUse = false
            set(value) { if (field != value) { field = value; isCursorVisible = value; invalidate() } }

        init {
            background = null
            textSize = 16f
            gravity = Gravity.TOP or Gravity.START
            setHintTextColor(Look.MUTED)
            highlightColor = Look.ENGAGED
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            showSoftInputOnFocus = false
            // Nothing of it leaves the app or is written down.
            isSaveEnabled = false
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
            importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
            setTextClassifier(TextClassifier.NO_OP)
            // Android stops its own caret while the monitor has input focus, so this draws one that doesn't.
            textCursorDrawable = ColorDrawable(Color.TRANSPARENT)
            for (handle in listOf(textSelectHandle, textSelectHandleLeft, textSelectHandleRight)) handle?.setTint(Look.CLICKING)
            customSelectionActionModeCallback = Essentials
            customInsertionActionModeCallback = Essentials
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = report()
            })
            ready = true
        }

        private fun report() {
            if (ready && !showing && selectionStart >= 0) onChange(TextEdit(text.toString(), selectionStart, selectionEnd))
        }

        override fun onSelectionChanged(selStart: Int, selEnd: Int) {
            super.onSelectionChanged(selStart, selEnd)
            if (ready) { invalidate(); report() }
        }

        /** Takes over [draft], changing only what differs, so the caret and the scroll position hold still. */
        fun become(draft: TextEdit) {
            val old = text; val new = draft.text
            if (!new.contentEquals(old)) {
                if (new.isEmpty()) setText("") // also forgets what could be undone
                else {
                    val same = new.commonPrefixWith(old).length
                    val tail = new.drop(same).commonSuffixWith(old.drop(same)).length
                    old.replace(same, old.length - tail, new, same, new.length - tail)
                }
            }
            if (minOf(selectionStart, selectionEnd) != draft.start || maxOf(selectionStart, selectionEnd) != draft.end) {
                setSelection(draft.start, draft.end)
            }
        }

        fun insert(s: String) {
            val from = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
            val to = maxOf(selectionStart, selectionEnd).coerceAtLeast(0)
            text.replace(from, to, s)
            setSelection(from + s.length)
        }

        /** As a hardware keyboard would, so lines, words and Shift work the way Android has them. */
        fun press(code: Int, modifiers: Set<Modifier>) {
            val now = SystemClock.uptimeMillis()
            for (s in keys.forCombo(modifiers, code)) dispatchKeyEvent(
                KeyEvent(now, now, if (s.down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, s.keyCode, 0, s.metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0)
            )
        }

        fun selected(): String? {
            val from = minOf(selectionStart, selectionEnd); val to = maxOf(selectionStart, selectionEnd)
            return if (from in 0 until to) text.substring(from, to) else null
        }

        @SuppressLint("ClickableViewAccessibility") // only watched
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN && isEnabled) onTouch()
            return super.onTouchEvent(event)
        }

        /** From Android's own toolbar. */
        override fun onTextContextMenuItem(id: Int): Boolean {
            when (id) {
                android.R.id.copy -> { type(Key.Edit.COPY); setSelection(selectionEnd) }
                android.R.id.cut -> type(Key.Edit.CUT)
                android.R.id.paste, android.R.id.pasteAsPlainText -> type(Key.Edit.PASTE)
                else -> return super.onTextContextMenuItem(id)
            }
            return true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val at = selectionStart
            val lines = layout ?: return
            if (!inUse || at < 0 || at != selectionEnd) return
            val line = lines.getLineForOffset(at)
            val w = 2 * density
            val x = totalPaddingLeft + lines.getPrimaryHorizontal(at).coerceIn(0f, (width - totalPaddingLeft - totalPaddingRight - w).coerceAtLeast(0f))
            canvas.drawRect(x, (totalPaddingTop + lines.getLineTop(line)).toFloat(), x + w, (totalPaddingTop + lines.getLineBottom(line)).toFloat(), ink)
        }
    }

    /** Leaves out what would lead away, such as searching the web or other apps' actions: those open on the phone. */
    private object Essentials : ActionMode.Callback {
        private val keep = setOf(android.R.id.cut, android.R.id.copy, android.R.id.paste, android.R.id.selectAll)

        private fun trim(menu: Menu) = (menu.size() - 1 downTo 0).map(menu::getItem).filter { it.itemId !in keep }
            .forEach { it.isVisible = false }

        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean { trim(menu); return true }
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean { trim(menu); return true }
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false
        override fun onDestroyActionMode(mode: ActionMode) {}
    }

    private fun dp(v: Int) = (v * density).toInt()

    private companion object {
        const val SHORT_DP = 500
        const val APPEAR_MS = 150L
    }
}
