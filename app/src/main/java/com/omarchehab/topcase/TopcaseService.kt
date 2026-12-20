package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.app.ActivityOptions
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.annotation.TargetApi
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Bounds
import com.omarchehab.topcase.core.ClipHistory
import com.omarchehab.topcase.core.PointerController
import com.omarchehab.topcase.core.Pane
import com.omarchehab.topcase.core.DictationSpan
import com.omarchehab.topcase.core.Gear
import com.omarchehab.topcase.core.DisplayInfo
import com.omarchehab.topcase.core.Draft
import com.omarchehab.topcase.core.MonitorPicker
import com.omarchehab.topcase.core.OpenApps
import com.omarchehab.topcase.core.PadPhase
import com.omarchehab.topcase.core.GestureAction
import com.omarchehab.topcase.core.GestureRecognizer
import com.omarchehab.topcase.core.InputPipeline
import com.omarchehab.topcase.core.Edit
import com.omarchehab.topcase.core.EnterKey
import com.omarchehab.topcase.core.Fingers
import com.omarchehab.topcase.core.Key
import com.omarchehab.topcase.core.KeyAct
import com.omarchehab.topcase.core.KeyMapper
import com.omarchehab.topcase.core.KeyRoute
import com.omarchehab.topcase.core.KeysGoTo
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.Orders
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.Place
import com.omarchehab.topcase.core.Revision
import com.omarchehab.topcase.core.Saying
import com.omarchehab.topcase.core.ScrollPicker
import com.omarchehab.topcase.core.Point
import com.omarchehab.topcase.core.TextEdit
import com.omarchehab.topcase.core.Utterance
import com.omarchehab.topcase.core.WindowPicker

/**
 * The hub. As an enabled AccessibilityService it runs whenever the user has
 * turned it on in Settings, and it: owns the pure pipeline (gesture → pointer → sink), draws
 * the pointer on the monitor, tracks which display is the monitor, and dispatches gestures.
 * The UI ([MainActivity]) feeds it pad frames via [instance].
 *
 * Everything runs on the **main thread** — pad frames arrive there (touch events) and display
 * callbacks are delivered there — so [PointerController] is only ever touched from one thread and
 * `dispatchGesture` is called where the platform expects it. No background handler.
 */
class TopcaseService : AccessibilityService() {

    data class State(val monitor: DisplayInfo?, val gear: Gear = Gear.NONE)

    /** The phone's screen, while Topcase is in front. */
    interface Front {
        val dictation: Dictation
        fun state(now: State)
        /** [draft] changed. */
        fun draftChanged()
        /** A click on the monitor has had time to focus a field. */
        fun fieldChanged()
        /** The person went to a field on the monitor by other means than Topcase. */
        fun elsewhere()
        /** A click reached the monitor. */
        fun clicked(left: Boolean)
        /** Something on the monitor was picked up. */
        fun pickedUp()
        /** Something was asked for that couldn't be done. */
        fun refused()
        /** There was no window to show. */
        fun noWindow()
        /** [isOpen] may answer differently now. */
        fun openAppsChanged()
    }

    var front: Front? = null
        set(value) { field = value; value?.state(currentState()) }

    private val pointer = PointerController()
    private val gestures = GestureRecognizer()
    private val monitors = MonitorPicker()

    private val usage by lazy { UsageRecorder.get(this) }

    private lateinit var overlay: PointerOverlay
    private lateinit var sink: AccessibilityInputSink
    private lateinit var pipeline: InputPipeline
    private lateinit var displayManager: DisplayManager
    private val main = Handler(Looper.getMainLooper())

    private val dictation get() = front?.dictation

    val draft = Draft()
    private val delivery = Runnable { tryDeliver() }

    private var lastDesktopTouchMs = 0L

