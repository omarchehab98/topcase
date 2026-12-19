package com.omarchehab.topcase

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.omarchehab.topcase.Look.APP_BG
import com.omarchehab.topcase.Look.ENGAGED
import com.omarchehab.topcase.Look.GOOD
import com.omarchehab.topcase.Look.KEY_BG
import com.omarchehab.topcase.Look.MUTED
import com.omarchehab.topcase.Look.PAD_BG
import com.omarchehab.topcase.Look.PANEL_BG
import com.omarchehab.topcase.Look.RECORDING
import com.omarchehab.topcase.Look.SPECIAL_BG
import com.omarchehab.topcase.Look.TEXT
import com.omarchehab.topcase.Look.WARN
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Panel
import com.omarchehab.topcase.core.LongPressSymbols
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.ShiftState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The whole phone screen. Touches on the trackpad drive [TopcaseService] (pointer + gestures on the
 * monitor).
 *
 * Keyboard: on-screen keys (Buttons, which never take input focus, so the desktop field you clicked
 * stays selected) that edit that focused field's text via the accessibility service.
 */
class MainActivity : Activity() {

    private lateinit var trackpad: TrackpadView
    private lateinit var statusText: TextView
    private lateinit var statusDot: StatusDot
    private var state: TopcaseService.State? = null
    private lateinit var panelButton: ImageButton
    private lateinit var menu: FrameLayout
    private lateinit var menuScroll: ScrollView
    private lateinit var menuCard: LinearLayout
    private lateinit var micButton: ImageButton        // top bar
    private lateinit var toolbarMicButton: ImageButton // keyboard toolbar
    private lateinit var clipButton: ImageButton
    private lateinit var keysArea: LinearLayout
    private lateinit var clipArea: LinearLayout
    private lateinit var clipList: ScrollView
    private var listening = false
    private var buffering = false // dictating with no text field to type into yet
    private var clipboardOpen = false
    private lateinit var dictation: Dictation
    private lateinit var pausedOverlay: FrameLayout
    private lateinit var keyboardPanel: LinearLayout
    private lateinit var dockPanel: DockPanel
    private val catalog by lazy { AppCatalog(applicationContext) }
    private lateinit var toolbarTitle: TextView
    private lateinit var pendingCard: LinearLayout
    private lateinit var pendingText: TextView
    private lateinit var pendingHint: TextView
    private var lastToast: Toast? = null
    private lateinit var statusBar: LinearLayout
    private lateinit var rowsContainer: LinearLayout
    private lateinit var root: LivingSurface
    private lateinit var keyPreview: TextView
    private lateinit var fan: Fan

    private val handler = Handler(Looper.getMainLooper())
    private val pollRunnable = Runnable { pollForService() }
    private var wiredService: TopcaseService? = null
    private var resumed = false
    private var yieldingFocus = false
    private var topInset = 0
    private var navInset = 0
    private var edgeTouch = false
    private val shift = ShiftState()
    private var lastLetter: Char? = null // typed last; a space for a new word, null if unknown
    private var spacedMs = 0L            // when space was last typed right after a letter
    private var repeats = 0              // of the key being held
    private var page = LETTERS // LETTERS, SYMBOLS, or MORE_SYMBOLS
    private var shiftKey: KeyButton? = null
    private val armed = mutableSetOf<Modifier>() // CTRL / ALT waiting for the next key
    private var heldModifiers = emptySet<Modifier>()
    private val modifierKeys = mutableMapOf<Modifier, KeyButton>()

    private val service get() = TopcaseService.instance
    private val usage by lazy { UsageRecorder.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Look.follow(resources.configuration)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(buildUi())
        dictation = Dictation(
            this,
            onWords = { words, final -> service?.dictate(words, final) },
            onListening = { on ->
                listening = on
                if (!on) buffering = false
                refreshDictation()
            },
            onProblem = { toast(it) },
        )
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        handler.removeCallbacks(pollRunnable)
        pollForService()
        if (panel == Panel.DOCK) dockPanel.refresh() // apps may have come or gone
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        dictation.cancel()
        yieldFocus(false)
        applyKeyboardPolicy()
        closeMenu()
        fan.stop()
        guardTop()
        usage.flushNow()
        wiredService?.onState = null
        wiredService?.onManualInput = null
        wiredService?.onPendingDictation = null
        wiredService?.onFieldChange = null
        wiredService = null
        handler.removeCallbacksAndMessages(null)
    }

    /** While Topcase is open, a swipe from the top edge is a trackpad swipe, not the notification shade. */
    private fun guardTop() {
        service?.guardTopEdge(if (resumed) topInset else 0) { e ->
            val at = IntArray(2); root.getLocationOnScreen(at)
            e.setLocation(e.rawX - at[0], e.rawY - at[1])
            // Two windows can't share one touch, so a finger here while another is down doesn't count.
            if (e.actionMasked == MotionEvent.ACTION_DOWN) edgeTouch = !root.touched
            if (edgeTouch) root.dispatchTouchEvent(e)
        }
    }

