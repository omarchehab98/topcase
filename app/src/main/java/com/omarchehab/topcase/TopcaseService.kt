package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Bounds
import com.omarchehab.topcase.core.ClipHistory
import com.omarchehab.topcase.core.PointerController
import com.omarchehab.topcase.core.DictationBuffer
import com.omarchehab.topcase.core.DictationSpan
import com.omarchehab.topcase.core.DisplayInfo
import com.omarchehab.topcase.core.MonitorPicker
import com.omarchehab.topcase.core.OpenApps
import com.omarchehab.topcase.core.GestureAction
import com.omarchehab.topcase.core.GestureRecognizer
import com.omarchehab.topcase.core.InputPipeline
import com.omarchehab.topcase.core.KeyMapper
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.PadPhase
import com.omarchehab.topcase.core.PauseController
import com.omarchehab.topcase.core.Place
import com.omarchehab.topcase.core.TextEdit

/**
 * The hub. As an enabled AccessibilityService it runs whenever the user has
 * turned it on in Settings, and it: owns the pure pipeline (gesture → pointer → pause → sink), draws
 * the pointer on the monitor, tracks which display is the monitor, and dispatches gestures.
 * The UI ([MainActivity]) feeds it pad frames via [instance].
 *
 * Everything runs on the **main thread** — pad frames arrive there (touch events) and display
 * callbacks are delivered there — so [PointerController] is only ever touched from one thread and
 * `dispatchGesture` is called where the platform expects it. No background handler.
 */
class TopcaseService : AccessibilityService() {

    data class State(val monitor: DisplayInfo?, val paused: Boolean)

    var onState: ((State) -> Unit)? = null
        set(value) { field = value; value?.invoke(currentState()) }

    private val pause = PauseController()
    private val pointer = PointerController()
    private val gestures = GestureRecognizer()
    private val monitors = MonitorPicker()

    private val usage by lazy { UsageRecorder.get(this) }

    private lateinit var overlay: PointerOverlay
    private lateinit var sink: AccessibilityInputSink
    private lateinit var pipeline: InputPipeline
    private lateinit var displayManager: DisplayManager
    private val main = Handler(Looper.getMainLooper())

    /** Called when the user clicks, types or pauses, any of which ends a dictation in progress. */
    var onManualInput: (() -> Unit)? = null

    /** Called once a click on the monitor has had time to focus a field. */
    var onFieldChange: (() -> Unit)? = null

    /** Called when [pendingDictation] changes. */
    var onPendingDictation: (() -> Unit)? = null

    private val pending = DictationBuffer()
    private var flushTries = 0
    private val flushPending = Runnable { tryFlush() }

    private var span: DictationSpan? = null
    private var lastDesktopTouchMs = 0L

    @Volatile private var targetDisplayId = INVALID
    private var lastClick: com.omarchehab.topcase.core.Point? = null

    // Local mirror of the clicked field's text, so typing is deterministic (SET_TEXT is async, so
    // re-reading the node every keystroke could drop characters). Synced when the field is clicked.
    private var edit = TextEdit()

    // Set when something other than our own text edits may have changed the field or its selection;
    // the next edit re-reads it first.
    private var stale = false

    // Set once a real key was sent: TAB and the like can move focus, so follow it rather than the
    // last click.
    private var followFocus = false

    private val keyMapper = KeyMapper()

