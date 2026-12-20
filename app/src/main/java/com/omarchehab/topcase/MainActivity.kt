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
import android.graphics.Insets
import android.graphics.RectF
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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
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
import com.omarchehab.topcase.Look.KEY_BG
import com.omarchehab.topcase.Look.MUTED
import com.omarchehab.topcase.Look.PAD_BG
import com.omarchehab.topcase.Look.PANEL_BG
import com.omarchehab.topcase.Look.RECORDING
import com.omarchehab.topcase.Look.SPECIAL_BG
import com.omarchehab.topcase.Look.TEXT
import com.omarchehab.topcase.Look.WARN
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Key
import com.omarchehab.topcase.core.KeyAct
import com.omarchehab.topcase.core.Panel
import com.omarchehab.topcase.core.LongPressSymbols
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.ShiftState
import com.omarchehab.topcase.core.TextEdit
import com.omarchehab.topcase.core.WordOdds
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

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
    private lateinit var statusDot: StatusDot // only while recording
    private lateinit var statusIcon: ImageView
    private var state: TopcaseService.State? = null
    private lateinit var menu: Menu
    private lateinit var menuScroll: ScrollView
    private lateinit var menuCard: LinearLayout
    private val mics = mutableListOf<ImageButton>() // one on each panel
    private val readers = mutableListOf<ImageButton>() // the same
    private lateinit var again: View
    private val headers = mutableMapOf<Panel, Header>()
    private lateinit var keysArea: KeySurface
    private val leftKeys = mutableListOf<View>()
    private var monitorKeys = emptyList<View>() // of no use in a search on the phone
    private var listening = false
    private var draftInUse = false
    private var clipboardOpen = false
    private var clipsFromDock = false // a search there borrowed the keyboard
    private var readAgain = false // reader mode was on when the clipboard opened
    private var searching = false // on the phone, with the keys
    private val split get() = Look.onSide(resources.configuration) && !searching // the keys are in two halves
    private lateinit var dictation: Dictation
    private lateinit var keyboardPanel: KeyboardPanel
    private lateinit var dockPanel: DockPanel
    private val catalog by lazy { AppCatalog.of(this) }
    private lateinit var draftCard: DraftCard
    private lateinit var statusBar: LinearLayout
    private lateinit var rowsContainer: LinearLayout
    private lateinit var root: LivingSurface
    private lateinit var keyPreview: TextView
    private lateinit var fan: Fan
    private lateinit var morph: Morph

    private val handler = Handler(Looper.getMainLooper())
    private val pollRunnable = Runnable { pollForService() }
    private var wiredService: TopcaseService? = null
    private var resumed = false
    private var navInset = 0
    private var yieldingFocus = false
    private var topInset = 0
    private var edgeTouch = false
    private val shift = ShiftState()
    private var word: String? = null     // so far, empty for a new one, null if unknown. Memory only
    @Volatile private var wordOdds: WordOdds? = null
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
        root.onPadInView = ::shareEdges
        shareEdges()
        thread { wordOdds = WordOdds(assets.open("words.txt").bufferedReader().readLines()) }
        dictation = Dictation(
            this,
            onWords = { words, final -> service?.dictate(words, final) },
            onListening = { on ->
                listening = on
                refreshDictation()
                refreshDraft()
                if (!on) autoShift()
            },
            onProblem = { tell(R.drawable.ic_mic, it) },
        )
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        handler.removeCallbacks(pollRunnable)
        pollForService()
        dockPanel.refresh() // apps may have come or gone
    }

    override fun onDestroy() {
        dockPanel.release()
        if (clipboardOpen) service?.watchClips(null)
        super.onDestroy()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        dictation.cancel()
        yieldFocus(false)
        applyKeyboardPolicy()
        closeMenu()
        fan.stop()
        morph.finish()
        endAgain.run()
        guardTop()
        usage.flushNow()
        wiredService?.onState = null
        wiredService?.onManualInput = null
        wiredService?.onDraft = null
        wiredService?.onFieldChange = null
        wiredService = null
        handler.removeCallbacksAndMessages(null)
    }

    /** While Topcase is open, a swipe from the top edge is a trackpad swipe, not the notification shade. */
    /**
     * With the bar away, Android lets an app keep the whole of both sides (see [LivingSurface]), rather than 200 dp of
     * each. It also takes a first swipe up to bring the bar back before one can leave. With the bar away there is no
     * "back" either, so it returns whenever the pad is covered.
     */
    private fun shareEdges() {
        window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (root.padInView) hide(WindowInsets.Type.navigationBars()) else show(WindowInsets.Type.navigationBars())
        }
        guardTop()
    }

    private fun guardTop() {
        service?.guardTopEdge(if (resumed && root.padInView) topInset else 0) { e ->
            val at = IntArray(2); root.getLocationOnScreen(at)
            e.setLocation(e.rawX - at[0], e.rawY - at[1])
            // Two windows can't share one touch, so a finger here while another is down doesn't count.
            if (e.actionMasked == MotionEvent.ACTION_DOWN) edgeTouch = !root.touched
            if (edgeTouch) root.dispatchTouchEvent(e)
        }
    }

    // ---- input focus ----
    //
    // Keys go to the window that has input focus, and there is one such window across all displays.
    // Clicking a desktop field gives the desktop focus; touching this window would take it back. So
    // once the desktop has focus, this window stops accepting it. It still receives touches.
    //
    // It is not permanent, because key events (Back, volume) sent to a display whose app has no
    // focusable window make Android report the app as not responding.

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) service?.takeCopied()
        // A recent desktop touch tells this apart from losing focus to the notification shade.
        if (!hasFocus && resumed && service?.touchedDesktopWithin(FOCUS_MOVE_MS) == true) yieldFocus(true)
    }

    private fun yieldFocus(yield: Boolean) {
        if (yield == yieldingFocus) return
        yieldingFocus = yield
        val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (yield) window.addFlags(flag) else window.clearFlags(flag)
    }

    /** Topcase has its own. Leaving brings the system keyboard back, so other phone apps can use it. */
    private fun applyKeyboardPolicy() {
        service?.setSystemKeyboardHidden(resumed)
    }

    private val prefs by lazy { getPreferences(MODE_PRIVATE) }

    /** Remembered between runs. */
    private var panel: Panel
        get() = Panel.of(prefs.getInt(PREF_PANEL, 0))
        set(value) = prefs.edit().putInt(PREF_PANEL, value.saved).apply()

    /**
     * One finger scrolls and two move the pointer. Looking at the phone's other apps doesn't end the reading; unplugging
     * the monitor does, since a trackpad that moves no pointer is a surprise later on.
     */
    private var reader = false
        set(on) {
            if (on != field) usage.note(if (on) "reader" else "pointer")
            field = on
            service?.reader = on
            service?.findPageSoon()
            root.reader = on
            fan.reader = on
            readers.forEach(::showReader)
            refreshStatus()
        }

    private fun showReader(b: ImageButton) {
        b.setImageResource(if (reader) R.drawable.ic_pointer else R.drawable.ic_reader)
        b.contentDescription = if (reader) "Pointer" else "Reader"
    }

    private fun show(next: Panel) = change(next, root.fingerX, root.fingerY)

    /** In a wave from [x], [y], where the finger is. */
    private fun change(next: Panel, x: Float, y: Float) {
        val turns = next != panel && !searching
        if (clipboardOpen) showClipboard(false)
        panel = next
        refreshPanel()
        if (turns) morph.turn(next == Panel.KEYBOARD, x, y)
        if (panel == Panel.KEYBOARD) { service?.resyncIfChanged(); autoShift(); if (turns) offerDraft() }
    }

    private fun refreshPanel() {
        val mode = panel
        keyboardPanel.visibility = if (mode == Panel.KEYBOARD) View.VISIBLE else View.GONE
        dockPanel.visibility = if (mode == Panel.DOCK) View.VISIBLE else View.GONE
        dockPanel.appList.close()
        dockPanel.menu.close()
        if (mode == Panel.DOCK) dockPanel.refresh()
        refreshDraft()
    }

    /** For a search in the app list, the keys stand in for the Dock. They type there, see [onKey] and [onSpecial]. */
    private fun onSearchTyping(on: Boolean) {
        if (clipboardOpen) showClipboard(false)
        morph.finish()
        searching = on
        keyboardPanel.half = halfWidth()
        for (v in monitorKeys) v.visibility = if (on) View.GONE else View.VISIBLE
        shift.reset(); word = null
        armed.clear(); refreshModifiers()
        if (page == LETTERS) refreshShift() else { page = LETTERS; populateRows() }
        keyboardPanel.visibility = if (on || panel == Panel.KEYBOARD) View.VISIBLE else View.GONE
        // Keeps its place, so an icon held in the list can be dropped on it at once.
        dockPanel.visibility = if (panel != Panel.DOCK) View.GONE else if (on) View.INVISIBLE else View.VISIBLE
        keyboardPanel.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        dockPanel.appList.cover(if (on) keyboardPanel.measuredHeight else dockPanel.height)
    }

    private fun pollForService() {
        val svc = service
        if (svc !== wiredService) {
            wiredService?.onState = null
            wiredService?.onManualInput = null
            wiredService?.onDraft = null
            wiredService?.onFieldChange = null
            wiredService = svc
            if (svc != null) {
                svc.onManualInput = { dictation.cancel() }
                svc.onDraft = { refreshDraft() }
                svc.onFieldChange = { word = null; autoShift() }
                refreshDraft()
                svc.reader = reader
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
        if (!ready) { yieldFocus(false); pickReader(false) }
        state = s
        refreshStatus()
    }

    /** The dot is a red light while recording. The words still say if something needs doing first. */
    private fun refreshStatus() {
        statusDot.blinking = usage.enabled
        statusDot.visibility = if (usage.enabled) View.VISIBLE else View.GONE
        // Once Topcase is on, the words are just printed on the trackpad.
        statusBar.isClickable = service == null
        val hint = told ?: hint()
        statusText.text = hint.text
        statusIcon.setImageResource(hint.icon)
        statusIcon.setColorFilter(if (hint.missing) WARN else MUTED)
        statusIcon.visibility = if (hint.icon == 0) View.GONE else View.VISIBLE
    }

    /** What to do next, with the icon of what it is about. [missing]: nothing works without it. */
    private class Hint(val icon: Int, val text: String, val missing: Boolean = false)

    private fun hint(): Hint = when {
        state == null -> Hint(R.drawable.ic_power, "Tap to turn on", missing = true)
        clipboardOpen && headers[panel]?.clips?.found != null ->
            if (clipQuery == null) Hint(R.drawable.ic_clipboard, "Tap to paste") else Hint(R.drawable.ic_search, "Enter to paste")
        state?.monitor == null -> Hint(R.drawable.ic_monitor, "Connect a monitor", missing = true)
        draftCard.visibility == View.VISIBLE -> Hint(R.drawable.ic_text, "Click a text field to insert")
        reader -> Hint(R.drawable.ic_reader, "Scrolling. Two fingers move the pointer")
        usage.enabled -> Hint(0, "Recording") // its light is the icon
        else -> Hint(R.drawable.ic_pointer, "Moving the pointer. Two fingers scroll")
    }

    private fun openAccessibilitySettings() {
        if (service == null) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            // The only toast: it is for the settings, where nothing of Topcase shows.
            Toast.makeText(this, "Turn on Topcase, then come back", Toast.LENGTH_LONG).show()
        }
    }

    // ---- keyboard ----

    // ---- dictation ----

    private fun refreshDictation() {
        for (b in mics) {
            b.setImageResource(if (listening) R.drawable.ic_stop else R.drawable.ic_mic)
            b.setColorFilter(if (listening) WARN else MUTED)
            b.contentDescription = if (listening) "Stop dictation" else "Dictate"
        }
    }

    private fun toggleDictation() = if (dictation.active) dictation.stop() else startDictation()

    private fun startDictation() {
        val svc = service
        when {
            svc == null -> openAccessibilitySettings()
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            else -> {
                dictation.start()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_MIC) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) root.post { startDictation() }
        else tell(R.drawable.ic_mic, "Dictation needs the microphone")
    }

    /** Why something didn't happen: felt at once, and said for a moment in the line that always says how things stand. */
    private fun tell(icon: Int, text: String) {
        refuse()
        say(icon, text)
    }

    private fun say(icon: Int, text: String) {
        told = Hint(icon, text)
        refreshStatus()
        handler.removeCallbacks(endTold)
        handler.postDelayed(endTold, TOLD_MS)
    }

    private fun refuse() { root.performHapticFeedback(HapticFeedbackConstants.REJECT, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }

    private var told: Hint? = null
    private val endTold = Runnable { told = null; refreshStatus() }

    // ---- the draft ----

    private fun buildDraftCard() = DraftCard(
        this,
        onTouch = {
            yieldFocus(false) // so Android's handles and toolbar stay while a finger works on the text
            word = null
            service?.takeDraft()
        },
        onTap = { if (panel != Panel.KEYBOARD) show(Panel.KEYBOARD) else autoShift() },
        onChange = { service?.changeDraft(it) },
        copy = { service?.copy(it) },
        copied = { service?.copied() },
        onClear = { offering = false; dictation.cancel(); service?.clearDraft(); autoShift() },
    )

    private var offering = false
    private val endOffer = Runnable { offering = false; refreshDraft() }

    /** The keyboard has come, so for a moment the draft shows where typing goes. Not if that is a field on the monitor. */
    private fun offerDraft() {
        offering = true
        refreshDraft()
        handler.removeCallbacks(endOffer)
        handler.postDelayed(endOffer, Fan.UNUSED_MS)
    }

    private var draftAt: Float? = null

    /** Right above the Dock or the keyboard, so it grows upwards. Between the halves of a keyboard it is at the bottom. */
    private fun placeDraft() {
        if (!draftCard.isShown) { draftAt = null; return }
        val under = if (gapOpen) navInset else panels().firstOrNull { it.visibility == View.VISIBLE }?.height ?: 0
        val to = -(under + dp(DRAFT_GAP_DP)).coerceAtMost(root.height - statusBar.bottom - draftCard.height).toFloat()
        if (to == draftAt) return
        val glides = draftAt != null && morph.isShown // along with the panels
        draftAt = to
        draftCard.animate().cancel()
        if (glides) draftCard.animate().translationY(to).setDuration(DRAFT_MS).setInterpolator(DockRow.EASE).start() else draftCard.translationY = to
    }

    private fun refreshDraft() {
        val svc = service
        val inUse = svc?.draft?.inUse == true
        draftCard.between = if (split) keyboardPanel.reach.let { (l, r) -> l.toInt() to r.toInt() } else null
        val offered = offering && panel == Panel.KEYBOARD && !clipboardOpen && !searching && svc?.writesDraft == true && svc.draft.isEmpty
        draftCard.show(svc?.draft?.edit ?: TextEdit(), inUse || offered, listening && svc?.writesDraft == true, offered)
        refreshStatus()
        // The keys are the monitor's again, so touching them shouldn't take its focus.
        if (draftInUse && !inUse && state?.monitor != null && !hasWindowFocus()) yieldFocus(true)
        draftInUse = inUse
    }

    // ---- where keys go ----

    /** Every key ends up here. Anything on the phone that wants them before the monitor does goes first in here. */
    private fun type(key: Key) {
        val svc = service
        if (svc == null) {
            if (key !is Key.Press || !key.repeat) openAccessibilitySettings()
            return
        }
        val act = svc.actFor(key)
        if (act == KeyAct.DRAFT || (!svc.act(act, key) && key is Key.Text)) {
            svc.useDraft()
            draftCard.type(key)
            if (svc.draft.isEmpty) svc.clearDraft() // e.g. nothing to paste
        }
    }

    private fun onKey(c: Char) {
        if (dockPanel.appList.typing) { dockPanel.appList.type(c); shift.used(); return refreshShift() }
        clipQuery?.let { clipQuery = it + c; shift.used(); return refreshShift() }
        val mods = takeModifiers()
        val capital = if (mods.isEmpty()) shift.on else shift.chosen
        val ch = if (capital && c in 'a'..'z') c.uppercaseChar() else c
        type(if (mods.isEmpty()) Key.Text(ch.toString()) else Key.Shortcut(ch, mods))
        word = when { ch.isLetter() -> (word ?: WordOdds.UNKNOWN.toString()) + ch; ch == ' ' -> ""; else -> null }
        shift.used()
        autoShift()
    }

    /** Two quick spaces after a word end the sentence. */
    private fun onSpace() {
        val now = SystemClock.uptimeMillis()
        val after = word
        if (after == "" && armed.isEmpty() && now - spacedMs <= DOUBLE_SPACE_MS &&
            (if (service?.draft?.inUse == true) draftCard.endSentence() else service?.endSentence() == true)) {
            spacedMs = 0L
            autoShift()
            return
        }
        onKey(' ')
        spacedMs = if (!after.isNullOrEmpty()) now else 0L
    }

    /** Capital for a new sentence, where the field asks for it. */
    private fun autoShift() {
        if (panel == Panel.KEYBOARD && page == LETTERS) shift.auto(service?.wantsCapital() == true)
        refreshShift()
    }

    /** For the smart tap targets: only in sentences, and not for a shortcut. */
    private fun odds(): KeySurface.Odds? {
        if (page != LETTERS || armed.isNotEmpty() || service?.inProse != true) return null
        val words = wordOdds ?: return null
        val begun = word ?: WordOdds.UNKNOWN.toString() // where all letters are alike
        return KeySurface.Odds(midWord = !word.isNullOrEmpty()) { words.after(begun, it) }
    }

    /** A key with no character. While it's held, repeats keep the modifiers it was pressed with. */
    private fun onSpecial(keyCode: Int, repeat: Boolean) {
        if (dockPanel.appList.typing) return dockPanel.appList.press(keyCode, repeat)
        clipQuery?.let { return pressInClips(it, keyCode, repeat) }
        if (!repeat) {
            heldModifiers = takeModifiers()
            if (shift.chosen && keyCode != AndroidKey.DEL && keyCode != AndroidKey.ENTER) {
                heldModifiers = heldModifiers + Modifier.SHIFT // e.g. shift+arrow selects
                shift.used(); refreshShift()
            }
            word = word?.takeIf { keyCode == AndroidKey.DEL && heldModifiers.isEmpty() && it.any(Char::isLetter) }?.dropLast(1)
            repeats = 0
        } else { repeats++; word = null }
        val mods = heldModifiers
        // Held for a while, backspace goes on by whole words.
        if (mods.isEmpty() && keyCode == AndroidKey.DEL && repeats > WORDS_AFTER && service?.inProse == true) {
            if (repeats % WORD_EVERY == 0) type(Key.Press(keyCode, setOf(Modifier.CTRL), repeat))
        } else type(Key.Press(keyCode, mods, repeat))
        if (!repeat && (keyCode == AndroidKey.DEL || draftInUse)) autoShift()
        if (keyCode == AndroidKey.ENTER) handler.postDelayed({ autoShift() }, AFTER_ENTER_MS) // sending empties the field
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

    private fun buildKeyboardPanel(): KeyboardPanel {
        searching = false
        val panel = KeyboardPanel(this)
        panel.visibility = View.GONE
        panel.half = halfWidth()
        val header = Header(Panel.KEYBOARD, flat = false)
        panel.addView(header)
        monitorKeys = listOf(header)

        keysArea = KeySurface(this, odds = ::odds, moveCaret = { right ->
            word = null
            if (!dockPanel.appList.typing && clipQuery == null) type(Key.Caret(right))
        })
        root.keys = keysArea
        for (r in extraKeyRows()) { keysArea.addView(r); monitorKeys += r }
        rowsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        keysArea.addView(rowsContainer)
        // The clipboard may open together with the keyboard, before there is a size to go by.
        rowsContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (clipboardOpen) root.post(::makeWay) }
        populateRows()

        panel.addView(FrameLayout(this).apply { addView(keysArea); addView(header.clips) })
        return panel
    }

    // ---- clipboard view ----

    /** What can be done with a clip, as with an icon on the Dock. */
    private fun holdClip(clip: String, tile: View) {
        val at = IntArray(2).also(tile::getLocationInWindow); val origin = IntArray(2).also(root::getLocationInWindow)
        tile.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        val remove = DockMenu.Item(R.drawable.ic_delete, "Remove") { service?.clips?.remove(clip) }
        dockPanel.menu.open(clip.trim().take(60).replace('\n', ' '), listOf(remove), at[0] - origin[0] + tile.width / 2f, (at[1] - origin[1]).toFloat())
    }

    /** What the person chose, which the clipboard then leaves as it is. */
    private fun pickReader(on: Boolean) { readAgain = false; reader = on }

    /**
     * Swap what the panel holds for the clipboard, or back. The panel keeps its size. Pasting needs the pointer, so
     * reader mode waits until the clipboard closes.
     */
    private fun showClipboard(show: Boolean) {
        if (show != clipboardOpen) {
            if (show) { readAgain = reader; reader = false } else pickReader(reader || readAgain)
        }
        clipboardOpen = show
        if (!show) { clipsFromDock = false; if (clipQuery != null) clipQuery = null }
        if (!show) { service?.watchClips(null); dockPanel.menu.close() }
        for ((on, h) in headers) h.showClips(show && on == panel)
        dockPanel.showClips(show && panel == Panel.DOCK)
        makeWay()
        refreshDraft()
    }

    /** The keys make way for the clipboard: in two halves, only the one under its button; in a search, only the top rows. */
    private fun makeWay() {
        val search = clipQuery != null
        val extra = monitorKeys.drop(1)
        val clips = headers.getValue(Panel.KEYBOARD).clips
        val room = if (search) rowsContainer.top else keysArea.height
        if (clipboardOpen && clips.layoutParams.height != room) clips.layoutParams = FrameLayout.LayoutParams(if (split) halfWidth() else MATCH, room)
        val gone: List<View> = if (!clipboardOpen) emptyList() else if (!split) (if (search) extra else listOf(keysArea))
            else leftKeys.filter { !search || extra.any { row -> row === it.parent } }
        for (keys in leftKeys + extra + keysArea) keys.visibility = if (keys in gone) View.INVISIBLE else View.VISIBLE
    }

    /** What is searched for among the clips, as it is typed; null while not searching. */
    private var clipQuery: String? = null
        set(value) {
            val turns = (value == null) != (field == null)
            val pane = headers.getValue(Panel.KEYBOARD)
            val some = pane.clips.found != null
            field = value
            pane.search(value)
            if (some && value != null && pane.clips.found == null) refuse()
            if (!turns) return
            word = null; armed.clear(); refreshModifiers()
            if (page != LETTERS) { page = LETTERS; populateRows() }
            if (value != null) { shift.reset(); refreshShift() } else autoShift()
            makeWay()
            refreshStatus()
        }

    /** The keys are needed for it, so from the Dock it goes to the keyboard, and back when the clipboard closes. */
    private fun searchClips() {
        if (clipQuery != null) { clipQuery = null; return }
        if (panel == Panel.DOCK) { show(Panel.KEYBOARD); showClipboard(true); clipsFromDock = true }
        clipQuery = ""
    }

    /** Enter pastes the one on top; backspace with nothing left to erase ends the search. */
    private fun pressInClips(query: String, keyCode: Int, repeat: Boolean) {
        when (keyCode) {
            AndroidKey.ENTER -> if (!repeat) headers.getValue(Panel.KEYBOARD).run { clips.found?.let(::paste) }
            AndroidKey.DEL -> if (query.isNotEmpty()) clipQuery = query.dropLast(1) else if (!repeat) clipQuery = null
        }
    }

    private fun closeClipboard() {
        val back = clipsFromDock
        showClipboard(false)
        if (back) show(Panel.DOCK) else if (panel == Panel.KEYBOARD) offerDraft()
    }

    /**
     * The top of either panel, with everything in the same place: the clipboard and reader mode on the left, and on
     * the right the switch and the microphone. If [flat], the clipboard opens inside it.
     */
    private inner class Header(private val on: Panel, private val flat: Boolean) : LinearLayout(this@MainActivity) {
        private val mode = iconButton(R.drawable.ic_reader, "Reader") { pickReader(!reader) }.also { readers += it; showReader(it) }
        private val button = iconButton(R.drawable.ic_clipboard, "Clipboard") { if (clipboardOpen) closeClipboard() else showClipboard(true) }
        private val find = iconButton(R.drawable.ic_search, "Search") { searchClips() }.apply { visibility = View.GONE }
        private val title = TextView(context).apply {
            setTextColor(TEXT); textSize = 14f
            gravity = Gravity.CENTER_VERTICAL
            isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.START
            setPadding(dp(6), 0, dp(6), 0)
        }
        val clips: ClipPane = ClipPane(
            context, if (flat) ClipPane.Shape.ROW else if (on == Panel.DOCK) ClipPane.Shape.SHELF else ClipPane.Shape.GRID,
            { service?.clips?.find(it).orEmpty() },
            key = { label, onPress -> KeyButton(context) { onPress() }.apply { text = label }.style(1f, SMALL_KEY_DP, special = true) },
            // Copy and cut stay, so the new clip shows; paste goes back.
            onAction = { type(it); if (it == Key.Edit.PASTE) pasted() },
            onPaste = ::paste,
            onHold = ::holdClip,
        )

        init {
            gravity = Gravity.CENTER_VERTICAL
            addView(button)
            addView(mode)
            addView(find)
            addView(title, LayoutParams(0, MATCH, 1f))
            if (flat) addView(clips, LayoutParams(0, MATCH, 1f))
            val switch = iconButton(icon(on.other), on.other.label) {}
            switch.setOnClickListener { switchAt(it) }
            addView(switch)
            addView(iconButton(R.drawable.ic_mic, "Dictate") { toggleDictation() }.also { mics += it })
            for (i in 0 until childCount) getChildAt(i).let { if (it is ImageButton) it.layoutParams.height = keyHeight(TOOLBAR_DP) }
            headers[on] = this
        }

        val buttons get() = (0 until childCount).map(::getChildAt).filter { it is ImageButton && it !== find }

        private fun pasted() { word = null; closeClipboard(); autoShift() }

        fun paste(clip: String) {
            type(Key.Text(clip)); pasted()
            service?.clips?.add(clip) // used last, so first
        }

        /** The search is typed where the title is. */
        fun search(query: String?) {
            clips.query = query
            find.contentDescription = if (query == null) "Search" else "Close search"
            find.setColorFilter(if (query == null) MUTED else TEXT)
            title.text = query?.ifEmpty { "Search" } ?: ""
            title.setTextColor(if (query == "" || query != null && clips.found == null) MUTED else TEXT)
        }

        fun showClips(show: Boolean) {
            button.setImageResource(if (show) R.drawable.ic_close else R.drawable.ic_clipboard)
            button.contentDescription = if (show) "Close clipboard" else "Clipboard"
            mode.visibility = if (show) View.GONE else View.VISIBLE
            find.visibility = if (show) View.VISIBLE else View.GONE
            title.text = ""
            if (flat) title.visibility = if (show) View.GONE else View.VISIBLE
            if (show) { clips.fill(); service?.watchClips { clips.fill(); refreshStatus() } }
            clips.visibility = if (show) View.VISIBLE else View.GONE
        }
    }

    /** Every page has the same number of rows, so switching pages doesn't resize the keyboard. */
    private fun populateRows() {
        leftKeys.removeAll { it.parent?.parent === rowsContainer }
        rowsContainer.removeAllViews()
        letterKeys.clear()
        shiftKey = null
        rowsContainer.addView(keyRow("1234567890"))
        when (page) {
            SYMBOLS -> {
                rowsContainer.addView(keyRow("@#\$_&-+()/"))
                rowsContainer.addView(keyRow("%^=~<>[]{}"))
                rowsContainer.addView(lastRow("*\"':;!?") { specialKey("=\\<", it) { page = MORE_SYMBOLS; populateRows() } })
            }
            MORE_SYMBOLS -> {
                rowsContainer.addView(keyRow("~`|•√π÷×¶∆"))
                rowsContainer.addView(keyRow("£¢€¥^°={}"))
                rowsContainer.addView(lastRow("\\©®™℅[]") { specialKey("?123", it) { page = SYMBOLS; populateRows() } })
            }
            else -> { // LETTERS — Gboard's layout with its number row on
                rowsContainer.addView(keyRow("qwertyuiop"))
                rowsContainer.addView(centeredKeyRow("asdfghjkl"))
                rowsContainer.addView(lastRow("zxcvbnm") { weight ->
                    iconKey(R.drawable.ic_shift, "Shift", weight) { shift.tap(SystemClock.uptimeMillis()); refreshShift() }.also { shiftKey = it }
                })
            }
        }
        rowsContainer.addView(bottomRow())
        refreshShift()
    }

    /** Gboard-style bottom row: mode-switch · comma · wide space · period · enter. */
    private fun bottomRow() = halves({
        if (page == LETTERS) {
            addView(specialKey("?123", 1.5f) { page = SYMBOLS; shift.reset(); populateRows() }.pill())
        } else {
            addView(specialKey("ABC", 1.5f) { page = LETTERS; populateRows(); autoShift() }.pill())
        }
        addView(charKey(if (page == MORE_SYMBOLS) '<' else ',').apply { setBackgroundColor(SPECIAL_BG) })
        addView(spaceKey())
    }, {
        if (split) addView(spaceKey())
        addView(charKey(if (page == MORE_SYMBOLS) '>' else '.').apply { setBackgroundColor(SPECIAL_BG) })
        addView(iconKey(R.drawable.ic_enter, "Enter") { onSpecial(AndroidKey.ENTER, repeat = false) }.pill())
    })

    /** One for each thumb when the keys are in halves. */
    private fun spaceKey() = specialKey("", if (split) 2.5f else 5f) { onSpace() }
        .apply { movesCaret = true; contentDescription = "Space"; setBackgroundColor(KEY_BG) }

    /** The last row of characters, between a key made by [first] for its weight, and backspace. */
    private fun lastRow(chars: String, first: (weight: Float) -> View) = halves({
        addView(first(if (split) 1f else 1.5f))
        for (c in chars.take(4)) addView(charKey(c))
    }, {
        for (c in chars.drop(4)) addView(charKey(c))
        addView(heldKey("", if (split) 2f else 1.5f, AndroidKey.DEL, KEY_DP).apply {
            icon = getDrawable(R.drawable.ic_backspace); contentDescription = "Backspace"; deletes = true
        })
    })

    private fun iconKey(iconRes: Int, label: String, weight: Float = 1.5f, onClick: () -> Unit) =
        specialKey("", weight, onClick = onClick).apply { icon = getDrawable(iconRes); contentDescription = label }

    /** Termux's extra-keys bar. */
    private fun extraKeyRows(): List<LinearLayout> {
        fun LinearLayout.tap(label: String, keyCode: Int) =
            addView(specialKey(label, 1f, SMALL_KEY_DP) { onSpecial(keyCode, repeat = false) })
        fun LinearLayout.held(label: String, keyCode: Int) = addView(heldKey(label, 1f, keyCode, SMALL_KEY_DP))
        fun LinearLayout.char(c: Char) = addView(specialKey(c.toString(), 1f, SMALL_KEY_DP) { onKey(c) })
        fun LinearLayout.modifier(label: String, m: Modifier) =
            addView(specialKey(label, 1f, SMALL_KEY_DP) { toggleModifier(m) }.also { modifierKeys[m] = it })
        return listOf(
            halves({
                tap("Escape", AndroidKey.ESCAPE); char('/'); char('-')
            }, {
                tap("Home", AndroidKey.MOVE_HOME); held("↑", AndroidKey.DPAD_UP); tap("End", AndroidKey.MOVE_END)
                held("Page up", AndroidKey.PAGE_UP)
            }),
            halves({
                tap("Tab", AndroidKey.TAB); modifier("Control", Modifier.CTRL); modifier("Alt", Modifier.ALT)
            }, {
                held("←", AndroidKey.DPAD_LEFT); held("↓", AndroidKey.DPAD_DOWN); held("→", AndroidKey.DPAD_RIGHT)
                held("Page down", AndroidKey.PAGE_DOWN)
            }),
        )
    }

    private val letterKeys = mutableListOf<KeyButton>()

    private fun keyRow(chars: String) =
        halves({ for (c in chars.take(5)) addView(charKey(c)) }, { for (c in chars.drop(5)) addView(charKey(c)) })

    /** Like [keyRow] but inset by half a key on each side, so a 9-key row centers under a 10-key one. */
    private fun centeredKeyRow(chars: String) = halves({
        if (!split) addView(spacer(0.5f))
        for (c in chars.take(5)) addView(charKey(c))
    }, {
        if (split) addView(spacer(0.5f))
        for (c in chars.drop(5)) addView(charKey(c))
        addView(spacer(0.5f))
    })

    /** A row of keys, with its halves apart when the phone is on its side. */
    private fun halves(left: LinearLayout.() -> Unit, right: LinearLayout.() -> Unit) = row {
        if (!split) { left(); right(); return@row }
        fun half(keys: LinearLayout.() -> Unit) = row(keys).also { it.layoutParams = LinearLayout.LayoutParams(halfWidth(), WRAP) }
        addView(half(left).also { leftKeys += it })
        addView(spacer(1f))
        addView(half(right))
    }

    private fun halfWidth() = if (split) dp(minOf(HALF_DP, (resources.configuration.screenWidthDp * HALF_FRACTION).toInt())) else 0

    // Space (not a bare View) shrink-wraps to zero height; a plain View would expand to fill the
    // row's available height and stretch the whole panel.
    private fun spacer(weight: Float) = android.widget.Space(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, WRAP, weight)
    }

    private fun row(block: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false // keys of different text sizes line up by their edges
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = keyHeight(KEY_GAP_DP) }
        block()
    }

    /**
     * Keys shrink on short screens so the panel leaves some trackpad free. In halves there is trackpad beside them, and
     * they only have to stay below the top bar.
     */
    private fun keyHeight(dp: Int): Int {
        val height = resources.configuration.screenHeightDp
        val fit = if (Look.onSide(resources.configuration)) (height - AROUND_DP) / KEYS_DP else height * MAX_PANEL_FRACTION / PANEL_DP
        return dp((dp * fit.coerceAtMost(1f)).toInt())
    }

    private fun KeyButton.style(weight: Float, heightDp: Int, special: Boolean) = apply {
        textSize = if (!special) (if (split) 20f else 22f) else if (heightDp != SMALL_KEY_DP) 15f else if (split) 11f else 12f
        setTextColor(if (special) MUTED else TEXT)
        setBackgroundColor(if (special) SPECIAL_BG else KEY_BG)
        layoutParams = LinearLayout.LayoutParams(0, keyHeight(heightDp), weight).apply { marginStart = dp(2); marginEnd = dp(3) }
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
        setTextColor(TEXT); textSize = 32f; isAllCaps = false; gravity = Gravity.CENTER
        minHeight = dp(60); includeFontPadding = false
        visibility = View.GONE
        elevation = dp(8).toFloat()
        background = GradientDrawable().apply {
            setColor(Look.PREVIEW_BG); cornerRadius = dp(30).toFloat()
            setStroke(dp(1), Look.PREVIEW_EDGE)
        }
        layoutParams = FrameLayout.LayoutParams(WRAP, WRAP)
    }

    private fun showKeyPreview(anchor: View, label: String) {
        keyPreview.text = label
        keyPreview.minWidth = maxOf(dp(48), anchor.width + dp(8))
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        keyPreview.measure(spec, spec)
        val a = IntArray(2); anchor.getLocationOnScreen(a)
        val r = IntArray(2); root.getLocationOnScreen(r)
        (keyPreview.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = Gravity.TOP or Gravity.START
            leftMargin = (a[0] - r[0] + anchor.width / 2 - keyPreview.measuredWidth / 2).coerceIn(dp(2), maxOf(dp(2), root.width - keyPreview.measuredWidth - dp(2)))
            topMargin = (a[1] - r[1] - keyPreview.measuredHeight - dp(4)).coerceAtLeast(dp(2))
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
        root.onControl = { fan.stop() }
        trackpad.onPadFrame = { f -> fan.onFrame(f) { service?.submitPadFrame(it) } }

        statusBar = buildStatusBar()
        draftCard = buildDraftCard()
        root.addView(statusBar, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.TOP })
        root.addView(draftCard, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.BOTTOM })
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeDraft() }

        keyboardPanel = buildKeyboardPanel()
        dockPanel = buildDockPanel()
        root.addView(dockPanel.appList, FrameLayout.LayoutParams(MATCH, MATCH))
        for (p in panels()) root.addView(p, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.BOTTOM })
        root.addView(dockPanel.menu, FrameLayout.LayoutParams(MATCH, MATCH))
        root.panels = panels()

        morph = Morph(this) {
            Morph.Parts(
                dockPanel, dockPanel.tiles, dockPanel.divider, headers.getValue(Panel.DOCK).buttons,
                keyboardPanel, keysArea.all, headers.getValue(Panel.KEYBOARD).buttons,
            )
        }
        root.addView(morph, FrameLayout.LayoutParams(MATCH, MATCH))

        // Above the keyboard panel so the bubble is never clipped by it.
        keyPreview = makeKeyPreview()
        root.addView(keyPreview)

        again = View(this).apply { visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; setOnClickListener { switchAt(this) } }
        root.addView(again)

        menu = buildMenu()
        root.addView(menu, FrameLayout.LayoutParams(MATCH, MATCH))

        refreshPanel()

        // Inset the top bar below the status bar / cutout, and the keyboard panel above the
        // navigation bar (3-button or gesture), so its bottom row is never hidden.
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top = insets.getInsets(WindowInsets.Type.statusBars()).top
            topInset = top
            guardTop()
            // Its room is kept while it is away, so nothing moves when it comes.
            val bar = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
            val nav = bar.bottom
            navInset = nav
            val side = Insets.max(bar, insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()))
            statusBar.setPadding(side.left + dp(14), top + dp(8), side.right + dp(14), dp(10))
            dockPanel.appList.setPadding(side.left, top, side.right, 0)
            menu.setPadding(side.left, 0, side.right, 0)
            val low = if (Look.onSide(resources.configuration)) 6 else 12
            for (p in panels()) p.setPadding(side.left + dp(8), dp(8), side.right + dp(8), dp(low) + nav)
            root.post(::refreshDraft)
            insets
        }
        return root
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (dockPanel.menu.isOpen) dockPanel.menu.close()
        else if (dockPanel.appList.isShown) dockPanel.appList.back()
        else if (menu.isOpen) closeMenu()
        else if (clipQuery != null) clipQuery = null
        else if (clipboardOpen) closeClipboard()
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** Rotating doesn't recreate the activity, so rebuild the panels at the new size. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        fan.stop()
        morph.finish()
        endAgain.run()
        if (clipboardOpen) showClipboard(false)
        mics.clear(); readers.clear()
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
        refreshDraft()
        root.requestApplyInsets()
    }

    private fun panels() = listOf(keyboardPanel, dockPanel)

    /** The same as the [Header], in the same order, so the hand learns them once. Each shows what it switches to. */
    private fun fanButtons(): List<Fan.Button> {
        val next = panel.other
        return listOf(
            if (clipboardOpen) Fan.Button(R.drawable.ic_close, "Close clipboard") { closeClipboard() }
            else Fan.Button(R.drawable.ic_clipboard, "Clipboard") { showClipboard(true) },
            if (reader) Fan.Button(R.drawable.ic_pointer, "Pointer") { pickReader(false) }
            else Fan.Button(R.drawable.ic_reader, "Reader") { pickReader(true) },
            Fan.Button(icon(next), next.label) { show(next) },
            if (listening) Fan.Button(R.drawable.ic_stop, "Stop dictation") { toggleDictation() }
            else Fan.Button(R.drawable.ic_mic, "Dictate") { toggleDictation() },
        )
    }

    /** There is trackpad between two halves of the keyboard. */
    private val gapOpen get() = keyboardPanel.visibility == View.VISIBLE && split

    private fun freePad(): RectF? {
        if (menu.isOpen || dockPanel.appList.isShown) return null
        val top = statusBar.bottom
        val draftTop = if (draftCard.isShown) root.height + (draftAt ?: 0f).toInt() - draftCard.height else Int.MAX_VALUE
        if (gapOpen) return RectF(keyboardPanel.gapLeft, top.toFloat(), keyboardPanel.gapRight, minOf(root.height, draftTop).toFloat())
        val bottom = minOf(panels().first { it.isShown }.top, draftTop)
        // Above a keyboard in one piece on a short screen there is only the top bar. It leaves room between its ends.
        return RectF(0f, (if (bottom - top >= dp(LOW_PAD_DP)) top else topInset).toFloat(), root.width.toFloat(), bottom.toFloat())
    }

    private fun buildDockPanel(header: Header = Header(Panel.DOCK, flat = resources.configuration.screenWidthDp > 600)) = DockPanel(
        this, root, catalog, prefs,
        onOpen = { id ->
            val opened = service?.openApp(id) == true
            if (!opened) { if (service?.hasMonitor == true) tell(R.drawable.ic_apps, "Couldn't open") else tell(R.drawable.ic_monitor, "Connect a monitor") }
            opened
        },
        isOpen = { service?.isOpen(it) == true },
        onQuit = { id -> service?.quitApp(id) { if (!it) tell(R.drawable.ic_apps, "Couldn't quit") } },
        onPlace = { place, icon -> if (service?.placeWindow(place) == true) say(icon, "Again for another width") else tell(icon, "No window") },
        onTyping = ::onSearchTyping,
        onFull = ::refuse,
        header = header, clips = header.clips,
    )

    private fun icon(p: Panel) = if (p == Panel.DOCK) R.drawable.ic_dock else R.drawable.ic_keyboard

    /** The panels differ in height, so the switch moves away as it is pressed. For a moment its old place still works. */
    private fun switchAt(pressed: View) {
        if (pressed !== again) {
            val at = IntArray(2).also(pressed::getLocationInWindow); val origin = IntArray(2).also(root::getLocationInWindow)
            again.layoutParams = FrameLayout.LayoutParams(pressed.width, pressed.height).apply { leftMargin = at[0] - origin[0]; topMargin = at[1] - origin[1] }
        }
        (again.layoutParams as FrameLayout.LayoutParams).let { change(panel.other, it.leftMargin + it.width / 2f, it.topMargin + it.height / 2f) }
        again.visibility = View.VISIBLE
        handler.removeCallbacks(endAgain)
        handler.postDelayed(endAgain, AGAIN_MS)
    }

    private val endAgain = Runnable { again.visibility = View.GONE }

    private fun buildStatusBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(10))
            setOnClickListener { openAccessibilitySettings() }
            isClickable = false
        }
        bar.addView(iconButton(R.drawable.ic_menu, "Menu") { openMenu() })
        statusDot = StatusDot(this, RECORDING)
        bar.addView(statusDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(8) })
        statusIcon = ImageView(this)
        bar.addView(statusIcon, LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(8) })
        statusText = TextView(this).apply {
            text = "Starting…"; setTextColor(TEXT); textSize = 12f; typeface = Typeface.MONOSPACE
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
        }
        bar.addView(statusText, LinearLayout.LayoutParams(0, WRAP, 1f))
        return bar
    }

    // ---- menu ----

    private inner class Menu : Popover(this@MainActivity) {
        fun open() = grow(menuScroll, dp(20).toFloat(), 0f) // under its icon
        override fun onClosed() = menuCard.removeAllViews() // stops the recording dot's timer
    }

    private fun buildMenu() = Menu().apply {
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

    private fun closeMenu() = menu.close()

    private fun openMenu() = usage.size { bytes ->
        (menuScroll.layoutParams as FrameLayout.LayoutParams).apply { topMargin = statusBar.bottom; bottomMargin = navInset + dp(8) }
        fillMenu(bytes)
        menuScroll.scrollTo(0, 0)
        menu.open()
    }

    private fun fillMenu(logBytes: Long) {
        menuCard.removeAllViews()
        menuItem(R.drawable.ic_notifications, "Notifications") { service?.openNotifications() ?: openAccessibilitySettings() }
        menuItem(R.drawable.ic_apps, "Applications") {
            if (panel != Panel.DOCK) show(Panel.DOCK) else if (clipboardOpen) showClipboard(false)
            dockPanel.openAppList()
        }
        menuDivider()
        menuItem(R.drawable.ic_feedback, "Feedback") { openLink("$REPO/issues") }
        menuItem(R.drawable.ic_record, "Record trace", if (usage.enabled) "On" else "Off") {
            usage.setEnabled(!usage.enabled)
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
        try { startActivity(page) } catch (e: ActivityNotFoundException) { tell(R.drawable.ic_monitor, "Couldn't open") }
    }

    private fun confirmDelete(size: String) {
        AlertDialog.Builder(this)
            .setMessage("Delete $size of logs?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> usage.delete {} }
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
            if (file == null) return@export tell(R.drawable.ic_share, "Couldn't pack the logs")
            val uri = Uri.Builder().scheme("content").authority("$packageName.share").appendPath(file.name).build()
            val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(file.name, uri) // carries the read permission to the share sheet
            startActivity(Intent.createChooser(send, null))
        }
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
        const val KEY_DP = 43
        const val SMALL_KEY_DP = 33
        const val KEY_GAP_DP = 7 // between rows
        const val TOOLBAR_DP = 40
        const val KEYS_DP = 5f * KEY_DP + 2 * SMALL_KEY_DP + 7 * KEY_GAP_DP + TOOLBAR_DP
        const val PANEL_DP = KEYS_DP + 20
        const val AGAIN_MS = 700L
        const val DRAFT_GAP_DP = 8
        const val DRAFT_MS = 260L
        const val TOLD_MS = 4000L
        const val LOW_PAD_DP = 160
        const val MAX_PANEL_FRACTION = 0.7f
        const val AROUND_DP = 116 // the top bar and system bars
        const val HALF_DP = 260
        const val HALF_FRACTION = 0.36f

    }
}