    // ---- input focus ----
    //
    // Android shows the system keyboard only for the window that has input focus, and there is one
    // such window across all displays. Clicking a desktop field gives the desktop focus; touching
    // this window would take it back and close Gboard there. So once the desktop has focus, this
    // window stops accepting it. It still receives touches.
    //
    // It is not permanent, because key events (Back, volume) sent to a display whose app has no
    // focusable window make Android report the app as not responding.

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // A recent desktop touch tells this apart from losing focus to the notification shade.
        if (!hasFocus && resumed && service?.touchedDesktopWithin(FOCUS_MOVE_MS) == true) yieldFocus(true)
    }

    private fun yieldFocus(yield: Boolean) {
        if (yield == yieldingFocus) return
        yieldingFocus = yield
        val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (yield) window.addFlags(flag) else window.clearFlags(flag)
    }

    /**
     * Gboard is on offer only in [Panel.SYSTEM_KEYBOARD]. Leaving Topcase always brings it back, so
     * other phone apps can use it.
     */
    private fun applyKeyboardPolicy() {
        service?.setSystemKeyboardHidden(resumed && panel != Panel.SYSTEM_KEYBOARD)
    }

    private val prefs by lazy { getPreferences(MODE_PRIVATE) }

    /** Remembered between runs. */
    private var panel: Panel
        get() = Panel.entries.getOrElse(prefs.getInt(PREF_PANEL, 0)) { Panel.SYSTEM_KEYBOARD }
        set(value) = prefs.edit().putInt(PREF_PANEL, value.ordinal).apply()

    private fun nextPanel() = show(panel.next())

    private fun show(next: Panel, say: Boolean = true) {
        panel = next
        if (clipboardOpen) showClipboard(false)
        refreshPanel()
        applyKeyboardPolicy()
        if (panel == Panel.KEYBOARD) { service?.resyncIfChanged(); autoShift() }
        if (say) toast(panel.label, Toast.LENGTH_SHORT)
    }

    private fun refreshPanel() {
        val mode = panel
        keyboardPanel.visibility = if (mode == Panel.KEYBOARD) View.VISIBLE else View.GONE
        dockPanel.visibility = if (mode == Panel.DOCK) View.VISIBLE else View.GONE
        dockPanel.appList.close()
        dockPanel.menu.close()
        if (mode == Panel.DOCK) dockPanel.refresh()
        panelButton.setImageResource(if (mode == Panel.DOCK) R.drawable.ic_dock else R.drawable.ic_keyboard)
        panelButton.setColorFilter(if (mode == Panel.SYSTEM_KEYBOARD) MUTED else TEXT)
        panelButton.contentDescription = mode.label
    }

    private fun pollForService() {
        val svc = service
        if (svc !== wiredService) {
            wiredService?.onState = null
            wiredService?.onManualInput = null
            wiredService?.onPendingDictation = null
            wiredService?.onFieldChange = null
            wiredService = svc
            if (svc != null) {
                svc.onManualInput = { dictation.cancel() }
                svc.onPendingDictation = { refreshDictation() }
                svc.onFieldChange = { lastLetter = null; autoShift() }
                refreshDictation()
                applyKeyboardPolicy()
                guardTop()
                svc.onClick = { root.clicked(it) }
                svc.onState = { renderState(it) }
            }
        }
        if (svc == null) {
            state = null
            refreshStatus()
        }
        if (yieldingFocus && (svc == null || svc.phoneSystemUiFocused())) yieldFocus(false)
        handler.postDelayed(pollRunnable, POLL_MS)
    }

    private fun renderState(s: TopcaseService.State) {
        val ready = s.monitor != null
        if (!ready) yieldFocus(false)
        state = s
        refreshStatus()
        root.quiet = s.paused
        pausedOverlay.visibility = if (s.paused) View.VISIBLE else View.GONE
    }

    /** The dot is a red light while recording. The words still say if something needs doing first. */
    private fun refreshStatus() {
        val ready = state?.monitor != null
        statusDot.color = if (usage.enabled) RECORDING else if (ready) GOOD else WARN
        statusDot.blinking = usage.enabled
        // Once Topcase is on, the words are just printed on the trackpad.
        statusBar.isClickable = service == null
        statusText.text = when {
            state == null -> "Tap to turn on"
            !ready -> "Connect a monitor"
            usage.enabled -> "Recording"
            else -> "Ready"
        }
    }

    private fun openAccessibilitySettings() {
        if (service == null) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "Turn on Topcase, then come back", Toast.LENGTH_LONG).show()
        }
    }

    // ---- keyboard ----

    private fun paused() = service?.isPaused == true

    // ---- dictation ----

    /** The mic shows as stop while listening, and while there are words waiting that it would clear. */
    private fun refreshDictation() {
        val pending = service?.pendingDictation.orEmpty()
        val stop = listening || pending.isNotBlank()
        for (b in listOf(micButton, toolbarMicButton)) {
            b.setImageResource(if (stop) R.drawable.ic_stop else R.drawable.ic_mic)
            b.setColorFilter(if (stop) WARN else MUTED)
            b.contentDescription = when {
                pending.isNotBlank() || buffering -> "Clear dictation"
                listening -> "Stop dictation"
                else -> "Dictate"
            }
        }
        pendingCard.visibility = if (pending.isNotBlank() || buffering) View.VISIBLE else View.GONE
        pendingText.text = pending.ifBlank { "Listening…" }
        pendingHint.text = if (listening) "Click a text field to insert" else "Click a text field to insert · tap to continue"
    }

    /** Words dictated before choosing a field, shown under the top bar. */
    private fun buildPendingCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply { setColor(KEY_BG); cornerRadius = dp(12).toFloat() }
        pendingText = TextView(context).apply {
            setTextColor(TEXT); textSize = 16f
            maxLines = 5; gravity = Gravity.BOTTOM // past five lines, show the latest words
        }
        pendingHint = TextView(context).apply { setTextColor(MUTED); textSize = 11f; setPadding(0, dp(6), 0, 0) }
        addView(pendingText); addView(pendingHint)
        setOnClickListener { if (!dictation.active) startDictation() }
    }

    private fun toggleDictation() {
        val svc = service
        when {
            buffering || !svc?.pendingDictation.isNullOrBlank() -> {
                dictation.cancel()
                svc?.clearPendingDictation()
            }
            dictation.active -> dictation.stop()
            else -> startDictation()
        }
    }

    private fun startDictation() {
        val svc = service
        when {
            paused() -> Unit
            svc == null -> openAccessibilitySettings()
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            else -> {
                buffering = svc.pendingDictation.isNotBlank() || !svc.canType
                dictation.start()
                refreshDictation()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_MIC) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) micButton.post { startDictation() }
        else toast("Dictation needs the microphone")
    }

    private fun toast(text: String, length: Int = Toast.LENGTH_LONG) {
        lastToast?.cancel() // so repeated key presses don't queue up toasts
        lastToast = Toast.makeText(this, text, length).also { it.show() }
    }

    private fun onKey(c: Char) {
        if (paused()) return
        val ch = if (shift.on && c in 'a'..'z') c.uppercaseChar() else c
        val mods = takeModifiers()
        if (mods.isEmpty()) keyResult(service?.typeText(ch.toString()) == true)
        else service?.pressChar(ch, mods, ::keyResult)
        lastLetter = ch.takeIf { it.isLetter() || it == ' ' }
        shift.used()
        autoShift()
    }

    /** Two quick spaces after a word end the sentence. */
    private fun onSpace() {
        val now = SystemClock.uptimeMillis()
        val after = lastLetter
        if (after == ' ' && armed.isEmpty() && now - spacedMs <= DOUBLE_SPACE_MS && service?.endSentence() == true) {
            spacedMs = 0L
            autoShift()
            return
        }
        onKey(' ')
        spacedMs = if (after != null && after != ' ') now else 0L
    }

    /** Capital for a new sentence, where the field asks for it. */
    private fun autoShift() {
        if (panel == Panel.KEYBOARD && page == LETTERS) shift.auto(service?.wantsCapital() == true)
        refreshShift()
    }

    /** For the smart tap targets: only in sentences, and not for a shortcut. */
    private fun oddsAfter(): Char? =
        if (page == LETTERS && armed.isEmpty() && service?.inProse == true) lastLetter else null

    /** A key with no character. While it's held, repeats keep the modifiers it was pressed with. */
    private fun onSpecial(keyCode: Int, repeat: Boolean) {
        if (paused()) return
        if (!repeat) {
            heldModifiers = takeModifiers()
            if (shift.on && keyCode != AndroidKey.DEL && keyCode != AndroidKey.ENTER) {
                heldModifiers = heldModifiers + Modifier.SHIFT // e.g. shift+arrow selects
                shift.used(); refreshShift()
            }
            lastLetter = null
            repeats = 0
        } else repeats++
        val mods = heldModifiers
        when {
            // Held for a while, backspace goes on by whole words.
            mods.isEmpty() && keyCode == AndroidKey.DEL && repeats > WORDS_AFTER && service?.inProse == true ->
                if (repeats % WORD_EVERY == 0) service?.pressKey(keyCode, setOf(Modifier.CTRL)) {}
            mods.isEmpty() && keyCode == AndroidKey.DEL -> keyResult(service?.backspace() == true, quiet = repeat)
            mods.isEmpty() && keyCode == AndroidKey.ENTER -> service?.enter()
            else -> service?.pressKey(keyCode, mods) { keyResult(it, quiet = repeat) }
        }
        if (!repeat && keyCode == AndroidKey.DEL) autoShift()
        if (keyCode == AndroidKey.ENTER) handler.postDelayed({ autoShift() }, AFTER_ENTER_MS) // sending empties the field
    }

    private fun keyResult(sent: Boolean) = keyResult(sent, quiet = false)

    private fun keyResult(sent: Boolean, quiet: Boolean) {
        if (sent || quiet) return
        toast(
            if (service == null) "Turn on Topcase"
            else "Click a text field"
        )
    }

    /** CTRL and ALT apply to one key, then switch off. */
    private fun takeModifiers(): Set<Modifier> = armed.toSet().also { armed.clear(); refreshModifiers() }

    private fun toggleModifier(m: Modifier) {
        if (!armed.remove(m)) armed.add(m)
        refreshModifiers()
    }

    private fun refreshModifiers() {
        for ((m, key) in modifierKeys) {
            key.setBackgroundColor(if (m in armed) ENGAGED else SPECIAL_BG)
            key.setTextColor(if (m in armed) TEXT else MUTED)
        }
    }

    private fun buildKeyboardPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PANEL_BG)
            isClickable = true // a near miss isn't a click on the monitor
            setPadding(dp(8), dp(8), dp(8), dp(12))
            visibility = View.GONE
        }
        toolbarTitle = TextView(this).apply {
            setTextColor(TEXT); textSize = 14f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), 0)
        }
        clipButton = iconButton(R.drawable.ic_clipboard, "Clipboard") { showClipboard(!clipboardOpen) }
        toolbarMicButton = iconButton(R.drawable.ic_mic, "Dictate") { toggleDictation() }
        panel.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(clipButton)
            addView(toolbarTitle, LinearLayout.LayoutParams(0, MATCH, 1f))
            addView(toolbarMicButton)
            for (b in listOf(clipButton, toolbarMicButton)) b.layoutParams.height = keyHeight(TOOLBAR_DP)
        })

        keysArea = KeySurface(this, previous = ::oddsAfter, moveCaret = { right ->
            lastLetter = null
            if (!paused()) service?.pressKey(if (right) AndroidKey.DPAD_RIGHT else AndroidKey.DPAD_LEFT, emptySet()) {}
        })
        root.keys = keysArea
        for (r in extraKeyRows()) keysArea.addView(r)
        rowsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        keysArea.addView(rowsContainer)
        populateRows()

        clipList = ScrollView(this).apply { isFocusable = false }
        clipArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            addView(actionsRow())
            addView(clipList, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
        clipboardOpen = false
        panel.addView(FrameLayout(this).apply { addView(keysArea); addView(clipArea) })
        return panel
    }

    // ---- clipboard view ----

    /** Swap the keys for the clipboard tiles, or back. The panel keeps its size. */
    private fun showClipboard(show: Boolean) {
        clipboardOpen = show
        clipButton.setImageResource(if (show) R.drawable.ic_back else R.drawable.ic_clipboard)
        clipButton.contentDescription = if (show) "Back to keyboard" else "Clipboard"
        toolbarTitle.text = if (show) "Clipboard" else ""
        if (show) {
            clipArea.layoutParams = FrameLayout.LayoutParams(MATCH, keysArea.height)
            populateClips()
        }
        clipArea.visibility = if (show) View.VISIBLE else View.GONE
        keysArea.visibility = if (show) View.INVISIBLE else View.VISIBLE
    }

    private fun populateClips() {
        clipList.removeAllViews()
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val clips = service?.clips?.items.orEmpty()
        for (pair in clips.chunked(2)) {
            list.addView(row {
                for (clip in pair) addView(clipTile(clip))
                // MATCH like the tile: if the heights differ in kind, the row measures as zero tall.
                if (pair.size == 1) addView(spacer(1f).apply { layoutParams.height = MATCH })
            })
        }
        list.addView(TextView(this).apply {
            text = if (clips.isEmpty()) {
                "Text you copy or cut here is kept here"
            } else "Tap to paste · hold to remove"
            setTextColor(MUTED); textSize = 12f; gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
        })
        clipList.addView(list)
    }

    private fun clipTile(clip: String) = TextView(this).apply {
        text = clip.trim().take(300)
        setTextColor(TEXT); textSize = 14f; maxLines = 4; ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply { setColor(KEY_BG); cornerRadius = dp(10).toFloat() }
        layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f).apply { marginEnd = dp(4) }
        minHeight = dp(56)
        setOnClickListener {
            if (paused()) return@setOnClickListener
            if (service?.typeText(clip) != true) toast("Click a text field")
            else showClipboard(false)
        }
        setOnLongClickListener { service?.clips?.remove(clip); populateClips(); true }
    }

    /** Every page has the same number of rows, so switching pages doesn't resize the keyboard. */
    private fun populateRows() {
        rowsContainer.removeAllViews()
        letterKeys.clear()
        shiftKey = null
        rowsContainer.addView(keyRow("1234567890"))
        when (page) {
            SYMBOLS -> {
                rowsContainer.addView(keyRow("@#\$_&-+()/"))
                rowsContainer.addView(keyRow("%^=~<>[]{}"))
                rowsContainer.addView(row {
                    addView(specialKey("=\\<", 1.5f) { page = MORE_SYMBOLS; populateRows() })
                    for (c in "*\"':;!?") addView(charKey(c))
                    addView(backspaceKey())
                })
            }
            MORE_SYMBOLS -> {
                rowsContainer.addView(keyRow("~`|•√π÷×¶∆"))
                rowsContainer.addView(keyRow("£¢€¥^°={}"))
                rowsContainer.addView(row {
                    addView(specialKey("?123", 1.5f) { page = SYMBOLS; populateRows() })
                    for (c in "\\©®™℅[]") addView(charKey(c))
                    addView(backspaceKey())
                })
            }
            else -> { // LETTERS — Gboard's layout with its number row on
                rowsContainer.addView(keyRow("qwertyuiop"))
                rowsContainer.addView(centeredKeyRow("asdfghjkl"))
                rowsContainer.addView(row {
                    shiftKey = iconKey(R.drawable.ic_shift, "Shift") { shift.tap(SystemClock.uptimeMillis()); refreshShift() }
                    addView(shiftKey)
                    for (c in "zxcvbnm") addView(charKey(c))
                    addView(backspaceKey())
                })
            }
        }
        rowsContainer.addView(bottomRow())
        refreshShift()
    }

    /** Gboard-style bottom row: mode-switch · comma · wide space · period · enter. */
    private fun bottomRow() = row {
        if (page == LETTERS) {
            addView(specialKey("?123", 1.5f) { page = SYMBOLS; shift.reset(); populateRows() })
        } else {
            addView(specialKey("ABC", 1.5f) { page = LETTERS; populateRows(); autoShift() })
        }
        addView(charKey(if (page == MORE_SYMBOLS) '<' else ','))
        addView(specialKey("Space", 5f) { onSpace() }.apply { movesCaret = true })
        addView(charKey(if (page == MORE_SYMBOLS) '>' else '.'))
        addView(iconKey(R.drawable.ic_enter, "Enter") { onSpecial(AndroidKey.ENTER, repeat = false) })
    }

    private fun backspaceKey() = heldKey("", 1.5f, AndroidKey.DEL, KEY_DP).apply {
        icon = getDrawable(R.drawable.ic_backspace); contentDescription = "Backspace"
    }

    private fun iconKey(iconRes: Int, label: String, onClick: () -> Unit) =
        specialKey("", 1.5f, onClick = onClick).apply { icon = getDrawable(iconRes); contentDescription = label }

    /** On top of the clipboard. Copy and cut stay, so the new clip shows; paste goes back to typing. */
    private fun actionsRow() = row {
        fun action(label: String, run: () -> Boolean) = addView(specialKey(label, 1f, SMALL_KEY_DP) {
            if (paused()) return@specialKey
            if (!run()) toast("Click a text field")
            else if (label == "Paste") { lastLetter = null; showClipboard(false); autoShift() }
            else populateClips()
        })
        action("Copy") { service?.editAction(AccessibilityNodeInfo.ACTION_COPY) == true }
        action("Cut") { service?.editAction(AccessibilityNodeInfo.ACTION_CUT) == true }
        action("Paste") { service?.editAction(AccessibilityNodeInfo.ACTION_PASTE) == true }
        action("Select all") { service?.selectAll() == true }
    }

    /** Termux's extra-keys bar. */
    private fun extraKeyRows(): List<LinearLayout> {
        fun LinearLayout.tap(label: String, keyCode: Int) =
            addView(specialKey(label, 1f, SMALL_KEY_DP) { onSpecial(keyCode, repeat = false) })
        fun LinearLayout.held(label: String, keyCode: Int) = addView(heldKey(label, 1f, keyCode, SMALL_KEY_DP))
        fun LinearLayout.char(c: Char) = addView(specialKey(c.toString(), 1f, SMALL_KEY_DP) { onKey(c) })
        fun LinearLayout.modifier(label: String, m: Modifier) =
            addView(specialKey(label, 1f, SMALL_KEY_DP) { toggleModifier(m) }.also { modifierKeys[m] = it })
        return listOf(
            row {
                tap("Escape", AndroidKey.ESCAPE); char('/'); char('-')
                tap("Home", AndroidKey.MOVE_HOME); held("↑", AndroidKey.DPAD_UP); tap("End", AndroidKey.MOVE_END)
                held("Page up", AndroidKey.PAGE_UP)
            },
            row {
                tap("Tab", AndroidKey.TAB); modifier("Control", Modifier.CTRL); modifier("Alt", Modifier.ALT)
                held("←", AndroidKey.DPAD_LEFT); held("↓", AndroidKey.DPAD_DOWN); held("→", AndroidKey.DPAD_RIGHT)
                held("Page down", AndroidKey.PAGE_DOWN)
            },
        )
    }

    private val letterKeys = mutableListOf<KeyButton>()

    private fun keyRow(chars: String) = row { for (c in chars) addView(charKey(c)) }

    /** Like [keyRow] but inset by half a key on each side, so a 9-key row centers under a 10-key one. */
    private fun centeredKeyRow(chars: String) = row {
        addView(spacer(0.5f))
        for (c in chars) addView(charKey(c))
        addView(spacer(0.5f))
    }

    // Space (not a bare View) shrink-wraps to zero height; a plain View would expand to fill the
    // row's available height and stretch the whole panel.
    private fun spacer(weight: Float) = android.widget.Space(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, WRAP, weight)
    }

    private fun row(block: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false // keys of different text sizes line up by their edges
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) }
        block()
    }

    /** Keys shrink on short screens (landscape) so the panel leaves some trackpad free. */
    private fun keyHeight(dp: Int): Int {
        val room = resources.configuration.screenHeightDp * MAX_PANEL_FRACTION
        return dp((dp * (room / PANEL_DP).coerceAtMost(1f)).toInt())
    }

    private fun KeyButton.style(weight: Float, heightDp: Int, special: Boolean) = apply {
        textSize = if (special) 12f else 17f
        setTextColor(if (special) MUTED else TEXT)
        setBackgroundColor(if (special) SPECIAL_BG else KEY_BG)
        layoutParams = LinearLayout.LayoutParams(0, keyHeight(heightDp), weight).apply { marginEnd = dp(3) }
    }

    private fun charKey(c: Char): KeyButton {
        val symbol = LongPressSymbols.of(c)
        val b = KeyButton(
            this,
            hint = symbol?.toString(),
            onHold = symbol?.let { { onKey(it) } },
            onPreview = { key, label -> if (label == null) hideKeyPreview() else showKeyPreview(key, label) },
        ) { onKey(c) }
        b.text = c.toString()
        b.style(1f, KEY_DP, special = false)
        if (c in 'a'..'z') letterKeys.add(b)
        return b
    }

    private fun specialKey(label: String, weight: Float, heightDp: Int = KEY_DP, onClick: () -> Unit) =
        KeyButton(this) { onClick() }.apply { text = label }.style(weight, heightDp, special = true)

    /** A key that repeats while held. */
    private fun heldKey(label: String, weight: Float, keyCode: Int, heightDp: Int) =
        KeyButton(this, repeats = true) { repeat -> onSpecial(keyCode, repeat) }
            .apply { text = label }.style(weight, heightDp, special = true)

    // ---- key-preview bubble (Gboard-style) ----

    private fun makeKeyPreview() = TextView(this).apply {
        setTextColor(TEXT); textSize = 26f; isAllCaps = false; gravity = Gravity.CENTER
        setPadding(dp(16), dp(6), dp(16), dp(10))
        visibility = View.GONE
        elevation = dp(8).toFloat()
        background = GradientDrawable().apply {
            setColor(Look.PREVIEW_BG); cornerRadius = dp(10).toFloat()
            setStroke(dp(1), Look.PREVIEW_EDGE)
        }
        layoutParams = FrameLayout.LayoutParams(WRAP, WRAP)
    }

    private fun showKeyPreview(anchor: View, label: String) {
        keyPreview.text = label
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        keyPreview.measure(spec, spec)
        val a = IntArray(2); anchor.getLocationOnScreen(a)
        val r = IntArray(2); root.getLocationOnScreen(r)
        (keyPreview.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = Gravity.TOP or Gravity.START
            leftMargin = (a[0] - r[0] + anchor.width / 2 - keyPreview.measuredWidth / 2).coerceAtLeast(dp(2))
            topMargin = (a[1] - r[1] - keyPreview.measuredHeight - dp(6)).coerceAtLeast(dp(2))
        }
        keyPreview.requestLayout()
        keyPreview.visibility = View.VISIBLE
    }

    private fun hideKeyPreview() {
        if (::keyPreview.isInitialized) keyPreview.visibility = View.GONE
    }

    private fun refreshShift() {
        letterKeys.forEach { it.text = if (shift.on) it.text.toString().uppercase() else it.text.toString().lowercase() }
        // Filled key when shift is engaged, outline when not — the Gboard cue.
        shiftKey?.apply {
            icon = getDrawable(if (shift.locked) R.drawable.ic_caps_lock else if (shift.on) R.drawable.ic_shift_on else R.drawable.ic_shift)
            contentDescription = if (shift.locked) "Caps lock" else "Shift"
            setTextColor(if (shift.on) TEXT else MUTED)
            setBackgroundColor(if (shift.on) ENGAGED else SPECIAL_BG)
        }
    }

    // ---- UI scaffold ----

    private fun buildUi(): View {
        root = LivingSurface(this).apply { setBackgroundColor(APP_BG) }

        trackpad = TrackpadView(this).apply { setBackgroundColor(PAD_BG); onRawTouch = { usage.touch(it) } }
        root.addView(trackpad, FrameLayout.LayoutParams(MATCH, MATCH))
        root.pad = trackpad
        fan = Fan(this, ::fanButtons, ::freePad) { usage.note(it) }
        root.addView(fan, FrameLayout.LayoutParams(MATCH, MATCH))
        trackpad.onPadFrame = { f -> fan.onFrame(f) { service?.submitPadFrame(it) } }

        statusBar = buildStatusBar()
        pendingCard = buildPendingCard()
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(statusBar, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(pendingCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(12), 0, dp(12), 0) })
        }, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.TOP })

        keyboardPanel = buildKeyboardPanel()
        dockPanel = buildDockPanel()
        root.addView(dockPanel.appList, FrameLayout.LayoutParams(MATCH, MATCH))
        for (p in panels()) root.addView(p, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.BOTTOM })
        root.addView(dockPanel.menu, FrameLayout.LayoutParams(MATCH, MATCH))
        root.panels = panels()

        // Above the keyboard panel so the bubble is never clipped by it; below the paused overlay.
        keyPreview = makeKeyPreview()
        root.addView(keyPreview)

        menu = buildMenu()
        root.addView(menu, FrameLayout.LayoutParams(MATCH, MATCH))

        pausedOverlay = buildPausedOverlay()
        root.addView(pausedOverlay, FrameLayout.LayoutParams(MATCH, MATCH))

        refreshPanel()

        // Inset the top bar below the status bar / cutout, and the keyboard panel above the
        // navigation bar (3-button or gesture), so its bottom row is never hidden.
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top = insets.getInsets(WindowInsets.Type.statusBars()).top
            topInset = top
            guardTop()
            val nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            navInset = nav
            statusBar.setPadding(dp(14), top + dp(8), dp(14), dp(10))
            dockPanel.appList.setPadding(0, top, 0, 0)
            for (p in panels()) p.setPadding(dp(8), dp(8), dp(8), dp(12) + nav)
            insets
        }
        return root
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (dockPanel.menu.isShown) dockPanel.menu.close()
        else if (dockPanel.appList.isShown) dockPanel.appList.close()
        else if (menu.isShown) closeMenu()
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** Rotating doesn't recreate the activity, so rebuild the panels at the new size. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val index = root.indexOfChild(dockPanel.appList)
        for (p in panels() + dockPanel.appList + dockPanel.menu) root.removeView(p)
        keyboardPanel = buildKeyboardPanel()
        dockPanel = buildDockPanel()
        root.addView(dockPanel.appList, index, FrameLayout.LayoutParams(MATCH, MATCH))
        for (p in panels()) root.addView(p, index + 1, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.BOTTOM })
        root.addView(dockPanel.menu, root.indexOfChild(keyPreview), FrameLayout.LayoutParams(MATCH, MATCH))
        root.panels = panels()
        refreshPanel()
        refreshModifiers()
        refreshDictation()
        root.requestApplyInsets()
    }

    private fun panels() = listOf(keyboardPanel, dockPanel)

    /** Always in the same order, so the hand can learn it. The panel that is open closes. */
    private fun fanButtons(): List<Fan.Button> {
        fun toggle(p: Panel, icon: Int) = Fan.Button(icon, p.label, panel == p) { show(if (panel == p) Panel.SYSTEM_KEYBOARD else p) }
        val stop = listening || !service?.pendingDictation.isNullOrBlank()
        return listOf(
            toggle(Panel.DOCK, R.drawable.ic_dock),
            toggle(Panel.KEYBOARD, R.drawable.ic_keyboard),
            Fan.Button(if (stop) R.drawable.ic_stop else R.drawable.ic_mic, micButton.contentDescription.toString(), stop) { toggleDictation() },
        )
    }

    private fun freePad(): Pair<Float, Float>? {
        if (paused() || menu.isShown || dockPanel.appList.isShown) return null
        val top = statusBar.bottom + if (pendingCard.isShown) pendingCard.height else 0
        val bottom = panels().firstOrNull { it.isShown }?.top ?: (root.height - navInset)
        return top.toFloat() to bottom.toFloat()
    }

    private fun buildDockPanel() = DockPanel(
        this, root, catalog, prefs,
        onOpen = { id ->
            val opened = service?.openApp(id) == true
            if (!opened && !paused()) toast(if (service?.hasMonitor == true) "Couldn't open" else "Connect a monitor")
            opened
        },
        isOpen = { service?.isOpen(it) == true },
        onQuit = { id -> service?.quitApp(id) { if (!it && !paused()) toast("Couldn't quit") } },
        onPlace = { if (service?.placeWindow(it) != true && !paused()) toast("No window") },
        say = { toast(it) },
    )

    private fun buildStatusBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(10))
            setOnClickListener { openAccessibilitySettings() }
            isClickable = false
        }
        bar.addView(iconButton(R.drawable.ic_menu, "Menu") { openMenu() })
        statusDot = StatusDot(this, WARN)
        bar.addView(statusDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(8) })
        statusText = TextView(this).apply {
            text = "Starting…"; setTextColor(TEXT); textSize = 12f; typeface = Typeface.MONOSPACE
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
        }
        bar.addView(statusText, LinearLayout.LayoutParams(0, WRAP, 1f))
        panelButton = iconButton(R.drawable.ic_keyboard, "") { nextPanel() }
        bar.addView(panelButton)
        micButton = iconButton(R.drawable.ic_mic, "Dictate") { toggleDictation() }
        bar.addView(micButton)
        return bar
    }

    // ---- menu ----

    private fun buildMenu() = FrameLayout(this).apply {
        visibility = View.GONE
        setOnClickListener { closeMenu() } // a tap anywhere else closes it
        menuCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setPadding(0, dp(6), 0, 0)
        }
        menuScroll = ScrollView(context).apply { // a phone on its side is too short for all of it
            background = GradientDrawable().apply { setColor(KEY_BG); cornerRadius = dp(12).toFloat() }
            clipToOutline = true; isFocusable = false; isVerticalScrollBarEnabled = false
            addView(menuCard)
        }
        addView(menuScroll, FrameLayout.LayoutParams(dp(240), WRAP).apply { leftMargin = dp(14) })
    }

    private fun closeMenu() {
        menu.visibility = View.GONE
        menuCard.removeAllViews() // stops the recording dot's timer
    }

    private fun openMenu() = usage.size { bytes ->
        (menuScroll.layoutParams as FrameLayout.LayoutParams).apply { topMargin = statusBar.bottom; bottomMargin = navInset + dp(8) }
        fillMenu(bytes)
        menuScroll.scrollTo(0, 0)
        menu.visibility = View.VISIBLE
    }

    private fun fillMenu(logBytes: Long) {
        menuCard.removeAllViews()
        menuItem(R.drawable.ic_notifications, "Notifications") { service?.openNotifications() ?: openAccessibilitySettings() }
        menuItem(R.drawable.ic_apps, "Applications") {
            if (panel != Panel.DOCK) show(Panel.DOCK, say = false)
            dockPanel.openAppList()
        }
        menuItem(R.drawable.ic_pause, "Pause") { service?.setPaused(true) ?: openAccessibilitySettings() }
        menuItem(R.drawable.ic_feedback, "Feedback") { openLink("$REPO/issues") }
        menuDivider()
        menuItem(R.drawable.ic_record, "Record usage", if (usage.enabled) "On" else "Off") {
            usage.setEnabled(!usage.enabled)
            service?.applyUsageRecording()
            refreshStatus()
        }
        // Nothing to share or delete yet: grayed while recording, since logs are on their way, else left out.
        if (logBytes > 0L || usage.enabled) {
            val some = logBytes > 0L
            val size = if (some) Formatter.formatShortFileSize(this, logBytes) else ""
            menuItem(R.drawable.ic_share, "Share logs", size, some) { shareLogs() }
            menuItem(R.drawable.ic_delete, "Delete logs", enabled = some) { confirmDelete(size) }
        }
        menuDivider()
        menuCard.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_github); setColorFilter(MUTED) },
                LinearLayout.LayoutParams(dp(14), dp(14)).apply { rightMargin = dp(8) })
            addView(TextView(context).apply { text = "Topcase ${BuildConfig.VERSION_NAME}"; setTextColor(MUTED); textSize = 12f })
            setOnClickListener { closeMenu(); openLink(REPO) }
        }, LinearLayout.LayoutParams(MATCH, dp(48)))
    }

    private fun menuDivider() = menuCard.addView(View(this).apply { setBackgroundColor(ENGAGED) },
        LinearLayout.LayoutParams(MATCH, dp(1)).apply { setMargins(0, dp(6), 0, dp(6)) })

    /** On the monitor if there is one, so Topcase stays here to scroll and type with. */
    private fun openLink(url: String) {
        val page = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (service?.openLink(page) == true) return
        try { startActivity(page) } catch (e: ActivityNotFoundException) { toast("Couldn't open") }
    }

    private fun confirmDelete(size: String) {
        AlertDialog.Builder(this)
            .setMessage("Delete $size of logs?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> usage.delete { toast("Deleted", Toast.LENGTH_SHORT) } }
            .show()
    }

    private fun menuItem(iconRes: Int, label: String, value: String = "", enabled: Boolean = true, onClick: () -> Unit) {
        menuCard.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            val icon = FrameLayout(context)
            if (iconRes == R.drawable.ic_record && usage.enabled) {
                icon.addView(StatusDot(context, RECORDING, blinking = true), FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
            } else {
                icon.addView(ImageView(context).apply { setImageResource(iconRes); setColorFilter(MUTED) })
            }
            addView(icon, LinearLayout.LayoutParams(dp(22), dp(22)).apply { rightMargin = dp(14) })
            addView(TextView(context).apply { text = label; setTextColor(TEXT); textSize = 15f },
                LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(TextView(context).apply { text = value; setTextColor(MUTED); textSize = 13f })
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.35f
            setOnClickListener { closeMenu(); onClick() }
        }, LinearLayout.LayoutParams(MATCH, dp(48)))
    }

    private fun shareLogs() {
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())
        usage.export("topcase-${BuildConfig.VERSION_NAME}-usage-$stamp.zip") { file ->
            if (file == null) return@export toast("Couldn't pack the logs")
            val uri = Uri.Builder().scheme("content").authority("$packageName.share").appendPath(file.name).build()
            val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(file.name, uri) // carries the read permission to the share sheet
            startActivity(Intent.createChooser(send, null))
        }
    }

    /** Covers everything, so a paused phone is dark and has one thing to do. */
    private fun buildPausedOverlay() = FrameLayout(this).apply {
        setBackgroundColor(Color.BLACK); visibility = View.GONE; isClickable = true
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(HoldToResume(context, Look.PAUSED_ICON, Look.PAUSED_TRACK, Look.PAUSED_FILL) { service?.setPaused(false) },
                LinearLayout.LayoutParams(dp(112), dp(112)))
            addView(TextView(context).apply { text = "Hold to resume"; setTextColor(Look.PAUSED_ICON); textSize = 14f },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(20) })
        }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
    }

    private fun iconButton(iconRes: Int, label: String, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(iconRes); setColorFilter(MUTED); contentDescription = label
        setBackgroundColor(Color.TRANSPARENT); isFocusable = false
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val REPO = "https://github.com/omarchehab98/topcase"
        const val POLL_MS = 1500L
        const val FOCUS_MOVE_MS = 1000L
        const val REQUEST_MIC = 1
        const val PREF_PANEL = "keyboard_mode"
        const val AFTER_ENTER_MS = 400L
        const val DOUBLE_SPACE_MS = 700L
        const val WORDS_AFTER = 24 // repeats, a bit over a second
        const val WORD_EVERY = 4
        const val LETTERS = 0
        const val SYMBOLS = 1
        const val MORE_SYMBOLS = 2
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT

        // Key heights, and the whole panel's height at full size, in dp.
        const val KEY_DP = 46
        const val SMALL_KEY_DP = 36
        const val TOOLBAR_DP = 40
        const val PANEL_DP = 5 * 46 + 2 * 36 + 7 * 4 + 40 + 20
        const val MAX_PANEL_FRACTION = 0.7f

    }
}