    /** Text copied or cut through Topcase. Android won't let it read what other apps copy. */
    val clips = ClipHistory()

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = PointerOverlay(this)
        sink = AccessibilityInputSink(this, overlay)
        pipeline = InputPipeline(sink, pointer, pause)
        pipeline.onClick = { onClick?.invoke(it) }
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(displayListener, main)
        instance = this
        applyUsageRecording()
        refreshDisplays()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        if (instance === this) instance = null
        topEdge.set(0) {}
        if (lookerThread.isAlive) lookerThread.quitSafely()
        if (::displayManager.isInitialized) runCatching { displayManager.unregisterDisplayListener(displayListener) }
        if (::overlay.isInitialized) runCatching { overlay.detach() }
    }

    /** A click reached the monitor: left if true, right if false. */
    var onClick: ((Boolean) -> Unit)? = null

    /** Called on the main thread (touch events). Runs the whole pipeline inline. */
    fun submitPadFrame(frame: PadFrame) {
        val displayId = targetDisplayId
        if (displayId == INVALID) return
        if (frame.phase == PadPhase.DOWN && frame.pointerCount == 1) {
            usage.snapshot { windowsOnAllDisplays.get(displayId).orEmpty() }
        }
        for (action in gestures.onFrame(frame)) {
            // Remember where the user clicked on the desktop — that's the text field to type into,
            // since it is never truly input-focused while this app is foreground.
            if (action !is GestureAction.Move) lastDesktopTouchMs = SystemClock.uptimeMillis()
            if (action == GestureAction.LeftClick) {
                manualInput()
                followFocus = false
                lastClick = pointer.positionFor(displayId)
                clickedMs = SystemClock.uptimeMillis()
                dropProof()
                syncBuffer()
                main.postDelayed({ onFieldChange?.invoke() }, FIELD_MS)
            }
            pipeline.dispatch(displayId, action, frame.timeMs)
            usage.action(frame.timeMs, action, pointer.positionFor(displayId))
            if (action == GestureAction.LeftClick && !pending.isEmpty && !pause.isPaused) {
                flushTries = 0
                main.removeCallbacks(flushPending)
                main.postDelayed(flushPending, FLUSH_RETRY_MS)
            }
        }
    }

    fun setPaused(paused: Boolean) {
        if (paused) { manualInput(); sink.scrollEnd(); windows.stop(); pause.pause() } else pause.resume()
        overlay.setDimmed(paused)
        notifyState()
    }

    private val topEdge by lazy { TopEdgeGuard(this) }

    /** Takes the phone's top [height] px away from the notification shade; 0 gives it back. */
    fun guardTopEdge(height: Int, onTouch: (android.view.MotionEvent) -> Unit) = topEdge.set(height, onTouch)

    val hasMonitor: Boolean get() = targetDisplayId != INVALID

    /** Pulls down the monitor's notifications, or without a monitor the phone's, with its quick settings. */
    fun openNotifications() {
        if (hasMonitor) sink.pullDown(targetDisplayId) else performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
    }

    private val windows by lazy { DesktopWindows(this, { id, x1, y1, x2, y2, ms, done -> sink.drag(id, x1, y1, x2, y2, ms, done) }) { looker.post(it) } }

    /** Moves the monitor's front window, or takes it to its next width there. Returns whether there was one. */
    fun placeWindow(place: Place): Boolean {
        val display = findMonitor() ?: return false
        if (pause.isPaused) return false
        leaveClickedField()
        return windows.place(display, place)
    }

    private val openApps = OpenApps()
    private val lookerThread = HandlerThread("topcase-windows")
    private val looker by lazy { Handler(lookerThread.apply { start() }.looper) }
    private val look = Runnable { lookAtWindows() }

    /** The home screen lies behind every window, so it never covers one. */
    private val homes by lazy {
        listOf(Intent.CATEGORY_HOME, Intent.CATEGORY_SECONDARY_HOME).flatMap {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0)
        }.mapTo(HashSet()) { it.activityInfo.packageName }
    }

    fun isOpen(id: String) = ComponentName.unflattenFromString(id)?.packageName.orEmpty() in openApps

    /** Not on the main thread: an app that hangs would hold up the trackpad. */
    private fun lookAtWindows() {
        val display = targetDisplayId
        if (display == INVALID) return
        val found = runCatching { windows.on(display).filter { it.app !in homes } }.getOrNull() ?: return
        main.post { if (display == targetDisplayId) openApps.see(found) }
    }

    private fun lookSoon() {
        looker.removeCallbacks(look)
        looker.postDelayed(look, LOOK_MS)
    }

    /** Quits an app on the monitor. [done] gets whether that worked. */
    fun quitApp(id: String, done: (Boolean) -> Unit) {
        val app = ComponentName.unflattenFromString(id)?.packageName
        if (app == null || !hasMonitor || pause.isPaused) return done(false)
        leaveClickedField()
        if (windows.close(targetDisplayId, app)) return done(true)
        // Behind other windows: bring it to the front first.
        if (!openApp(id)) return done(false)
        var tries = CLOSE_TRIES
        fun retry() {
            main.postDelayed({
                if (pause.isPaused || !hasMonitor) done(false)
                else if (windows.close(targetDisplayId, app)) done(true)
                else if (--tries > 0) retry() else done(false)
            }, CLOSE_RETRY_MS)
        }
        retry()
    }

    /** Opens an app on the monitor, or brings its window to the front there. */
    fun openApp(id: String): Boolean {
        val component = ComponentName.unflattenFromString(id) ?: return false
        if (!hasMonitor || pause.isPaused) return false
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId).toBundle())
            leaveClickedField()
            true
        } catch (e: RuntimeException) { // uninstalled, or not allowed on that display
            Log.e("TopcaseDock", "can't open $id", e)
            false
        }
    }

    /** Opens a web page on the monitor, where there is room to read and type. Returns whether it could. */
    fun openLink(page: Intent): Boolean {
        if (!hasMonitor || pause.isPaused) return false
        return try {
            startActivity(Intent(page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId).toBundle())
            leaveClickedField()
            true
        } catch (e: RuntimeException) { // no browser, or not allowed on that display
            Log.e("TopcaseLink", "can't open ${page.data}", e)
            false
        }
    }

    /** Windows are moving, so the last click no longer says where to type. The focus does. */
    private fun leaveClickedField() {
        manualInput()
        dropProof()
        lastDesktopTouchMs = SystemClock.uptimeMillis()
        lastClick = null
        followFocus = true
        stale = true
    }

    val isPaused: Boolean get() = pause.isPaused

    // ---- input focus and the system keyboard ----

    /** Whether a tap, scroll or drag was sent to the desktop within the last [ms]. */
    fun touchedDesktopWithin(ms: Long) = SystemClock.uptimeMillis() - lastDesktopTouchMs <= ms

    /** Whether system UI on the phone itself (e.g. the notification shade) has input focus. */
    fun phoneSystemUiFocused(): Boolean =
        windowsOnAllDisplays.get(Display.DEFAULT_DISPLAY).orEmpty()
            .any { it.type == AccessibilityWindowInfo.TYPE_SYSTEM && it.isFocused }

    /**
     * Keep the system keyboard (Gboard) off every display, or hand control back to Android, which
     * then re-shows it if a focused field still wants it. Android resets this if the service stops.
     */
    fun setSystemKeyboardHidden(hidden: Boolean) {
        softKeyboardController.setShowMode(if (hidden) SHOW_MODE_HIDDEN else SHOW_MODE_AUTO)
    }

    // ---- keyboard (accessibility edits on the focused desktop field) ----
    //
    // The Topcase keys are Buttons, which never take input focus, so the desktop field stays
    // focused while you type. Each keystroke edits that focused field's text via accessibility —
    // insert at the caret, delete, submit, and the standard clipboard actions.

    val hasFocusedField: Boolean get() = targetField() != null

    /** The field's real text ("" when it's only showing its hint placeholder). */
    private fun currentText(n: AccessibilityNodeInfo): String =
        if (n.isShowingHintText) "" else (n.text?.toString() ?: "")

    /** Load the clicked field's current text into the local copy. */
    private fun syncBuffer() {
        edit = TextEdit(targetField()?.let { currentText(it) } ?: "")
        stale = true // the click puts the caret somewhere in it; look where before typing
    }

    /** Re-read [n]'s text and selection if they may have changed since our last edit. */
    private fun refreshIfStale(n: AccessibilityNodeInfo) {
        if (!stale) return
        stale = false
        n.refresh()
        val text = if (n.isPassword) edit.text else currentText(n) // passwords read back as dots
        val a = n.textSelectionStart
        val b = n.textSelectionEnd
        edit = if (a in 0..text.length && b in 0..text.length) TextEdit(text, a, b) else TextEdit(text)
    }

    private fun write(n: AccessibilityNodeInfo, next: TextEdit): Boolean {
        edit = next
        return setText(n, next.text, next.start)
    }

    /**
     * Pick up edits made outside Topcase (typing in Gboard) so the next write doesn't erase them.
     * Passwords read back as dots, so those keep the local copy.
     */
    fun resyncIfChanged() {
        val n = targetField() ?: return
        if (n.isPassword) return
        val text = currentText(n)
        if (text == edit.text) return
        edit = TextEdit(text, if (n.isFocused && n.textSelectionEnd in 0..text.length) n.textSelectionEnd else text.length)
    }

    /** Write the recognizer's current guess for this utterance, replacing its previous guess. */
    fun dictate(words: String, final: Boolean) {
        if (!pause.isPaused && words.isNotBlank()) {
            dropProof()
            val n = targetField()
            if (!pending.isEmpty || (n == null && inputConnection() == null)) {
                pending.add(words, final)
                onPendingDictation?.invoke()
            } else if (n != null) {
                val s = span ?: run {
                    refreshIfStale(n)
                    resyncIfChanged()
                    if (edit.start != edit.end) edit = edit.insert("") // speech replaces a selection
                    DictationSpan(edit.text, edit.start).also { span = it }
                }
                val out = s.render(words)
                write(n, TextEdit(out.text, out.caret))
            } else if (final) {
                commitText("$words ") // e.g. a terminal, which has no text to revise
            }
        }
        if (final) { span = null; pending.endUtterance() }
    }

    /** Words dictated with no text field to go to. The next clicked field gets them. */
    val pendingDictation: String get() = pending.text

    fun clearPendingDictation() {
        main.removeCallbacks(flushPending)
        pending.clear()
        onPendingDictation?.invoke()
    }

    /**
     * After a click, put the pending words into the field it focused: the one clicked, or one the
     * click opened (a search icon, say). That takes a moment, so retry for a while. If no field turns
     * up, the words stay pending.
     */
    private fun tryFlush() {
        if (pending.isEmpty || pause.isPaused) return
        val last = ++flushTries >= FLUSH_TRIES
        val n = targetField() ?: focusedNode()?.takeIf { it.isEditable }?.also { followFocus = true }
        val ready = if (n != null) n.isFocused || last else inputConnection() != null
        if (!ready) {
            if (!last) main.postDelayed(flushPending, FLUSH_RETRY_MS)
            return
        }
        // Insert at the caret the click placed; an unfocused field has none, so that appends.
        if (n != null) { if (n.isFocused) stale = true else syncBuffer() }
        val words = pending.text
        clearPendingDictation()
        dictate(words, final = true)
    }

    private fun manualInput() {
        span = null
        pending.endUtterance()
        onManualInput?.invoke()
    }

    // ---- typing straight into the field ----
    //
    // The input connection types at the field's real caret and leaves the rest of the field alone.
    // Writing the whole text back (ACTION_SET_TEXT) works in more places, but turns mentions and formatting
    // into plain text. So use the connection once the field has focus, and check the first time in each app
    // that the text really arrived. If it didn't, write it the old way and stay with that for the app.

    private val direct = HashMap<String?, Boolean>()
    private val unproven = StringBuilder()
    private var proof = 0 // the check under way
    private var clickedMs = 0L

    /** Something other than typing is about to change the field, so a check under way would prove nothing. */
    private fun dropProof() { proof++; unproven.clear() }

    private fun canTypeDirectly(n: AccessibilityNodeInfo?): Boolean {
        if (inputConnection() == null) return false
        if (n == null) return true
        if (direct[n.packageName?.toString()] == false) return false
        // Right after a click the connection may still be the last field's.
        return followFocus || (n.isFocused && SystemClock.uptimeMillis() - clickedMs > CONNECT_MS)
    }

    private fun typeDirectly(n: AccessibilityNodeInfo?, insert: CharSequence) {
        val app = n?.packageName?.toString()
        val check = app != null && app !in direct && !n.isPassword
        if (check && unproven.isEmpty()) {
            stale = true
            refreshIfStale(n)
            val before = edit
            val mine = ++proof
            main.postDelayed({
                if (mine != proof) return@postDelayed
                val typed = unproven.toString()
                unproven.clear()
                if (pause.isPaused || typed.isEmpty() || !n.refresh()) return@postDelayed
                val arrived = currentText(n) != before.text
                direct[app] = arrived
                if (!arrived) write(n, before.insert(typed))
            }, PROVE_MS)
        }
        if (check) unproven.append(insert)
        commitText(insert)
    }

    private fun inputType(): Int =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || inputConnection() == null) 0
        else inputMethod?.currentInputEditorInfo?.inputType ?: 0

    /** Whether the field is for sentences: a message or a note, not a password, an address or a terminal. */
    val inProse: Boolean get() = inputType().let {
        it and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && it and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES != 0
    }

    /** Whether the field wants the next letter to be a capital. */
    fun wantsCapital(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || pause.isPaused) return false
        val type = inputType()
        if (type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT || type and CAPS == 0) return false
        return (inputConnection()?.getCursorCapsMode(type) ?: 0) != 0
    }

    /** Turns a word and a space into the end of a sentence. Returns false if that doesn't fit here. */
    fun endSentence(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || pause.isPaused || !inProse) return false
        val ic = inputConnection() ?: return false
        val around = ic.getSurroundingText(2, 0, 0) ?: return false
        val before = around.text.take(around.selectionStart)
        if (around.selectionStart != around.selectionEnd || before.length < 2 || before.last() != ' ' ||
            !before[before.length - 2].isLetterOrDigit()) return false
        manualInput()
        dropProof()
        ic.deleteSurroundingText(1, 0)
        return commitText(". ")
    }

    /** Insert [insert] at the caret and push the buffer to the clicked desktop field. */
    fun typeText(insert: CharSequence): Boolean {
        if (pause.isPaused) return false
        manualInput()
        val n = targetField()
        if (canTypeDirectly(n)) { typeDirectly(n, insert); return true }
        if (n == null) return false
        refreshIfStale(n)
        return write(n, edit.insert(insert))
    }

    /** Delete the selection, or the char before the caret. */
    fun backspace(): Boolean {
        if (pause.isPaused) return false
        manualInput()
        val n = targetField()
        if (canTypeDirectly(n)) {
            if (unproven.isNotEmpty()) unproven.setLength(unproven.length - 1)
            return sendKey(AndroidKey.DEL, emptySet())
        }
        if (n == null) return false
        refreshIfStale(n)
        val next = edit.backspace()
        return next === edit || write(n, next)
    }

    // ---- real key events (extra keys, CTRL/ALT combos) ----
    //
    // Text edits can't express ESC, TAB, arrows or CTRL+C. Those go through the accessibility input
    // connection (Android 13+), which delivers key events to the field that has input focus. Focus
    // stays on the desktop because MainActivity yields it.

    /** Whether keys have somewhere to go: an editable field, or an app such as a terminal. */
    val canType: Boolean get() = hasFocusedField || inputConnection() != null

    private fun inputConnection() =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null
        else inputMethod?.let { im ->
            im.currentInputConnection.takeIf {
                im.currentInputStarted && im.currentInputEditorInfo?.packageName != packageName
            }
        }

    private fun commitText(text: CharSequence): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        (inputConnection() ?: return false).commitText(text, 1, null)
        stale = true
        return true
    }

    private fun sendKey(keyCode: Int, modifiers: Set<Modifier>): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val ic = inputConnection() ?: return false
        val now = SystemClock.uptimeMillis()
        for (s in keyMapper.forCombo(modifiers, keyCode)) {
            ic.sendKeyEvent(
                KeyEvent(
                    now, now, if (s.down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, s.keyCode, 0,
                    s.metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE, InputDevice.SOURCE_KEYBOARD,
                )
            )
        }
        stale = true
        followFocus = true
        return true
    }

    /**
     * Press a key on the desktop. [onResult] gets false if nothing there could take it. If the clicked
     * field isn't focused yet, focuses it and retries once the input connection is up.
     */
    fun pressKey(keyCode: Int, modifiers: Set<Modifier>, onResult: (Boolean) -> Unit) {
        if (pause.isPaused) return
        manualInput()
        dropProof()
        if (sendKey(keyCode, modifiers)) return onResult(true)
        val n = targetField()
        if (n == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return onResult(dpad(keyCode, modifiers))
        }
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        main.postDelayed({ onResult(!pause.isPaused && sendKey(keyCode, modifiers)) }, IME_ENTER_RETRY_MS)
    }

    /** Press the key that types [c], e.g. for CTRL+C. */
    fun pressChar(c: Char, modifiers: Set<Modifier>, onResult: (Boolean) -> Unit) {
        if (pause.isPaused) return
        if (modifiers == setOf(Modifier.CTRL) && c.lowercaseChar() in "cx") rememberSelection()
        val key = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(charArrayOf(c))
            ?.firstOrNull { it.action == KeyEvent.ACTION_DOWN && !KeyEvent.isModifierKey(it.keyCode) }
            ?: return onResult(false)
        pressKey(key.keyCode, if (key.isShiftPressed) modifiers + Modifier.SHIFT else modifiers, onResult)
    }

    /** Plain arrows also work outside text fields, via Android's own D-pad action. */
    private fun dpad(keyCode: Int, modifiers: Set<Modifier>): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || modifiers.isNotEmpty()) return false
        // It goes to the focused display, so without this it could move around Topcase itself.
        if (windowsOnAllDisplays.get(targetDisplayId).orEmpty().none { it.isFocused }) return false
        return performGlobalAction(
            when (keyCode) {
                AndroidKey.DPAD_UP -> GLOBAL_ACTION_DPAD_UP
                AndroidKey.DPAD_DOWN -> GLOBAL_ACTION_DPAD_DOWN
                AndroidKey.DPAD_LEFT -> GLOBAL_ACTION_DPAD_LEFT
                AndroidKey.DPAD_RIGHT -> GLOBAL_ACTION_DPAD_RIGHT
                else -> return false
            }
        )
    }

    /**
     * Enter submits the field (send / go / search), like pressing Enter on a real keyboard.
     *
     * The editor action only fires on an input-focused field with a bound IME, and the desktop field
     * is neither while this app is foreground. So we try, in order:
     *   1. the editor action directly (works if the field already has an active IME connection);
     *   2. request input focus (in desktop mode each display keeps its own focus, so this doesn't
     *      disturb the phone), wait for the IME to bind, then retry the editor action;
     *   3. click the app's own send/submit button — the fallback for fields with no editor action.
     */
    fun enter(): Boolean {
        if (pause.isPaused) return false
        manualInput()
        dropProof()
        val n = targetField() ?: return sendKey(AndroidKey.ENTER, emptySet())
        // 1) A send/submit button on the field's own row (chat, search) — the most reliable submit,
        //    and it needs no input focus.
        if (clickSubmitNear(n)) { syncBuffer(); return true }
        // 2) Otherwise (e.g. a browser address bar with no button) give the field input focus, let the
        //    IME bind, then fire its editor action. IME_ENTER's return value is unreliable — it reports
        //    success even on an unfocused field where nothing happens — so we always focus first and
        //    don't branch on it.
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        main.postDelayed({
            targetField()?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            syncBuffer()
        }, IME_ENTER_RETRY_MS)
        return true
    }

    /** Click a send/submit button sitting on the same row as [field] (a chat composer / search bar). */
    private fun clickSubmitNear(field: AccessibilityNodeInfo): Boolean {
        val displayId = targetDisplayId
        if (displayId == INVALID) return false
        val fieldRect = Rect().also { field.getBoundsInScreen(it) }
        val all = windowsOnAllDisplays
        for (i in 0 until all.size()) {
            if (all.keyAt(i) != displayId) continue
            for (w in all.valueAt(i)) {
                val hit = w.root?.let { findSubmitNear(it, fieldRect) }
                if (hit != null) return hit.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        }
        return false
    }

    /** A visible, clickable Send/Search/Go control that overlaps [fieldRect]'s row and sits right of it. */
    private fun findSubmitNear(node: AccessibilityNodeInfo, fieldRect: Rect): AccessibilityNodeInfo? {
        if (node.isClickable && node.isVisibleToUser) {
            val label = (node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase()
            if (label != null && label.length <= 14 &&
                SUBMIT_HINTS.any { label == it || label.startsWith("$it ") }
            ) {
                val b = Rect().also { node.getBoundsInScreen(it) }
                val sameRow = b.top <= fieldRect.bottom && b.bottom >= fieldRect.top
                if (sameRow && b.left >= fieldRect.centerX()) return node
            }
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child -> findSubmitNear(child, fieldRect)?.let { return it } }
        }
        return null
    }

    /** Clipboard / selection actions: ACTION_COPY / ACTION_PASTE / ACTION_CUT. */
    fun editAction(actionId: Int): Boolean {
        if (pause.isPaused) return false
        manualInput()
        dropProof()
        if (actionId != AccessibilityNodeInfo.ACTION_PASTE) rememberSelection()
        val ok = targetField()?.performAction(actionId) ?: false
        stale = true // paste/cut change the field's text
        return ok
    }

    /** Add the field's selected text to [clips]. Password fields are skipped. */
    private fun rememberSelection() {
        val n = targetField() ?: return
        n.refresh()
        if (n.isPassword) return
        val text = currentText(n)
        val from = minOf(n.textSelectionStart, n.textSelectionEnd)
        val to = maxOf(n.textSelectionStart, n.textSelectionEnd)
        if (from in 0 until to && to <= text.length) clips.add(text.substring(from, to))
    }

    fun selectAll(): Boolean {
        if (pause.isPaused) return false
        manualInput()
        dropProof()
        val n = targetField() ?: return false
        val len = n.text?.length ?: 0
        stale = true
        return n.performAction(
            AccessibilityNodeInfo.ACTION_SET_SELECTION,
            Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
            },
        )
    }

    private fun setText(n: AccessibilityNodeInfo, text: String, caret: Int): Boolean {
        val ok = n.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
        )
        n.performAction(
            AccessibilityNodeInfo.ACTION_SET_SELECTION,
            Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, caret)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, caret)
            },
        )
        return ok
    }

    /**
     * The input-focused editable node on the monitor, if any.
     *
     * Uses getWindowsOnAllDisplays() — NOT getWindows(), which only returns the default display's
     * windows and is why earlier attempts never saw that field.
     */
    /**
     * The editable node the user last clicked on the monitor — found by coordinates, not
     * focus, because the desktop field is never truly input-focused while this app is foreground.
     */
    private fun targetField(): AccessibilityNodeInfo? {
        if (followFocus) focusedNode()?.let { return it.takeIf { n -> n.isEditable } }
        val p = lastClick ?: return null
        val displayId = targetDisplayId
        if (displayId == INVALID) return null
        val all = windowsOnAllDisplays
        for (i in 0 until all.size()) {
            if (all.keyAt(i) != displayId) continue
            for (w in all.valueAt(i)) {
                val hit = w.root?.let { editableAtPoint(it, p.x.toInt(), p.y.toInt()) }
                if (hit != null) return hit
            }
        }
        return null
    }

    /** Whatever has input focus on the monitor, editable or not. */
    private fun focusedNode(): AccessibilityNodeInfo? =
        windowsOnAllDisplays.get(targetDisplayId).orEmpty()
            .firstNotNullOfOrNull { it.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }

    /** Deepest editable node whose on-screen bounds contain (x, y). */
    private fun editableAtPoint(node: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        val r = Rect()
        node.getBoundsInScreen(r)
        if (!r.contains(x, y)) return null
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child -> editableAtPoint(child, x, y)?.let { return it } }
        }
        return if (node.isEditable) node else null
    }

    // ---- displays ----

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshDisplays()
        override fun onDisplayRemoved(displayId: Int) = refreshDisplays()
        override fun onDisplayChanged(displayId: Int) = refreshDisplays()
    }

    private fun refreshDisplays() {
        val monitor = findMonitor()
        targetDisplayId = monitor?.id ?: INVALID
        if (monitor != null) {
            pointer.setBounds(monitor.id, Bounds(monitor.width.toFloat(), monitor.height.toFloat()))
            displayManager.getDisplay(monitor.id)?.let {
                overlay.attach(it)
                val m = DisplayMetrics().also { m -> @Suppress("DEPRECATION") it.getRealMetrics(m) }
                sink.setDisplayBounds(monitor.width.toFloat(), monitor.height.toFloat(), m.density)
                pipeline.density = m.density
                usage.display(monitor.width, monitor.height, m.density)
            }
            // Do NOT re-centre here — setBounds preserves the current position across refreshes.
            val p = pointer.positionFor(monitor.id)
            overlay.moveTo(p.x, p.y)
        } else {
            overlay.detach()
            openApps.clear()
        }
        lookSoon()
        notifyState()
    }

    private fun findMonitor(): DisplayInfo? =
        monitors.pick(
            displayManager.displays.map { d ->
                val m = DisplayMetrics().also { @Suppress("DEPRECATION") d.getRealMetrics(it) }
                DisplayInfo(d.displayId, m.widthPixels, m.heightPixels, d.displayId == Display.DEFAULT_DISPLAY)
            }
        )

    private fun currentState() = State(if (targetDisplayId == INVALID) null else findMonitor(), pause.isPaused)

    private fun notifyState() {
        val s = currentState()
        main.post { onState?.invoke(s) }
    }

    /** Asks for word of windows coming and going and, only while recording usage, of scrolling. */
    fun applyUsageRecording() {
        val info = serviceInfo ?: return
        val on = usage.enabled
        info.eventTypes = AccessibilityEvent.TYPE_WINDOWS_CHANGED or (if (on) AccessibilityEvent.TYPE_VIEW_SCROLLED else 0)
        info.notificationTimeout = if (on) 0 else 100
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> usage.scrolled(event)
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> lookSoon()
        }
    }
    override fun onInterrupt() {}

    companion object {
        private const val INVALID = -1
        private const val IME_ENTER_RETRY_MS = 180L
        private const val FLUSH_RETRY_MS = 250L
        private const val FLUSH_TRIES = 10
        private const val CONNECT_MS = 250L
        private const val FIELD_MS = 400L
        private const val LOOK_MS = 200L
        private const val CLOSE_RETRY_MS = 200L
        private const val CLOSE_TRIES = 15
        private const val PROVE_MS = 600L
        private const val CAPS = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        private val SUBMIT_HINTS = listOf("send", "search", "go", "submit", "post", "reply", "return")

        /** Set while the service is connected; the UI talks to it through this. */
        @Volatile
        var instance: TopcaseService? = null
            private set
    }
}