    /** The only word on what is connected. It changes in [refreshDisplays]. */
    @Volatile private var monitor: DisplayInfo? = null
    private val targetDisplayId get() = monitor?.id ?: INVALID
    private var lastClick: Point? = null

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
        overlay = PointerOverlay(this) { fingers is Fingers.Down || spread.isOpen }
        sink = AccessibilityInputSink(this, overlay) { usage.note("dragcancel") }
        pipeline = InputPipeline(sink, pointer)
        pipeline.onClick = { front?.clicked(it) }
        pipeline.onDrag = { front?.pickedUp() }
        gestures.swipePx = SWIPE_DP * resources.displayMetrics.density
        gestures.dragReachPx = GestureRecognizer.DRAG_REACH_DP * resources.displayMetrics.density
        pipeline.scrollFrom = { p -> page?.takeIf { reader && it.first == p }?.second ?: p }
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(displayListener, main)
        inputs.registerInputDeviceListener(inputListener, main)
        instance = this
        seeGear()
        refreshDisplays()
        AppCatalog.of(this).refresh() // ready before the Dock is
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
        inputs.unregisterInputDeviceListener(inputListener); main.removeCallbacks(lookAtGear)
        if (::overlay.isInitialized) runCatching { overlay.detach() }
        spread.remove()
    }

    /** One finger scrolls and two move the pointer. */
    var reader: Boolean
        get() = gestures.reader
        set(on) { gestures.reader = on; if (::overlay.isInitialized) overlay.setReader(on) }

    /** For a place of the pointer, where to scroll from there. */
    private var page: Pair<com.omarchehab.topcase.core.Point, com.omarchehab.topcase.core.Point>? = null
    private val findPage = Runnable {
        val display = targetDisplayId
        if (display == INVALID) return@Runnable
        val at = pointer.positionFor(display)
        looker.post {
            val found = runCatching { ScrollPicker.at(at, DesktopPages.of(windowsOnAllDisplays.get(display).orEmpty())) }.getOrNull()
            main.post { page = found?.let { at to it } }
        }
    }

    /** Ready before the next stroke, since looking takes too long to do as it starts. */
    fun findPageSoon() {
        main.removeCallbacks(findPage)
        if (reader && onScreen) main.postDelayed(findPage, LOOK_MS)
    }

    /** Called on the main thread (touch events). Runs the whole pipeline inline. */
    fun submitPadFrame(frame: PadFrame) {
        val touch = fingers.touch(targetDisplayId, spread.isOpen)
        fingers = if (frame.leavesFingers) touch else Fingers.Up(SystemClock.uptimeMillis())
        if (hasMonitor && frame.phase == PadPhase.DOWN) { monitorKeys.touched(); orders = orders.on(Orders.Event.Touched); overlay.show(); landedMs = frame.timeMs }
        val actions = gestures.onFrame(frame)
        if (!hasMonitor && actions.any { it == GestureAction.LeftClick || it == GestureAction.RightClick }) front?.refused()
        if (!hasMonitor || touch.monitor != targetDisplayId) return // it began on another one, or on none
        perform(touch, actions, frame.timeMs)
        main.removeCallbacks(rest)
        if (gestures.mayHold) main.postDelayed(rest, GestureRecognizer.REST_MS - (frame.timeMs - landedMs).coerceIn(0, GestureRecognizer.REST_MS))
        // Not after a scroll: it would hold up the page as it coasts.
        if (frame.phase == PadPhase.UP && page?.first != pointer.positionFor(touch.monitor)) findPageSoon()
    }

    private var landedMs = 0L
    private val rest = Runnable { (fingers as? Fingers.Down)?.takeIf { hasMonitor && it.monitor == targetDisplayId }?.let { perform(it, gestures.onRest(), SystemClock.uptimeMillis()) } }
    private var fingers: Fingers = Fingers.Up(0)

    private fun perform(touch: Fingers.Down, actions: List<GestureAction>, timeMs: Long) {
        val displayId = touch.monitor
        for (action in actions) {
            if (touch.picks || action is GestureAction.Spread) { overWindows(displayId, action, timeMs); continue }
            // Remember where the user clicked on the desktop — that's the text field to type into,
            // since it is never truly input-focused while this app is foreground.
            if (action !is GestureAction.Move) lastDesktopTouchMs = SystemClock.uptimeMillis()
            val clicks = action == GestureAction.LeftClick && !pipeline.caught
            // Somebody who clicks while speaking goes on speaking, into what is now clicked or over what is now selected. And a
            // key that waits for the last words is for where it was pressed.
            val ends = clicks || action == GestureAction.RightClick || action == GestureAction.DragEnd
            if (ends || action == GestureAction.DragStart) dictation?.split()
            val says = clicks && writesDraft && dictation?.active == true
            val listens = dictation?.listening == true
            if (clicks || action == GestureAction.RightClick || action == GestureAction.DragStart) leaveDraft()
            if (listens) when {
                ends -> holdWords(FIELD_MS)
                action == GestureAction.DragStart -> holdWords(DRAG_MS)
            }
            if (clicks) {
                // Spoken to the draft, all of it goes to the field now clicked, with the last words that are still to come.
                if (!listens && !says) manualInput()
                followFocus = false
                lastClick = pointer.positionFor(displayId)
                clickedMs = SystemClock.uptimeMillis()
                dropProof()
                syncBuffer()
                main.postDelayed({ settleFocus(); front?.fieldChanged() }, FIELD_MS)
                findPageSoon()
            }
            pipeline.dispatch(displayId, action, timeMs)
            usage.action(timeMs, action, pointer.positionFor(displayId))
            if (clicks) deliverSoon()
        }
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreateInputMethod(): InputMethod = FieldWatch(this) { app -> if (app != packageName) fieldTaken() }

    /** A mouse clicked a field, or a real keyboard went to one. It counts like a click on the trackpad, and nothing said or written is lost. */
    private fun fieldTaken() {
        val now = SystemClock.uptimeMillis()
        // Topcase's own clicks and keys, an app it just opened, or a draft being written
        if (!gear.clicks || !hasMonitor || now - maxOf(lastDesktopTouchMs, ownMs) < OWN_MS || now - openedMs < OPENS_MS) return
        dictation?.split()
        val listens = dictation?.listening == true
        val says = writesDraft && dictation?.active == true
        leaveDraft()
        if (listens) holdWords(FIELD_MS) else if (!says) manualInput()
        dropProof()
        lastClick = null; followFocus = true; stale = true
        front?.elsewhere()
        main.postDelayed({ front?.fieldChanged() }, FIELD_MS)
        deliverSoon()
    }

    private var ownMs = 0L // Topcase typed, moved the focus or gave it back, other than by a touch

    private val spread = Spread(this) { pickWindow(it) }

    private fun pickWindow(at: Point) {
        val card = spread.at(at)
        spread.close(card)
        if (card != null) openApp(card.app.id)
    }

    /** With every window in sight, the pointer is there to pick one. */
    private fun overWindows(displayId: Int, action: GestureAction, timeMs: Long) {
        usage.action(timeMs, action, pointer.positionFor(displayId))
        when (action) {
            is GestureAction.Spread -> if (!action.open) spread.close() else if (!spread.isOpen) spreadWindows()
            is GestureAction.Move, is GestureAction.DragMove -> { pipeline.dispatch(displayId, action, timeMs); spread.hover(pointer.positionFor(displayId)) }
            GestureAction.LeftClick -> {
                front?.clicked(true)
                pickWindow(pointer.positionFor(displayId))
            }
            else -> Unit
        }
    }

    private fun spreadWindows() {
        val monitor = monitor ?: return
        val wanted = spread.ask()
        looker.post {
            val found = runCatching { windows.on(monitor.id).filter { it.app !in homes } }.getOrNull()
            main.post {
                if (monitor.id != targetDisplayId || !wanted()) return@post
                if (found != null) openApps.see(found)
                val apps = AppCatalog.of(this).apps.groupBy { it.id.substringBefore('/') }
                val cards = openApps.windows.mapNotNull { w ->
                    apps[w.app]?.first()?.let { Spread.Card(it, Pane(w.left.toFloat(), w.top.toFloat(), w.right.toFloat(), w.bottom.toFloat())) }
                }
                if (cards.isEmpty()) return@post front?.noWindow() ?: Unit
                spread.open(displayManager.getDisplay(monitor.id) ?: return@post, monitor.width.toFloat(), monitor.height.toFloat(), pipeline.density, cards) { overlay.raise() }
                spread.hover(pointer.positionFor(monitor.id))
            }
        }
    }

    private val topEdge by lazy { TopEdgeGuard(this) }

    /** Takes the phone's top [height] px away from the notification shade; 0 gives it back. */
    fun guardTopEdge(height: Int, onTouch: (android.view.MotionEvent) -> Unit) = topEdge.set(height, onTouch)

    val hasMonitor: Boolean get() = targetDisplayId != INVALID

    /** Pulls down the monitor's notifications, or without a monitor the phone's, with its quick settings. */
    fun openNotifications() {
        spread.close()
        if (hasMonitor) sink.pullDown(targetDisplayId) else performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
    }

    private val windows by lazy {
        DesktopWindows(
            this,
            drag = { id, x1, y1, x2, y2, bend, ms, done -> sink.drag(id, x1, y1, x2, y2, bend, ms, done) },
            aside = { looker.post(it) },
            behind = { openApps.behind(it) },
            onStep = { place, asked, got -> usage.note(place.name.lowercase(), asked, got) },
            calm = ::whenCalm,
            onEnd = { main.post(nextOrder) },
        )
    }


    /** Once the trackpad has been left alone for a moment, or after a while if it isn't. */
    private fun whenCalm(then: () -> Unit) {
        val since = SystemClock.uptimeMillis()
        fun look() {
            val now = SystemClock.uptimeMillis()
            if ((fingers as? Fingers.Up)?.let { now - it.sinceMs >= CALM_MS } == true && !sink.busy || now - since >= CALM_WAIT_MS) then() else main.postDelayed(::look, CALM_LOOK_MS)
        }
        look()
    }

    /**
     * Brings input focus back to the monitor after Topcase had it, and runs [then] once a field there can take text
     * again, or once there clearly is none.
     */
    fun returnFocus(then: () -> Unit) {
        if (!hasMonitor || SystemClock.uptimeMillis() - openedMs < RETURN_MS) return then() // an app just opened has it
        ownMs = SystemClock.uptimeMillis()
        if (dictation?.listening == true) { // until then there is no telling where what is said goes
            if (saying !is Saying.Waits) dictation?.split()
            wait(saying.hold(ownMs + FOCUS_MS + RETURN_MS))
        }
        main.postDelayed({
            val until = SystemClock.uptimeMillis() + if (inputConnection() == null && monitorKeys.reach()) RETURN_MS else EDITOR_MS
            fun look() { ownMs = SystemClock.uptimeMillis(); if (inputConnection() != null || ownMs >= until) then() else main.postDelayed(::look, CALM_LOOK_MS) }
            look()
        }, FOCUS_MS)
    }

    private var orders = Orders()
    private var openedMs = 0L
    private var heldMs = 0L // since when the first order waits for a window to arrive
    private val answers = HashMap<Place, (Boolean) -> Unit>()
    private val nextOrder: Runnable = Runnable { carryOut() }

    /** Does what can be done now. An app takes a moment to come to the front, and a window to get where it goes. */
    private fun carryOut() {
        main.removeCallbacks(nextOrder)
        val display = monitor ?: return dropOrders()
        while (true) {
            val first = orders.todo.firstOrNull() ?: return
            val now = SystemClock.uptimeMillis()
            if (heldMs == 0L) heldMs = now
            val ready = when (first) {
                is Orders.Order.Open -> !windows.moving || now - heldMs > CALM_WAIT_MS
                is Orders.Order.Put -> !windows.moving && (orders.opened == null || now - openedMs > OPENS_MS || windows.meant(display.id, orders.opened) != null)
            }
            if (!ready) { main.postDelayed(nextOrder, OPENS_LOOK_MS); return }
            heldMs = 0L
            val app = orders.opened
            when (first) {
                is Orders.Order.Open -> {
                    val opens = launch(first.id)
                    orders = orders.on(if (opens == null) Orders.Event.Done else Orders.Event.Opened(opens))
                    if (opens == null) front?.refused()
                }
                is Orders.Order.Put -> {
                    orders = orders.on(Orders.Event.Done)
                    val there = windows.meant(display.id, app) != null && windows.place(display, first.place, first.presses)
                    answers.remove(first.place)?.invoke(there)
                }
            }
        }
    }

    private fun dropOrders() {
        orders = Orders(); heldMs = 0L
        val unanswered = answers.values.toList(); answers.clear()
        for (a in unanswered) a(false)
    }

    /** Moves the monitor's front window, or takes it to its next width there. [done] gets whether there was one. */
    fun placeWindow(place: Place, done: (Boolean) -> Unit) {
        if (!hasMonitor) return done(false)
        spread.close()
        leaveClickedField()
        if (orders.todo.isEmpty()) {
            if (windows.isOnItsWay(place)) return done(true)
            if (SystemClock.uptimeMillis() - openedMs > OPENS_MS) orders = Orders() // it never came
        }
        answers[place] = done
        orders = orders.on(Orders.Event.Press(place))
        carryOut()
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
        main.post { if (display == targetDisplayId) { openApps.see(found); front?.openAppsChanged() } }
    }

    /** Whether Topcase is on the phone's screen. Only then does it look at what is open on the monitor. */
    var onScreen = false
        set(on) {
            if (field == on) return
            field = on
            if (on) { lookSoon(); findPageSoon() } else { looker.removeCallbacks(look); main.removeCallbacks(findPage) }
        }

    private fun lookSoon() {
        looker.removeCallbacks(look)
        if (onScreen) looker.postDelayed(look, LOOK_MS)
    }

    /** Quits an app on the monitor. [done] gets whether that worked. */
    fun quitApp(id: String, done: (Boolean) -> Unit) {
        val app = ComponentName.unflattenFromString(id)?.packageName
        if (app == null || !hasMonitor) return done(false)
        leaveClickedField()
        if (windows.close(targetDisplayId, app)) { orders = orders.on(Orders.Event.Quit(app)); return done(true) } // a window button pressed next is for what is left
        // Behind other windows: bring it to the front first.
        if (launch(id) == null) return done(false)
        var tries = CLOSE_TRIES
        fun retry() {
            main.postDelayed({
                if (!hasMonitor) done(false)
                else if (windows.close(targetDisplayId, app)) { orders = orders.on(Orders.Event.Quit(app)); done(true) }
                else if (--tries > 0) retry() else done(false)
            }, CLOSE_RETRY_MS)
        }
        retry()
    }

    /** Opens an app on the monitor, or brings its window to the front there. */
    fun openApp(id: String): Boolean {
        if (!hasMonitor || ComponentName.unflattenFromString(id) == null) return false
        spread.close()
        if (orders.todo.isEmpty() && !windows.moving) return launch(id)?.also { orders = Orders(opened = it) } != null
        orders = orders.on(Orders.Event.Open(id)) // what was asked of the one before comes first, or it would be lost
        carryOut()
        return true
    }

    /** Returns the package that is opening. */
    private fun launch(id: String): String? {
        val component = ComponentName.unflattenFromString(id) ?: return null
        looker.post(look) // where the others are, before it covers them
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId).toBundle())
            openedMs = SystemClock.uptimeMillis()
            leaveClickedField()
            pipeline.settled()
            component.packageName
        } catch (e: RuntimeException) { // uninstalled, or not allowed on that display
            Log.e("TopcaseDock", "can't open an app: ${e.javaClass.simpleName}")
            null
        }
    }

    /** Opens a web page on the monitor, where there is room to read and type. Returns whether it could. */
    fun openLink(page: Intent): Boolean {
        if (!hasMonitor) return false
        return try {
            startActivity(Intent(page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId).toBundle())
            leaveClickedField()
            true
        } catch (e: RuntimeException) { // no browser, or not allowed on that display
            Log.e("TopcaseLink", "can't open a link: ${e.javaClass.simpleName}")
            false
        }
    }

    /** Windows are moving, so the last click no longer says where to type. The focus does. */
    private fun leaveClickedField() {
        lastDesktopTouchMs = SystemClock.uptimeMillis()
        manualInput()
        leaveDraft()
        draft.stay() // a click before this was for something else
        dropProof()
        lastClick = null
        followFocus = true
        stale = true
    }

    // ---- input focus and the system keyboard ----

    /** Whether a tap, scroll or drag was sent to the desktop within the last [ms]. */
    fun touchedDesktopWithin(ms: Long) = SystemClock.uptimeMillis() - lastDesktopTouchMs <= ms

    /** Whether a window on the monitor gets the keys. */
    fun monitorFocused(): Boolean = hasMonitor && windowsOnAllDisplays.get(targetDisplayId).orEmpty().any { it.isFocused }

    /** Whether system UI on the phone itself (e.g. the notification shade) has input focus. */
    fun phoneSystemUiFocused(): Boolean =
        windowsOnAllDisplays.get(Display.DEFAULT_DISPLAY).orEmpty()
            .any { it.type == AccessibilityWindowInfo.TYPE_SYSTEM && it.isFocused }

    /**
     * Keep the system keyboard (Gboard) off every display, unless what lies beside the phone needs it, or hand control
     * back to Android, which then re-shows it if a focused field still wants it. Android resets this if the service stops.
     */
    fun setSystemKeyboardHidden(hidden: Boolean) {
        hidesSystemKeyboard = hidden
        applySystemKeyboard(lookAtDevices())
    }

    private var hidesSystemKeyboard = false

    private fun applySystemKeyboard(beside: Gear) {
        val mode = if (hidesSystemKeyboard && beside.hidesSystemKeyboard) SHOW_MODE_HIDDEN else SHOW_MODE_AUTO
        if (softKeyboardController.showMode != mode) softKeyboardController.setShowMode(mode)
    }

    // ---- keyboard (accessibility edits on the focused desktop field) ----
    //
    // The Topcase keys are Buttons, which never take input focus, so the desktop field stays
    // focused while you type. Each keystroke edits that focused field's text via accessibility —
    // insert at the caret, delete, submit, and the standard clipboard actions.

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
        // Right after a write the field may still say what it said before. Later on, a real keyboard may have typed in it.
        if (!stale && SystemClock.uptimeMillis() - wroteMs < WRITE_MS) return
        stale = false
        n.refresh()
        val text = if (n.isPassword) edit.text else currentText(n) // passwords read back as dots
        val a = n.textSelectionStart
        val b = n.textSelectionEnd
        if (text == edit.text && (a !in 0..text.length || b !in 0..text.length)) return
        edit = if (a in 0..text.length && b in 0..text.length) TextEdit(text, a, b) else TextEdit(text)
    }

    private var wroteMs = 0L

    private fun write(n: AccessibilityNodeInfo, next: TextEdit): Boolean {
        edit = next
        wroteMs = SystemClock.uptimeMillis()
        return setText(n, next.text, next.start)
    }

    /**
     * Pick up edits made outside Topcase (by the app itself, say) so the next write doesn't erase them.
     * Passwords read back as dots, so those keep the local copy.
     */
    fun resyncIfChanged() {
        val n = targetField() ?: return
        if (n.isPassword) return
        val text = currentText(n)
        if (text == edit.text) return
        edit = TextEdit(text, if (n.isFocused && n.textSelectionEnd in 0..text.length) n.textSelectionEnd else text.length)
    }

    // ---- what is said ----

    private var saying: Saying = Saying.Ready

    private val releaseWords = Runnable {
        val was = saying as? Saying.Waits ?: return@Runnable
        saying = Saying.Ready
        was.heard.forEach { dictate(it.words, it.final) }
    }

    private fun wait(w: Saying.Waits) {
        saying = w
        main.removeCallbacks(releaseWords)
        main.postDelayed(releaseWords, w.untilMs - SystemClock.uptimeMillis() + 1) // after the field has been settled on
    }

    /** What is said just after a click waits this long, until the field clicked is there to take it. */
    private fun holdWords(ms: Long) = wait(Saying.Waits(SystemClock.uptimeMillis() + ms, (saying as? Saying.Waits)?.heard.orEmpty()))

    /** Writes what has been said by now, ahead of what comes next. */
    fun settleWords() {
        main.removeCallbacks(releaseWords)
        releaseWords.run()
    }

    private fun endUtterance() { saying = Saying.Ready; draft.endUtterance() }

    /** Write the recognizer's current guess for this utterance, replacing its previous guess. */
    fun dictate(words: String, final: Boolean) {
        (saying as? Saying.Waits)?.let { saying = it.hear(words, final); return }
        if (words.isNotBlank()) { dropProof(); say(words, final) }
        if (final && saying !is Saying.Waits) endUtterance()
    }

    private fun say(words: String, final: Boolean) {
        val n = targetField()
        when (val at = saying) {
            Saying.InDraft -> { draft.say(words, final); front?.draftChanged() }
            is Saying.Typed -> typeOn(at, n, words, final)
            is Saying.Written -> if (n != null) rewrite(at.span, n, words) else if (final) goOn(at.span.words, words) // else a later guess may find it again
            else -> when {
                writesDraft -> { saying = Saying.InDraft; say(words, final) }
                typeFirst(n, words) -> Unit
                n != null -> writeFirst(n, words)
                final -> commitText("$words ") // e.g. a terminal, which has no text to revise
            }
        }
    }

    private fun writeFirst(n: AccessibilityNodeInfo, words: String) {
        refreshIfStale(n)
        resyncIfChanged()
        if (edit.start != edit.end) edit = edit.insert("") // speech replaces a selection
        val s = DictationSpan(edit.text, edit.start)
        saying = Saying.Written(s)
        rewrite(s, n, words)
    }

    private fun rewrite(s: DictationSpan, n: AccessibilityNodeInfo, words: String) {
        val out = s.render(words)
        if (!n.isPassword) n.refresh()
        if (s.isLeft(currentText(n))) goOn(s.words, words)
        else { s.wrote(words, out.text); write(n, TextEdit(out.text, out.caret)) }
    }

    /**
     * A real keyboard typed or sent meanwhile, which Topcase isn't told. What was [written] is the person's now, so only
     * what they [said] since goes in, where the caret is once they pause.
     */
    private fun goOn(written: String, said: String) {
        val more = Utterance().run { rest(written); split(); rest(said) }
        manualInput()
        if (more.isBlank()) return
        if (saying !is Saying.Waits) holdWords(TYPING_MS)
        dictate(more, true) // what comes after it is told by itself
    }

    /** The first words, at the caret. Returns false where that isn't possible. */
    private fun typeFirst(n: AccessibilityNodeInfo?, words: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || inputType() == InputType.TYPE_NULL || !canTypeDirectly(n)) return false
        val ic = inputConnection() ?: return false
        val around = ic.getSurroundingText(1, 1, 0) ?: return false
        val said = words.trim()
        val text = DictationSpan.lead(around.text.take(around.selectionStart), said) + said + DictationSpan.trail(said, around.text.drop(around.selectionEnd))
        n?.refresh()
        saying = Saying.Typed(text, n?.takeUnless { it.isPassword }?.let(::currentText))
        ic.commitText(text, 1, null)
        stale = true
        return true
    }

    /**
     * Only the end of the last guess that changed is taken back, so mentions and formatting in the rest of the field stay.
     * With the field out of reach, as under the notifications, a later guess makes up for this one, and the last one waits.
     */
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private fun typeOn(at: Saying.Typed, n: AccessibilityNodeInfo?, words: String, final: Boolean) {
        val said = words.trim()
        val ic = inputConnection()
        val around = ic?.getSurroundingText(maxOf(at.text.length, 1), 1, 0) ?: return if (final) goOn(at.text, said) else Unit
        if (around.text.take(around.selectionStart).toString().replace('\u00A0', ' ') != at.text) { // a web page keeps some spaces as hard ones
            n?.refresh()
            if (!at.seen && n != null && direct[n.packageName?.toString()] != true && at.was != null && currentText(n) == at.was) { // nothing ever arrived
                if (!inWebPage(n)) direct[n.packageName?.toString()] = false
                return writeFirst(n, words)
            }
            return goOn(at.text, said)
        }
        val text = at.text.takeWhile(Char::isWhitespace) + said + at.text.takeLastWhile(Char::isWhitespace)
        val next = Revision.of(at.text, text)
        if (next.delete > 0) ic.deleteSurroundingText(next.delete, 0)
        if (next.insert.isNotEmpty()) ic.commitText(next.insert, 1, null)
        saying = Saying.Typed(text, at.was, seen = true)
        stale = true
    }

    // ---- the draft ----

    /** Whether letters and words go to the draft, starting it if need be. */
    val writesDraft: Boolean
        get() = draft.inUse || draft.onItsWay || (inputConnection() == null && targetField() == null)

    /** The person touched it. */
    fun takeDraft() {
        draft.stay()
        useDraft()
    }

    /** Something is about to be typed into it. */
    fun useDraft() {
        manualInput()
        draft.use()
        front?.draftChanged()
    }

    private fun leaveDraft() {
        if (!draft.inUse) return
        draft.leave()
        front?.draftChanged()
    }

    /** The person edited it on the phone. */
    fun changeDraft(next: TextEdit) {
        if (next.text != draft.text || next.start != draft.edit.start || next.end != draft.edit.end) manualInput() // a caret moved by hand, too
        draft.change(next)
        front?.draftChanged()
    }

    /** The draft, for a search that opens. It stays the draft until it has served there. */
    fun carryDraft(): String {
        if (draft.onItsWay) return "" // it is on its way to a field
        settleWords()
        return draft.text
    }

    /** It found something, so it doesn't go to a field too. If it may have been more than a search, it can still be had as a clip. */
    fun useUpDraft() {
        if (draft.text.trim().any(Char::isWhitespace)) clips.add(draft.text)
        clearDraft()
    }

    fun clearDraft() {
        draft.clear()
        front?.draftChanged()
    }

    private fun deliverSoon() {
        main.removeCallbacks(delivery)
        if (watching) draft.stay() // with the clipboard open, the click is for a clip, and the draft out of sight
        else if (draft.send()) main.postDelayed(delivery, DELIVERY_RETRY_MS)
    }

    /**
     * After a click, put the draft into the field it focused: the one clicked, or one the click opened (a search
     * icon, say). That takes a moment, so retry for a while. If no field turns up, the draft stays.
     */
    private fun tryDeliver() {
        if (!draft.onItsWay) return
        if (dictation?.active == true && dictation?.listening != true) { main.postDelayed(delivery, DELIVERY_RETRY_MS); return }
        val last = draft.look()
        val n = targetField() ?: focusedNode()?.takeIf { it.isEditable }?.also { followFocus = true }
        val ready = if (n != null) n.isFocused || last else inputConnection() != null
        if (!ready) {
            if (!last) main.postDelayed(delivery, DELIVERY_RETRY_MS)
            return
        }
        // Insert at the caret the click placed; an unfocused field has none, so that appends.
        if (n != null) { if (n.isFocused) stale = true else syncBuffer() }
        manualInput()
        if (deliver(n)) clearDraft() else draft.stay()
    }

    private fun deliver(n: AccessibilityNodeInfo?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canTypeDirectly(n)) {
            val around = inputConnection()?.getSurroundingText(1, 1, 0)
            val text = around?.text ?: ""
            if (pasteLines(draft.text)) return true
            typeDirectly(n, draft.between(text.take(around?.selectionStart ?: 0), text.drop(around?.selectionEnd ?: 0)))
            return true
        }
        if (n == null) return false
        refreshIfStale(n)
        return write(n, edit.insert(draft.between(edit.text.take(edit.start), edit.text.drop(edit.end))))
    }

    /** What was said stays as it is, and what was heard but not written yet, or is said from here on, comes after what is done now. */
    private fun manualInput() {
        ownMs = SystemClock.uptimeMillis()
        val waits = saying is Saying.Waits // then nothing has been written since the last time
        if (dictation?.listening == true) { if (!waits) dictation?.split() } else { dictation?.cancel(); if (!waits) return endUtterance() }
        draft.endUtterance()
        wait(saying.hold(SystemClock.uptimeMillis() + TYPING_MS))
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
        // A page may change what is typed, which proves nothing, and the mark would be on every page of that browser.
        val check = app != null && app !in direct && !n.isPassword && !inWebPage(n)
        if (check && unproven.isEmpty()) {
            stale = true
            refreshIfStale(n)
            val before = edit
            val mine = ++proof
            main.postDelayed({
                if (mine != proof) return@postDelayed
                val typed = unproven.toString()
                unproven.clear()
                if (typed.isEmpty() || !n.refresh()) return@postDelayed
                val arrived = currentText(n) != before.text
                direct[app] = arrived
                if (!arrived) write(n, before.insert(typed))
            }, PROVE_MS)
        }
        if (check) unproven.append(insert)
        commitText(insert)
    }

    /** Whether the field says that Enter does something of its own in it, such as go or search. */
    private val hasAction: Boolean get() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val options = inputMethod?.currentInputEditorInfo?.imeOptions ?: return true
        val action = options and EditorInfo.IME_MASK_ACTION
        return options and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
    }

    private fun inputType(): Int =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || inputConnection() == null) 0
        else inputMethod?.currentInputEditorInfo?.inputType ?: 0

    /** Whether this is for sentences: the draft, a message or a note, not a password, an address or a terminal. */
    val inProse: Boolean get() = writesDraft || inputType().let {
        it and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && it and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES != 0
    }

    /** Whether the field wants the next letter to be a capital. */
    fun wantsCapital(): Boolean {
        if (writesDraft) return TextUtils.getCapsMode(draft.text, draft.edit.start, InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val type = inputType()
        if (type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT || type and CAPS == 0) return false
        return (inputConnection()?.getCursorCapsMode(type) ?: 0) != 0
    }

    /** Turns a word and a space into the end of a sentence. Returns false if that doesn't fit here. */
    fun endSentence(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || writesDraft || !inProse) return false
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

    // ---- where a key goes ----

    /** What [key] does now. [KeyAct.DRAFT] is for the screen that shows the draft; the rest is [act]'s. */
    fun actFor(key: Key): KeyAct = KeyRoute.of(key, keysGoTo(), draftWaits = !draft.isEmpty)

    private fun keysGoTo() = when {
        draft.inUse -> KeysGoTo.DRAFT
        draft.onItsWay -> KeysGoTo.NOTHING // so letters typed before the draft has landed go along with it
        inputConnection() != null -> if (inputType() == InputType.TYPE_NULL) KeysGoTo.TERMINAL else KeysGoTo.FIELD
        targetField() != null -> KeysGoTo.FIELD
        else -> KeysGoTo.NOTHING
    }

    /** Returns false if it didn't work: a field should have taken the text, or nothing is selected to copy. */
    fun act(act: KeyAct, key: Key): Boolean {
        val open = spread.isOpen
        spread.close()
        if (open && key is Key.Press && key.code == KeyEvent.KEYCODE_ESCAPE) return true
        when (act) {
            KeyAct.FIELD -> return toField(key)
            KeyAct.LEAVE_DRAFT -> { manualInput(); leaveDraft() }
            KeyAct.COPY -> return copySelection()
            KeyAct.DRAFT, KeyAct.NOTHING -> Unit
            else -> {
                manualInput()
                dropProof()
                if (act == KeyAct.NEXT || act == KeyAct.PREVIOUS) leaveDraft()
                monitorKeys.press(act, repeat = key is Key.Press && key.repeat)
                if (act == KeyAct.PRESS) deliverSoon() // it may have opened a field, like a click
            }
        }
        return true
    }

    private val early = ArrayList<Key>() // typed right after a click into a page that isn't ready for them

    /** Written the old way, a page would lose its mentions and the caret, so there the first keys wait until it can take them. */
    private fun isEarly(key: Key): Boolean {
        if (early.isEmpty()) {
            if (SystemClock.uptimeMillis() - clickedMs > PAGE_READY_MS) return false
            val n = targetField() ?: return false
            if (canTypeDirectly(n) || !inWebPage(n)) return false
            fun look() {
                if (SystemClock.uptimeMillis() - clickedMs <= PAGE_READY_MS && !canTypeDirectly(targetField())) { main.postDelayed(::look, CALM_LOOK_MS); return }
                val keys = early.toList(); early.clear()
                keys.forEach(::put)
            }
            main.postDelayed(::look, CALM_LOOK_MS)
        }
        early += key
        return true
    }

    private fun toField(key: Key): Boolean = isEarly(key) || put(key)

    private fun put(key: Key): Boolean {
        when (key) {
            is Key.Text -> return typeText(key.text)
            is Key.Caret -> pressKey(if (key.right) AndroidKey.DPAD_RIGHT else AndroidKey.DPAD_LEFT, emptySet(), key)
            is Key.Shortcut -> pressChar(key)
            is Key.Press ->
                if (key.modifiers.isEmpty() && key.code == AndroidKey.DEL) backspace()
                else if (key.modifiers.isEmpty() && key.code == AndroidKey.ENTER) enter()
                else pressKey(key.code, key.modifiers, key)
        }
        return true
    }

    /** What keys without a field act on: what is under the pointer, or with that out of sight, the window in use. */
    private fun aim(displayId: Int): Point {
        val window = if (overlay.isResting) windowsOnAllDisplays.get(displayId).orEmpty().inUse() else null
        val r = Rect().also { window?.getBoundsInScreen(it) }
        return if (r.isEmpty) pointer.positionFor(displayId) else Point(r.exactCenterX(), r.exactCenterY())
    }

    private val monitorKeys by lazy {
        MonitorKeys(
            this, sink = { sink },
            desk = {
                monitor?.let {
                    MonitorKeys.Desk(it.id, it.height.toFloat(), pipeline.density, aim(it.id))
                }
            },
            front = { id -> WindowPicker.front(windows.on(id))?.window },
            onTouch = { lastDesktopTouchMs = SystemClock.uptimeMillis() },
            onFocus = { followFocus = true; stale = true; ownMs = SystemClock.uptimeMillis() },
        )
    }

    /** Typed into Termux, each line of [text] would run as it arrives. Pasted, they wait for Enter. */
    private fun pasteLines(text: CharSequence): Boolean {
        if ('\n' !in text || !inTermux) return false
        copy(text.toString())
        pressChar(Key.Shortcut('v', setOf(Modifier.CTRL)))
        return true
    }

    private val inTermux get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && inputConnection() != null &&
        inputType() == InputType.TYPE_NULL && inputMethod?.currentInputEditorInfo?.packageName == TERMUX

    /** Insert [insert] at the caret and push the buffer to the clicked desktop field. */
    private fun typeText(insert: CharSequence): Boolean {
        manualInput()
        if (pasteLines(insert)) return true
        val n = targetField()
        if (canTypeDirectly(n)) { typeDirectly(n, insert); return true }
        if (n == null) return false
        refreshIfStale(n)
        return write(n, edit.insert(insert))
    }

    /** Delete the selection, or the char before the caret. */
    private fun backspace(): Boolean {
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
        ownMs = now
        return true
    }

    /**
     * Press a key in the field. One that isn't focused yet is focused first. If it still can't take [key], the key
     * does what it does without a field.
     */
    private fun pressKey(keyCode: Int, modifiers: Set<Modifier>, key: Key) {
        manualInput()
        dropProof()
        if (sendKey(keyCode, modifiers)) return
        targetField()?.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        main.postDelayed({
            if (sendKey(keyCode, modifiers)) return@postDelayed
            val edit = (key as? Key.Shortcut)?.edit
            if (edit != null && targetField() != null) editAction(edit)
            else {
                val instead = KeyRoute.of(key, KeysGoTo.NOTHING, draftWaits = false)
                if (instead == KeyAct.NOTHING && key is Key.Shortcut || !act(instead, key)) front?.refused()
            }
        }, IME_ENTER_RETRY_MS)
    }

    /** Copies what is selected outside a field. Returns false if nothing is. */
    private fun copySelection(): Boolean {
        val n = selection() ?: return false
        rememberSelection(n)
        return n.performAction(AccessibilityNodeInfo.ACTION_COPY)
    }

    private fun hasSelection(n: AccessibilityNodeInfo?): Boolean {
        n?.refresh()
        return n != null && n.textSelectionStart >= 0 && n.textSelectionStart != n.textSelectionEnd
    }

    /** Press the key that types the character, e.g. for CTRL+C. */
    private fun pressChar(asked: Key.Shortcut) {
        val terminal = inputConnection() != null && inputType() == InputType.TYPE_NULL
        val key = if (inTermux) asked.inTermux else asked
        // The field clicked last still has the keys, but the selection may since be somewhere else.
        if (!terminal && key.edit == Edit.COPY && !hasSelection(targetField()) && copySelection()) return
        if (key.modifiers == setOf(Modifier.CTRL) && key.char.lowercaseChar() in "cx") targetField()?.let(::rememberSelection)
        val press = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(charArrayOf(key.char))
            ?.firstOrNull { it.action == KeyEvent.ACTION_DOWN && !KeyEvent.isModifierKey(it.keyCode) } ?: return
        pressKey(press.keyCode, if (press.isShiftPressed) key.modifiers + Modifier.SHIFT else key.modifiers, key)
    }

    /**
     * Enter submits the field (send / go / search), like pressing Enter on a real keyboard. [EnterKey] says when it does not.
     *
     * The editor action only fires on an input-focused field with a bound IME, and the desktop field
     * is neither while this app is foreground. So, outside web pages, we try in order:
     *   1. the editor action directly (works if the field already has an active IME connection);
     *   2. request input focus (in desktop mode each display keeps its own focus, so this doesn't
     *      disturb the phone), wait for the IME to bind, then retry the editor action;
     *   3. click the app's own send/submit button — the fallback for fields with no editor action.
     */
    private fun enter(): Boolean {
        manualInput()
        dropProof()
        val n = targetField() ?: return sendKey(AndroidKey.ENTER, emptySet())
        n.refresh()
        val text = currentText(n)
        if (EnterKey.of(text, n.textSelectionEnd.takeIf { it >= 0 } ?: text.length, inWebPage(n)) == EnterKey.KEY) {
            pressKey(AndroidKey.ENTER, emptySet(), Key.Press(AndroidKey.ENTER))
            return true
        }
        // 1) A send/submit button on the field's own row (chat, search) — the most reliable submit,
        //    and it needs no input focus.
        if (clickSubmitNear(n)) { syncBuffer(); return true }
        // With nothing to submit it starts a line, at once, or the next letter would come before it.
        if (!hasAction && canTypeDirectly(n) && sendKey(AndroidKey.ENTER, emptySet())) return true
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

    private fun inWebPage(n: AccessibilityNodeInfo) =
        generateSequence(n.parent) { it.parent }.take(MAX_NODES).any { it.className == "android.webkit.WebView" }

    /** Click a send/submit button sitting on the same row as [field] (a chat composer / search bar). */
    private fun clickSubmitNear(field: AccessibilityNodeInfo): Boolean {
        val fieldRect = Rect().also { field.getBoundsInScreen(it) }
        // In its own window only: the app beside it may have a "Send" on the same row.
        val window = windowsOnAllDisplays.get(targetDisplayId).orEmpty().firstOrNull { it.id == field.windowId }
        return window?.root?.let { findSubmitNear(it, fieldRect) }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /** A visible, clickable Send/Search/Go control that overlaps [fieldRect]'s row and sits right of it. */
    private fun findSubmitNear(node: AccessibilityNodeInfo, fieldRect: Rect): AccessibilityNodeInfo? {
        if (node.isClickable && node.isEnabled && node.isVisibleToUser) {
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

    /** For a field that takes no keys, the same by way of Android. */
    private fun editAction(which: Edit) {
        manualInput()
        dropProof()
        val n = targetField()
        when (which) {
            Edit.COPY, Edit.CUT -> n?.let {
                rememberSelection(it)
                it.performAction(if (which == Edit.CUT) AccessibilityNodeInfo.ACTION_CUT else AccessibilityNodeInfo.ACTION_COPY)
            }
            Edit.PASTE -> if (n?.performAction(AccessibilityNodeInfo.ACTION_PASTE) != true) copied()?.let(::typeText)
            Edit.SELECT_ALL -> n?.performAction(
                AccessibilityNodeInfo.ACTION_SET_SELECTION,
                Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, n.text?.length ?: 0)
                },
            )
        }
        stale = true // paste/cut change the field's text
    }

    /** Add the selected text to [clips]. Password fields are skipped. */
    private fun rememberSelection(n: AccessibilityNodeInfo) {
        n.refresh()
        if (n.isPassword) return
        val text = currentText(n)
        val from = minOf(n.textSelectionStart, n.textSelectionEnd)
        val to = maxOf(n.textSelectionStart, n.textSelectionEnd)
        if (from in 0 until to && to <= text.length) clips.add(text.substring(from, to))
    }

    /** Text selected on the monitor outside a field. */
    private fun selection(): AccessibilityNodeInfo? {
        var left = MAX_NODES
        fun find(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (left-- <= 0) return null
            if (n.textSelectionStart >= 0 && n.textSelectionStart != n.textSelectionEnd) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let(::find)?.let { return it }
            return null
        }
        return windowsOnAllDisplays.get(targetDisplayId).orEmpty().firstNotNullOfOrNull { w -> w.root?.let(::find) }
    }

    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }

    /** Copy [text] on the phone, so the monitor can paste it too. */
    fun copy(text: String) {
        clips.add(text)
        clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
    }

    /** While the clipboard is open, text copied in other ways than with Topcase's keys joins it too. */
    fun watchClips(onChanged: (() -> Unit)?) {
        watching = onChanged != null
        clips.onChanged = onChanged ?: {}
        clipboard.removePrimaryClipChangedListener(takeClip)
        if (onChanged != null) { clipboard.addPrimaryClipChangedListener(takeClip); takeCopied() }
    }

    private var watching = false
    private var taken: Pair<String, Long>? = null
    private val takeClip = ClipboardManager.OnPrimaryClipChangedListener(::takeCopied)

    /** What the phone's clipboard holds, if Android lets Topcase see it now: it has to have input focus. Once, so it can be removed. */
    fun takeCopied() {
        if (!watching) return
        val about = clipboard.primaryClipDescription ?: return
        if (about.extras?.getBoolean(SENSITIVE) == true) return
        val text = clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: return
        val copy = text to about.timestamp // the same words copied again are the latest again
        if (text == deleted?.first && about.timestamp <= deleted!!.second) return
        if (copy != taken) { taken = copy; clips.add(text) }
    }

    private var deleted: Pair<String, Long>? = null

    /** Android may hold it still, and it shouldn't come back from there. */
    fun delete(clip: String) { deleted = clip to System.currentTimeMillis(); clips.remove(clip) }

    /** The last text copied. Android tells only while Topcase has input focus; otherwise, the last through Topcase. */
    fun copied(): String? =
        clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.takeIf { it.isNotEmpty() } ?: clips.items.firstOrNull()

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
        val around = Rect()
        for (i in 0 until all.size()) {
            if (all.keyAt(i) != displayId) continue
            for (w in all.valueAt(i)) {
                val hit = w.root?.let { editableAtPoint(it, p.x.toInt(), p.y.toInt()) }
                if (hit != null) return hit
                w.getBoundsInScreen(around)
                val app = w.root?.packageName
                // What lies behind an app's window wasn't clicked.
                if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION && app != "com.android.systemui" && app != packageName && around.contains(p.x.toInt(), p.y.toInt())) return null
            }
        }
        return null
    }

    /** Once the field clicked has the focus, the focus leads: the page may scroll, and another field be where the click was. */
    private fun settleFocus() {
        val p = lastClick ?: return
        val n = focusedNode()?.takeIf { it.isEditable } ?: return
        val r = Rect().also(n::getBoundsInScreen)
        if (r.contains(p.x.toInt(), p.y.toInt())) followFocus = true
    }

    /** Whatever has input focus on the monitor, editable or not. */
    private fun focusedNode(): AccessibilityNodeInfo? =
        windowsOnAllDisplays.get(targetDisplayId).orEmpty().focusInUse()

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
        val was = monitor
        val monitor = findMonitor()
        this.monitor = monitor
        if (was != null && was.id != monitor?.id) { // nothing of the last one holds for the next
            sink.reset()
            pipeline.settled()
            windows.forget()
            dropOrders()
            spread.remove()
            lastClick = null
            openApps.clear()
            front?.openAppsChanged()
        }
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

    // ---- what lies beside the phone ----

    private var gear = Gear.NONE
    private val inputs by lazy { getSystemService(InputManager::class.java) }
    private val lookAtGear = Runnable { seeGear() }
    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) = gearSoon()
        override fun onInputDeviceRemoved(id: Int) = gearSoon()
        override fun onInputDeviceChanged(id: Int) = gearSoon() // Android may learn that it has letters only as one is typed
    }

    /** A receiver comes as several devices, one after the other. */
    private fun gearSoon() {
        applySystemKeyboard(lookAtDevices()) // at once: a keyboard that dozed off comes back with a key already pressed
        main.removeCallbacks(lookAtGear)
        main.postDelayed(lookAtGear, GEAR_MS)
    }

    private fun seeGear() {
        val now = lookAtDevices()
        if (now == gear) return
        gear = now
        overlay.stays = now.pointerStays
        notifyState()
    }

    private fun lookAtDevices() = Gear.of(inputs.inputDeviceIds.toList().mapNotNull(inputs::getInputDevice).map {
        Gear.Device(
            external = it.isExternal,
            letters = it.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC,
            points = it.supportsSource(InputDevice.SOURCE_MOUSE) || it.supportsSource(InputDevice.SOURCE_MOUSE_RELATIVE),
        )
    })

    private fun currentState() = State(monitor, gear)

    private fun notifyState() {
        val s = currentState()
        main.post { front?.state(s) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) { lookSoon(); findPageSoon() }
    }
    override fun onInterrupt() {}

    companion object {
        private const val SENSITIVE = "android.content.extra.IS_SENSITIVE" // has a name from Android 13 on
        private const val INVALID = -1
        private const val SWIPE_DP = 36 // less than half of what a thumb-length stroke is
        private const val IME_ENTER_RETRY_MS = 180L
        const val PAGE_READY_MS = 600L
        const val FOCUS_MS = 120L // until Android has settled who has it
        const val EDITOR_MS = 300L
        const val RETURN_MS = 700L // with the touch that it takes
        const val CALM_MS = 250L // a tap sent to the monitor is over by then
        const val CALM_WAIT_MS = 3000L
        const val CALM_LOOK_MS = 60L
        const val HEAR_MS = 1700L // a little longer than Dictation waits
        private const val DELIVERY_RETRY_MS = 250L
        private const val MAX_NODES = 3000
        private const val CONNECT_MS = 250L
        private const val DRAG_MS = 10_000L // or until it ends
        private const val FIELD_MS = 400L
        private const val OWN_MS = 1000L // longer than a click takes to bring the keys to a field
        private const val GEAR_MS = 1000L
        private const val WRITE_MS = 1000L // longer than a field takes to show what was written
        private const val TYPING_MS = 700L // longer than between two keys, so that no word lands inside another
        private const val LOOK_MS = 200L
        private const val OPENS_MS = 3000L
        private const val OPENS_LOOK_MS = 100L
        private const val TERMUX = "com.termux"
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
