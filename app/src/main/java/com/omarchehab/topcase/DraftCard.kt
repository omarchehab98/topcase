package com.omarchehab.topcase

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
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
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Edit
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
) : TextBox(context, R.drawable.ic_text, "Draft", onClear) {

    private val keys = KeyMapper()
    private var showing = false // it changes because the draft did, not the other way around
    private val field = Field(context)

    init {
        visibility = GONE
        field.setOnClickListener { onTap() }
        hold(field)
    }

    /** Space to keep at the left and right, for the halves of the keyboard. With the Dock too, so it stays where it is. */
    var between: Pair<Int, Int>? = null

    /** There is nothing in it to touch, so a finger there is on what is behind it. */
    var untouchable = true
        private set

    override fun dispatchTouchEvent(e: MotionEvent) =
        if (e.actionMasked == MotionEvent.ACTION_DOWN && untouchable) false else super.dispatchTouchEvent(e)

    /** [offered]: it shows with nothing in it yet, as the place where typing goes. */
    /** [aside]: kept, but out of sight while the keys type elsewhere. */
    fun show(draft: TextEdit, inUse: Boolean, listening: Boolean, offered: Boolean, aside: Boolean) {
        val shown = !aside && (draft.text.isNotEmpty() || listening || offered)
        if (shown && visibility == GONE) { alpha = 0f; ObjectAnimator.ofFloat(this, View.ALPHA, 1f).setDuration(APPEAR_MS).start() }
        visibility = if (shown) VISIBLE else GONE
        untouchable = draft.text.isEmpty() && !listening
        clearable = draft.text.isNotEmpty() && !listening // it is next to the button that stops, and can't be undone
        showing = true
        field.isEnabled = draft.text.isNotEmpty()
        if (inUse != field.isFocused) if (inUse) field.requestFocus() else field.clearFocus()
        field.inUse = inUse
        field.setTextColor(if (inUse) Look.TEXT else Look.MUTED)
        waits(field, listening)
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
            is Key.Shortcut -> key.edit?.let(::edit) ?: if (key.char.lowercaseChar() == 'z') {
                field.onTextContextMenuItem(if (Modifier.SHIFT in key.modifiers) android.R.id.redo else android.R.id.undo)
            } else Unit
        }
    }

    private fun edit(which: Edit) {
        when (which) {
            Edit.SELECT_ALL -> Selection.selectAll(field.text)
            Edit.COPY -> field.selected()?.let(copy)
            Edit.CUT -> field.selected()?.let { copy(it); field.insert("") }
            Edit.PASTE -> copied()?.let(field::insert)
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

        var inUse = false
            set(value) { if (field != value) { field = value; isCursorVisible = value; invalidate() } }

        init {
            gravity = Gravity.TOP or Gravity.START
            highlightColor = Look.ENGAGED
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            showSoftInputOnFocus = false
            // Nothing of it leaves the app or is written down.
            isSaveEnabled = false
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
            importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
            setTextClassifier(TextClassifier.NO_OP)
            textCursorDrawable = ColorDrawable(Color.TRANSPARENT) // see drawCaret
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
                android.R.id.copy -> { edit(Edit.COPY); setSelection(selectionEnd) }
                android.R.id.cut -> edit(Edit.CUT)
                android.R.id.paste, android.R.id.pasteAsPlainText -> edit(Edit.PASTE)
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
            drawCaret(canvas, this, lines.getPrimaryHorizontal(at), line)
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

    private companion object {
        const val SHORT_DP = 500
        const val APPEAR_MS = 150L
    }
}
