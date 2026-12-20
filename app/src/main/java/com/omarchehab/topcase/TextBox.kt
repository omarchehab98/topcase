package com.omarchehab.topcase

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
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.textclassifier.TextClassifier
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Edit
import com.omarchehab.topcase.core.Key
import com.omarchehab.topcase.core.KeyMapper
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.TextEdit

/**
 * Where text is written with Topcase's own keys, the same everywhere: a card with the icon of what it is for, the words
 * or, before there are any, its name, and "Clear" once there is something to clear. It holds a real text field, so a finger can
 * place the caret and select as anywhere else, but the system keyboard never opens for it.
 */
@SuppressLint("ViewConstructor")
abstract class TextBox(context: Context, icon: Int, private val name: String, private val lines: Boolean, onClear: () -> Unit) : LinearLayout(context) {

    protected val density = resources.displayMetrics.density
    /** A finger landed on the text. */
    var onTouch: () -> Unit = {}
    var onChange: (TextEdit) -> Unit = {}
    var copy: (String) -> Unit = {}
    var copied: () -> String? = { null }

    private val keys = KeyMapper()
    private var showing = false // it changes because it is told to, not by hand
    private val ink = Paint().apply { color = Look.CLICKING }
    private val clear = ImageButton(context).apply {
        setImageResource(R.drawable.ic_close); setColorFilter(Look.MUTED); contentDescription = "Clear"
        background = null; isFocusable = false
        setOnClickListener { onClear() }
    }

    var clearable
        get() = clear.visibility == VISIBLE
        set(value) { clear.visibility = if (value) VISIBLE else INVISIBLE }

    protected val field = Field(context).apply {
        background = null
        textSize = 16f
        setHintTextColor(Look.MUTED)
        hint = name
        minHeight = dp(48)
        setPadding(dp(14), dp(12), 0, dp(12))
    }

    init {
        gravity = Gravity.TOP
        isClickable = true // a near miss isn't for what is behind it
        background = GradientDrawable().apply { setColor(Look.KEY_BG); cornerRadius = DockPanel.ROUND_DP * density }
        addView(ImageView(context).apply { setImageResource(icon); setColorFilter(Look.MUTED) },
            LayoutParams(dp(24), dp(24)).apply { setMargins(dp(12), dp(12), 0, dp(12)) })
        addView(field, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(clear, LayoutParams(dp(48), dp(48)))
    }

    /** What it says with no words in it yet. */
    protected fun waits(listening: Boolean, told: String? = null) {
        val says = told ?: if (listening) "Listening…" else name
        if (field.hint != says) field.hint = says
    }

    /** Shows [edit], which is not a change made here. */
    protected fun write(edit: TextEdit, inUse: Boolean) {
        showing = true
        if (inUse != field.isFocused) if (inUse) field.requestFocus() else field.clearFocus()
        field.inUse = inUse
        field.become(edit)
        showing = false
    }

    fun selected() = field.selected()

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

    /** At [x] in the text. Android stops its own caret while the monitor has input focus; this one doesn't. */
    private fun drawCaret(canvas: Canvas, x: Float, line: Int) {
        val rows = field.layout ?: return
        val w = 2 * density
        val from = field.scrollX.toFloat() // a search is one line, and may be longer than there is room for
        val room = (field.width - field.totalPaddingLeft - field.totalPaddingRight - w).coerceAtLeast(0f)
        val left = field.totalPaddingLeft + if (field.text.isEmpty()) -2 * w else x.coerceIn(from, from + room) // clear of the name
        canvas.drawRect(left, (field.totalPaddingTop + rows.getLineTop(line)).toFloat(), left + w, (field.totalPaddingTop + rows.getLineBottom(line)).toFloat(), ink)
    }

    protected fun dp(v: Int) = (v * density).toInt()

    @SuppressLint("AppCompatCustomView")
    protected inner class Field(context: Context) : EditText(context) {
        private var ready = false // Android reports a selection before this class exists

        var inUse = false
            set(value) { if (field != value) { field = value; isCursorVisible = value; invalidate() } }

        init {
            gravity = Gravity.TOP or Gravity.START
            highlightColor = Look.ENGAGED
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or if (lines) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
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

        /**
         * Topcase writes here itself, from its own keys and from a real keyboard's alike. Without a connection the system
         * keyboard has nothing to attach to, so it puts none of its buttons over the trackpad.
         */
        override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? = null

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

        fun insert(words: String) {
            val s = if (lines) words else words.trim().replace(BREAKS, " ")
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
            drawCaret(canvas, lines.getPrimaryHorizontal(at), line)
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

    private companion object { val BREAKS = Regex("\\s*\n\\s*") }
}
