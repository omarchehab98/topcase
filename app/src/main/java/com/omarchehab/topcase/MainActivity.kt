package com.omarchehab.topcase

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Insets
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
import android.window.OnBackInvokedDispatcher
import com.omarchehab.topcase.Look.APP_BG
import com.omarchehab.topcase.Look.ENGAGED
import com.omarchehab.topcase.Look.KEY_BG
import com.omarchehab.topcase.Look.MUTED
import com.omarchehab.topcase.Look.PANEL_BG
import com.omarchehab.topcase.Look.RECORDING
import com.omarchehab.topcase.Look.SPECIAL_BG
import com.omarchehab.topcase.Look.TEXT
import com.omarchehab.topcase.Look.WARN
import com.omarchehab.topcase.core.AndroidKey
import com.omarchehab.topcase.core.Edit
import com.omarchehab.topcase.core.Find
import com.omarchehab.topcase.core.Key
import com.omarchehab.topcase.core.KeyAct
import com.omarchehab.topcase.core.PadFrame
import com.omarchehab.topcase.core.PadPhase
import com.omarchehab.topcase.core.Focus
import com.omarchehab.topcase.core.Focus.Event.Done
import com.omarchehab.topcase.core.Focus.Event.Gone
import com.omarchehab.topcase.core.Focus.Event.Needed
import com.omarchehab.topcase.core.Focus.Event.Taken
import com.omarchehab.topcase.core.Focus.Need
import com.omarchehab.topcase.core.Gear
import com.omarchehab.topcase.core.Panel
import com.omarchehab.topcase.core.Place
import com.omarchehab.topcase.core.LongPressSymbols
import com.omarchehab.topcase.core.Modifier
import com.omarchehab.topcase.core.RealKey
import com.omarchehab.topcase.core.Screen
import com.omarchehab.topcase.core.ShiftState
import com.omarchehab.topcase.core.TextEdit
import com.omarchehab.topcase.core.WordOdds
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.hypot

/**
 * The whole phone screen. Touches on the trackpad drive [TopcaseService] (pointer + gestures on the
 * monitor).
 *
 * Keyboard: on-screen keys (Buttons, which never take input focus, so the desktop field you clicked
 * stays selected) that edit that focused field's text via the accessibility service.
 */
class MainActivity : Activity() {

    private lateinit var trackpad: TrackpadView
    private lateinit var plate: Plate
    private lateinit var places: View
    private lateinit var statusText: TextView
    private lateinit var statusDot: StatusDot // only while recording
    private lateinit var statusIcon: ImageView
    private var state: TopcaseService.State? = null
    private lateinit var menu: Menu
    private lateinit var consent: Consent
    private lateinit var menuScroll: ScrollView
    private lateinit var menuCard: LinearLayout
    private lateinit var again: View
    private val headers = mutableMapOf<Panel, Header>()
    private lateinit var keysArea: KeySurface
    private val listening get() = dictation.listening
    private val draftInUse get() = service?.draft?.inUse == true
    private lateinit var clipList: ClipList
    /** The list that is open. */
    private val finder get() = screen.open?.let { open -> finders().first { it.kind == open } }
    /** The one open, while there is trackpad below it. */
    private val strip get() = finder?.takeIf { it.compact }
    private val typedIn get() = finder?.takeIf { it.kind == screen.into }
    private var toFinder = false // where the special key held now goes
    private val split get() = Look.onSide(resources.configuration) // the keys are in two halves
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
    private var topInset = 0
    private var edgeTouch = false
    private var edgeMoved = false
    private var edgeX = 0f
    private var edgeY = 0f
    private val shift = ShiftState()
    private var word: String? = null     // so far, empty for a new one, null if unknown. Memory only
    @Volatile private var wordOdds: WordOdds? = null
    private var spacedMs = 0L            // when space was last typed right after a letter
    private var repeats = 0              // of the key being held
    private var symbol = false          // one was typed, so a space leads back to the letters
    private var page = LETTERS // LETTERS, SYMBOLS, or MORE_SYMBOLS
    private var shiftKey: KeyButton? = null
    private val armed = mutableSetOf<Modifier>() // CTRL / ALT waiting for the next key
    private var heldModifiers = emptySet<Modifier>()
    private val modifierKeys = mutableMapOf<Modifier, KeyButton>()

    /** None until the person has agreed to what it does, even if it was turned on in Android's settings already. */
    private val service get() = TopcaseService.instance?.takeIf { prefs.getBoolean(PREF_AGREED, false) }
    private val usage by lazy { UsageRecorder.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Look.follow(resources.configuration)
        shape.setTo(resources.configuration)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        dictation = Dictation(
            this,
            onWords = { words, final -> typedIn?.dictate(words, final) ?: service?.dictate(words, final) },
            onKey = ::type,
            onListening = { on ->
                refreshDictation()
                refreshDraft()
                if (!on) autoShift()
            },
            onProblem = { tell(R.drawable.ic_mic, it) },
        )
        setContentView(buildUi())
        root.onPadInView = ::shareEdges
        shareEdges()
        takeBack()
        thread { wordOdds = WordOdds(assets.open("words.txt").bufferedReader().readLines()) }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        handler.removeCallbacks(pollRunnable)
        pollForService()
        service?.onScreen = true
        dockPanel.refresh() // apps may have come or gone
    }

    override fun onDestroy() {
        dockPanel.release()
        service?.watchClips(null)
        super.onDestroy()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        service?.onScreen = false
        dictation.cancel()
        disarm()
        endTold.run(); endOffer.run() // or they would still be there on return
        focus(Needed(Need.ONCE)) // on return, the keys are still for the monitor
        applyKeyboardPolicy()
        closeMenu(); dockPanel.menu.close()
        fan.stop()
        morph.finish()
        endAgain.run()
        guardTop()
        usage.flushNow()
        wire(null)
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
        // Only a window that can have input focus gets a "back".
        focus(if (root.padInView) Done(Need.BACK) else Needed(Need.BACK))
        guardTop()
    }

    private fun guardTop() {
        service?.guardTopEdge(if (resumed && root.padInView) topInset else 0) { e ->
            val at = IntArray(2); root.getLocationOnScreen(at)
            e.setLocation(e.rawX - at[0], e.rawY - at[1])
            // Two windows can't share one touch, so a finger here while another is down doesn't count.
            if (e.actionMasked == MotionEvent.ACTION_DOWN) edgeTouch = !root.touched
            if (!edgeTouch) return@guardTopEdge
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { edgeX = e.x; edgeY = e.y; edgeMoved = false }
            else if (hypot(e.x - edgeX, e.y - edgeY) > dp(TAP_DP)) edgeMoved = true
            // A tap up there is meant for what Android shows there, not for the monitor.
            if (e.actionMasked == MotionEvent.ACTION_UP && !edgeMoved) e.action = MotionEvent.ACTION_CANCEL
            root.dispatchTouchEvent(e)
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
        if (hasFocus) { service?.takeCopied(); focus(Done(Need.ONCE)) }
        // A recent desktop touch tells this apart from losing focus to the notification shade.
        if (!hasFocus && resumed && service?.touchedDesktopWithin(FOCUS_MOVE_MS) == true) focus(Taken)
        // So does the monitor having it: a mouse clicked there. Android says so a moment later.
        else if (!hasFocus) handler.postDelayed({ if (resumed && !hasWindowFocus() && service?.monitorFocused() == true) focus(Taken) }, SETTLE_MS)
    }

    private var focus = Focus()

    private fun focus(event: Focus.Event) {
        val was = focus.yields
        focus = focus.on(event)
        if (focus.yields == was) return
        val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (was) window.clearFlags(flag) else window.addFlags(flag)
        if (!was && event != Taken) returnFocus()
    }

    private var held: ArrayList<Key>? = null // typed while the monitor gets input focus back

    private fun returnFocus() {
        val svc = service ?: return
        if (held != null || svc.draft.inUse) return
        held = ArrayList()
        svc.returnFocus {
            val keys = held.orEmpty(); held = null
            if (resumed) { keys.forEach(::type); if (keys.isNotEmpty()) autoShift() }
        }
    }

    /** Topcase has its own. Leaving brings the system keyboard back, so other phone apps can use it. */
    private fun applyKeyboardPolicy() {
        service?.setSystemKeyboardHidden(resumed)
    }

    private val prefs by lazy { getPreferences(MODE_PRIVATE) }

    /** What shows, all of it. It changes here and nowhere else; the panel and reader mode are remembered between runs. */
    private var changed: Screen? = null
    private val screen get() = changed ?: Screen(Panel.of(prefs.getInt(PREF_PANEL, 0)), prefs.getBoolean(PREF_READER, false), gear = Gear.entries.firstOrNull { it.name == prefs.getString(PREF_GEAR, null) } ?: Gear.NONE).also { changed = it }
    private val panel get() = screen.panel

    /** Everything that follows from a change, whoever asked for it. The panels turn in a wave from [x], [y], where the finger is. */
    private fun on(event: Screen.Event, x: Float = root.fingerX, y: Float = root.fingerY) {
        val was = screen; val now = was.on(event); val waves = was.waves(event)
        if (now.panel != was.panel || now.reader != was.reader || now.gear != was.gear)
            prefs.edit().putInt(PREF_PANEL, now.panel.saved).putBoolean(PREF_READER, now.reader).putString(PREF_GEAR, now.gear.name).apply()
        if (now.gear != was.gear) { changed = now; applyGear() }
        if (now.open == was.open && now.keys == was.keys) { changed = now; return }
        val turns = now.open != was.open
        if (now.into != was.into) turnDictation() // what is said next goes where the keys do
        changed = now
        if (turns && Find.CLIPS in listOf(was.open, now.open)) service?.watchClips(if (now.open == Find.CLIPS) clipList::renew else null)
        if (now.open == Find.CLIPS && focus.yields) focus(Needed(Need.ONCE)) // Android lets only the app with input focus see what was copied
        if (turns) focus(Done(Need.SEARCH))
        if (now.open == null) focus(Done(Need.ONCE))
        disarm(); dockPanel.menu.close()
        if (turns || now.open != null) word = null
        for (f in finders()) f.follow(now)
        if (now.keys && (turns || !was.keys)) turnTo(LETTERS)
        if (now.into != null) { shift.reset(); refreshShift() } else autoShift()
        placePanels()
        finder?.let(::coverFinder)
        if (waves && !now.keys) dockPanel.refresh()
        if (waves) morph.turn(now.keys, x, y) else morph.finish()
        if (now.open == null && now.keys) offerDraft() else refreshDraft()
        if (now.into != was.into) typedIn?.fill() // after the draft, which lets go of the caret
        val onKeys = now.keys && root.fingerY >= keyboardPanel.top && !keyboardPanel.inGap(root.fingerX)
        if (turns && now.open == null && !onKeys) linger {} // a second tap isn't for what was behind it
    }

    /** Over a list with the keys up the Dock keeps its place, so an icon held there can be dropped on it at once. */
    private fun placePanels() {
        keyboardPanel.visibility = if (screen.keys) View.VISIBLE else View.GONE
        dockPanel.visibility = if (!screen.keys) View.VISIBLE else if (screen.open != null) View.INVISIBLE else View.GONE
    }

    /** The trackpad, unless a mouse took its place. Until Topcase is on it is there, as it says how. */
    private val padHere get() = screen.gear.pad || service == null

    private var applied: Pair<Boolean, Boolean>? = null

    /**
     * What the gear leaves on the phone: the trackpad with its modes or, beside a mouse, the window buttons in its place;
     * the switch only where Topcase's keyboard can come. Its place stays free, so nothing moves under the thumb.
     */
    private fun applyGear() {
        val now = padHere to screen.switches
        if (now == applied) return
        applied = now
        plate.visibility = if (padHere) View.VISIBLE else View.GONE
        places.visibility = if (padHere) View.GONE else View.VISIBLE
        dockPanel.showPlaces(padHere)
        if (!padHere) fan.stop()
        refreshRow()
        applyReader()
        placePlaces()
    }

    /** The window buttons where the trackpad would be, across the middle of it. */
    private fun placePlaces() {
        if (places.visibility != View.VISIBLE) return
        val at = placeOfPlate().first ?: return
        val width = minOf(at.width(), dp(PLACES_WIDTH_DP).toFloat()).toInt(); val height = dp(PLACES_HEIGHT_DP)
        val lp = places.layoutParams as FrameLayout.LayoutParams
        val left = (at.centerX() - width / 2f).toInt(); val top = (at.centerY() - height / 2f).toInt()
        if (lp.width == width && lp.height == height && lp.leftMargin == left && lp.topMargin == top) return
        places.layoutParams = lp.apply { this.width = width; this.height = height; leftMargin = left; topMargin = top }
    }

    /** One finger scrolls and two move the pointer. */
    private fun read(on: Boolean) {
        if (on != screen.reader) usage.note(if (on) "reader" else "pointer")
        on(Screen.Event.Read(on))
        applyReader()
    }

    private fun applyReader() {
        val on = screen.reader
        service?.reader = on && padHere
        service?.findPageSoon()
        root.reader = on
        fan.reader = on
        refreshStatus()
    }

    private fun show(next: Panel) = change(next, root.fingerX, root.fingerY)

    private fun change(next: Panel, x: Float, y: Float) {
        on(Screen.Event.Show(next), x, y)
        if (finder == null && next == Panel.KEYBOARD) { service?.resyncIfChanged(); autoShift() }
    }

    /** Something to type or point with came or went. Nothing moves under a finger or a text being written. */
    private fun refreshGear() {
        val now = state?.gear ?: return
        if (now == screen.gear || root.touched || draftInUse) return
        on(Screen.Event.Beside(now), root.width / 2f, root.height.toFloat())
    }

    /** Its rows stay above the panel or, with the keys in halves, between them all the way down. */
    private fun coverFinder(f: Finder) {
        val under = if (screen.keys) keyboardPanel else dockPanel
        under.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val width = root.width - f.paddingLeft - f.paddingRight
        if (screen.keys && split) keyboardPanel.reach.let { (l, r) -> f.cover(width, l.toInt() - f.paddingLeft, r.toInt() - f.paddingRight, navInset) }
        else f.cover(width, 0, 0, under.measuredHeight)
    }

    private val front = object : TopcaseService.Front {
        override val dictation get() = this@MainActivity.dictation
        override fun state(now: TopcaseService.State) = renderState(now)
        override fun draftChanged() = refreshDraft()
        override fun fieldChanged() { word = null; shift.used(); autoShift(); refreshDraft() }
        override fun elsewhere() = disarm()
        override fun clicked(left: Boolean) { root.clicked(left); disarm() }
        override fun pickedUp() = root.pickedUp()
        override fun refused() = refuse()
        override fun noWindow() = tell(R.drawable.ic_window_full, "No window")
        override fun openAppsChanged() = dockPanel.mark()
    }

    /** Takes [svc] in place of the one there was. */
    private fun wire(svc: TopcaseService?) {
        if (svc === wiredService) return
        wiredService?.front = null
        wiredService = svc
        if (svc == null) return
        if (clipList.isOpen) { svc.watchClips(clipList::renew); clipList.renew() } // opened before this one was there
        refreshDraft()
        applyReader()
        applyKeyboardPolicy()
        guardTop()
        svc.onScreen = resumed
        svc.front = front // last, as it is told the state at once
        dockPanel.mark()
    }

    private fun pollForService() {
        val svc = service
        wire(svc)
        if (svc == null) {
            state = null
            refreshDraft()
        }
        refreshGear() // what had to wait
        applyGear() // Topcase came on or went
        if (svc == null) focus(Gone) else if (focus.yields && svc.phoneSystemUiFocused()) focus(Needed(Need.ONCE))
        handler.postDelayed(pollRunnable, POLL_MS)
    }

    private fun renderState(s: TopcaseService.State) {
        val ready = s.monitor != null
        if (!ready) focus(Gone)
        state = s
        refreshStatus()
        refreshGear()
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
        state?.monitor == null -> Hint(R.drawable.ic_monitor, "Connect a monitor", missing = true)
        draftCard.visibility == View.VISIBLE -> Hint(R.drawable.ic_text, "Click a text field to insert")
        !padHere -> Hint(R.drawable.ic_window_full, "Place the front window")
        screen.reader -> Hint(R.drawable.ic_reader, "Scrolling. Two fingers move")
        usage.enabled -> Hint(0, "Recording") // its light is the icon
        else -> Hint(R.drawable.ic_pointer, "Moving. Two fingers scroll")
    }

    private var tapped: PadFrame? = null // the first touch of what may be one

    /** The words that say "tap" are printed on the trackpad, so it takes the tap. */
    private fun turnOn(f: PadFrame) {
        if (f.phase == PadPhase.DOWN) tapped = f.takeIf { it.pointerCount == 1 }
        val from = tapped ?: return
        if (f.pointerCount > 1 || hypot(f.x - from.x, f.y - from.y) > dp(TAP_DP)) tapped = null
        else if (f.phase == PadPhase.UP) { tapped = null; if (!f.cancelled) openAccessibilitySettings() }
    }

    private fun openAccessibilitySettings() {
        if (service == null) {
            if (!prefs.getBoolean(PREF_AGREED, false)) return consent.open()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            // The only toast: it is for the settings, where nothing of Topcase shows.
            Toast.makeText(this, "Turn on Topcase, then come back", Toast.LENGTH_LONG).show()
        }
    }

    private fun agree() {
        prefs.edit().putBoolean(PREF_AGREED, true).apply()
        if (service == null) openAccessibilitySettings() // else it was on already, and is found by itself
    }

    // ---- keyboard ----

    // ---- dictation ----

    private fun refreshDictation() {
        refreshRow()
        for (f in finders()) f.listening = listening
    }

    /** Keeps what was written so far. What is said next goes wherever the keys do then. */
    private fun turnDictation() {
        if (!dictation.active) return
        splitOrEnd()
        service?.dictate("", final = true)
    }

    private fun splitOrEnd() = if (dictation.listening) dictation.split() else dictation.cancel()

    private fun startDictation() {
        val svc = service
        when {
            svc == null -> openAccessibilitySettings()
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            else -> {
                finder?.type() // what is said goes where the keys do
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
        refreshTold()
        handler.removeCallbacks(endTold)
        handler.postDelayed(endTold, TOLD_MS)
    }

    private fun refuse() { root.performHapticFeedback(HapticFeedbackConstants.REJECT, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }

    private var told: Hint? = null
    private val endTold = Runnable { told = null; refreshTold() }

    private fun refreshTold() {
        refreshStatus()
        for (f in finders()) f.told = told?.text
    }

    // ---- the draft ----

    private fun buildDraftCard() = DraftCard(
        this,
        onTouch = {
            word = null
            service?.takeDraft()
            focus(Needed(Need.DRAFT))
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

    /** What is free of panels, the line at the top included: its words are printed on it. */
    private fun plateAbove(panel: View): RectF? {
        val inset = dp(PLATE_INSET_DP).toFloat()
        val strip = strip?.let { it.bottom + inset / 2 }
        val at = if (panel === keyboardPanel && split) RectF(keyboardPanel.gapLeft + inset, strip ?: statusBar.bottom.toFloat(), keyboardPanel.gapRight - inset, root.height - navInset - inset)
            else RectF(statusBar.paddingLeft - dp(14) + inset, strip ?: (topInset + inset / 2), root.width - (statusBar.paddingRight - dp(14)) - inset, panel.top - inset)
        return at.takeIf { it.height() >= dp(PLATE_LEAST_DP) }
    }

    private fun placeOfPlate(): Pair<RectF?, Boolean> {
        val t = morph.openness ?: return panels().firstOrNull { it.visibility == View.VISIBLE }?.let(::plateAbove) to false
        val a = plateAbove(dockPanel); val b = plateAbove(keyboardPanel)
        if (a == null || b == null) return (a ?: b) to true
        fun mid(x: Float, y: Float) = x + (y - x) * t
        return RectF(mid(a.left, b.left), mid(a.top, b.top), mid(a.right, b.right), mid(a.bottom, b.bottom)) to true
    }

    private fun refreshDraft() {
        val svc = service
        val inUse = svc?.draft?.inUse == true
        draftCard.between = if (split) keyboardPanel.reach.let { (l, r) -> l.toInt() to r.toInt() } else null
        val offered = offering && panel == Panel.KEYBOARD && finder == null && svc?.writesDraft == true && svc.draft.isEmpty
        draftCard.show(svc?.draft?.edit ?: TextEdit(), inUse || offered, listening && typedIn == null && svc?.writesDraft == true, offered, aside = finder != null)
        refreshStatus()
        // The keys are the monitor's again. Left by a click there, it has them already, and a touch to fetch them would get in its way.
        if (!inUse && Need.DRAFT in focus.needs) focus(if (svc?.touchedDesktopWithin(FOCUS_MOVE_MS) == true) Taken else Done(Need.DRAFT))
    }

    // ---- where keys go ----

    /** Every key ends up here. Anything on the phone that wants them before the monitor does goes first in here. */
    private fun type(key: Key) {
        val svc = service
        if (svc == null) {
            if (key !is Key.Press || !key.repeat) openAccessibilitySettings()
            return
        }
        dictation.hurry() // an Enter that waits goes first
        if (key is Key.Press && key.code == AndroidKey.ENTER && !key.repeat) svc.settleWords()
        held?.let { waiting ->
            if (!svc.draft.inUse) { waiting += key; return }
            waiting.toList().also { waiting.clear() }.forEach(::type) // the draft has come into use since
        }
        val act = svc.actFor(key)
        val done = act != KeyAct.DRAFT && svc.act(act, key)
        when {
            act == KeyAct.DRAFT || !done && key is Key.Text -> {
                svc.useDraft()
                draftCard.type(key)
                if (svc.draft.isEmpty) svc.clearDraft() // e.g. nothing to paste
            }
            act == KeyAct.COPY && !done -> tell(R.drawable.ic_text, "Nothing selected")
            act == KeyAct.NOTHING && key is Key.Shortcut -> tell(R.drawable.ic_text, "Click a text field first")
            act == KeyAct.NOTHING && key is Key.Press && !key.repeat -> refuse()
        }
    }

    private fun onKey(c: Char) {
        // With Control or Alt it is for the monitor, unless the search has a use for it: what is copied there joins the clips in sight.
        typedIn?.let { f ->
            if (armed.isEmpty()) f.type(c) else if (f.shortcut(Key.Shortcut(c, armed.toSet()))) disarm() else return@let
            shift.used()
            return refreshShift()
        }
        symbol = page != LETTERS && (symbol || !c.isLetterOrDigit() && c != ' ')
        val mods = takeModifiers()
        val capital = if (mods.isEmpty()) shift.on else shift.chosen
        val ch = if (capital && c in 'a'..'z') c.uppercaseChar() else c
        val key = if (mods.isEmpty()) Key.Text(ch.toString()) else Key.Shortcut(ch, mods)
        if ((key as? Key.Shortcut)?.edit == Edit.PASTE) finder?.close() // to see it arrive
        type(key)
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
        backToLetters()
        spacedMs = if (!after.isNullOrEmpty()) now else 0L
    }

    private fun backToLetters() {
        if (!symbol) return
        turnTo(LETTERS)
        autoShift()
    }

    private fun turnTo(to: Int) {
        if (to == page) return
        morph.finish() // it draws the keys there were
        page = to
        symbol = symbol && to != LETTERS
        populateRows()
    }

    /** The caret has moved by a key, which takes another way than the question where it is now. */
    private val askShift = Runnable { autoShift() }

    private fun autoShiftSoon() {
        handler.removeCallbacks(askShift)
        handler.postDelayed(askShift, ASK_MS)
    }

    /** Capital for a new sentence, where the field asks for it. */
    private fun autoShift() {
        if (panel == Panel.KEYBOARD && page == LETTERS) shift.auto(typedIn == null && service?.wantsCapital() == true)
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
        if (!repeat) toFinder = typedIn != null && armed.isEmpty()
        if (toFinder) {
            val was = finder
            typedIn?.press(keyCode, repeat)
            // Pasted, and once more to send it: by then the Dock may be back where the key was.
            if (keyCode == AndroidKey.ENTER && was === clipList && finder == null && !screen.keys) linger(::enterAgain)
            return
        }
        if (!repeat) {
            heldModifiers = takeModifiers()
            if (if (keyCode == AndroidKey.ENTER) shift.touched else shift.chosen && keyCode != AndroidKey.DEL) {
                heldModifiers = heldModifiers + Modifier.SHIFT // e.g. shift+arrow selects, and shift+enter starts a line
                shift.used(); refreshShift()
            }
            word = word?.takeIf { keyCode == AndroidKey.DEL && heldModifiers.isEmpty() && it.any(Char::isLetter) }?.dropLast(1)
            repeats = 0
        } else { repeats++; word = null }
        val mods = heldModifiers
        // Held for a while, backspace goes on by whole words.
        if (mods.isEmpty() && keyCode == AndroidKey.DEL && repeats > WORDS_AFTER && service?.inProse == true) {
            if (repeats % WORD_EVERY == 0) type(Key.Press(keyCode, setOf(Modifier.CTRL), repeat))
        } else if (keyCode == AndroidKey.ENTER && dictation.active) {
            if (!repeat) dictation.press(Key.Press(keyCode, mods)) // what was said goes along
        } else type(Key.Press(keyCode, mods, repeat))
        if (!repeat && (keyCode == AndroidKey.DEL || draftInUse)) autoShift()
        if (keyCode == AndroidKey.ENTER) { backToLetters(); handler.postDelayed({ autoShift() }, AFTER_ENTER_MS) } // sending empties the field
        else autoShiftSoon()
    }

    /**
     * A real keyboard's keys go to the window with input focus. Before anything was clicked on the monitor, or over a list, that
     * is this one, and they do what Topcase's own do.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = if (event.device?.isExternal != true || event.isMetaPressed || menu.isOpen || dockPanel.menu.isOpen) null else {
            val modifiers = buildSet {
                if (event.isCtrlPressed) add(Modifier.CTRL)
                if (event.isAltPressed) add(Modifier.ALT)
                if (event.isShiftPressed) add(Modifier.SHIFT)
            }
            RealKey.of(event.keyCode, event.unicodeChar, event.getUnicodeChar(0), modifiers, event.repeatCount > 0)
        } ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) onRealKey(key)
        return true
    }

    private fun onRealKey(key: Key) {
        finder?.let { f ->
            when (key) {
                is Key.Text -> { f.type(); return key.text.forEach(f::type) } // typing searches
                is Key.Press -> return f.press(key.code, key.repeat).let {}
                is Key.Shortcut -> if (f.shortcut(key)) return
                is Key.Caret -> Unit
            }
        }
        if (key is Key.Press && key.code == AndroidKey.ENTER && dictation.active) { if (!key.repeat) dictation.press(key) }
        else type(key)
        word = null
    }

    private fun enterAgain() { linger(::enterAgain); type(Key.Press(AndroidKey.ENTER, emptySet())) }

    /** CTRL and ALT apply to one key, then switch off. */
    private fun takeModifiers(): Set<Modifier> = armed.toSet().also { armed.clear(); refreshModifiers() }

    /** The work has moved on, so a letter typed later is a letter: with Control still on, a W would close a tab. */
    private fun disarm() { if (armed.isNotEmpty()) takeModifiers() }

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
        val panel = KeyboardPanel(this)
        panel.visibility = View.GONE
        panel.half = halfWidth()
        val header = Header(Panel.KEYBOARD)
        panel.addView(header)

        keysArea = KeySurface(this, odds = ::odds, moveCaret = { right ->
            word = null
            val f = typedIn
            if (f == null) { type(Key.Caret(right)); autoShiftSoon() }
            f?.moveCaret(right) != false
        })
        root.keys = keysArea
        for (r in extraKeyRows()) keysArea.addView(r)
        clipList = ClipList(this, { service?.clips?.find(it).orEmpty() }, ::paste, ::holdClip) { on(it) }
        rowsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        keysArea.addView(rowsContainer)
        populateRows()

        panel.addView(keysArea)
        return panel
    }

    // ---- clipboard view ----

    /** What can be done with a clip, as with an icon on the Dock. */
    private fun holdClip(clip: String, tile: View) {
        val at = IntArray(2).also(tile::getLocationInWindow); val origin = IntArray(2).also(root::getLocationInWindow)
        tile.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        val remove = DockMenu.Item(R.drawable.ic_delete, "Delete") { clipList.lose { service?.delete(clip) } }
        dockPanel.menu.open(clip.trim().take(60).replace('\n', ' '), listOf(remove), at[0] - origin[0] + tile.width / 2f, (at[1] - origin[1]).toFloat(), (at[1] - origin[1] + tile.height).toFloat())
    }

    private fun paste(clip: String) {
        clipList.served()
        clipList.close()
        returnFocus()
        type(Key.Text(clip)); autoShift()
        service?.clips?.add(clip) // used last, so first
    }

    /**
     * The top of either panel, with everything in the same place: the clipboard on the left, and on the right the
     * switch and the microphone.
     */
    private inner class Header(private val on: Panel) : LinearLayout(this@MainActivity) {
        init {
            gravity = Gravity.CENTER_VERTICAL
            val row = rowButtons(on.other)
            for ((n, b) in row.withIndex()) {
                if (n == row.size / 2) addView(android.widget.Space(context), LayoutParams(0, 0, 1f))
                addView(iconButton(b.icon, b.label) {})
            }
            refresh()
            for (b in buttons) b.layoutParams.height = keyHeight(TOOLBAR_DP)
            headers[on] = this
        }

        val buttons get() = (0 until childCount).map(::getChildAt).filterIsInstance<ImageButton>()

        fun refresh() {
            for ((v, b) in buttons.zip(rowButtons(on.other))) {
                v.setImageResource(b.icon); v.contentDescription = b.label
                v.setColorFilter(if (b.icon == R.drawable.ic_stop) WARN else MUTED)
                v.setOnClickListener { if (b.label == on.other.label) switchAt(it, on.other) else b.run() }
                v.visibility = if (b.label == on.other.label && !screen.switches) View.INVISIBLE else View.VISIBLE
            }
        }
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
                rowsContainer.addView(lastRow("*\"':;!?") { specialKey("=\\<", it) { turnTo(MORE_SYMBOLS) } })
            }
            MORE_SYMBOLS -> {
                rowsContainer.addView(keyRow("~`|•√π÷×¶∆"))
                rowsContainer.addView(keyRow("£¢€¥^°={}"))
                rowsContainer.addView(lastRow("\\©®™℅[]") { specialKey("?123", it) { turnTo(SYMBOLS) } })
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
            addView(specialKey("?123", 1.5f) { shift.reset(); turnTo(SYMBOLS) }.pill())
        } else {
            addView(specialKey("ABC", 1.5f) { turnTo(LETTERS); autoShift() }.pill())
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
        fun LinearLayout.arrow(label: String, iconRes: Int, keyCode: Int) =
            addView(heldKey("", 1f, keyCode, SMALL_KEY_DP).apply { icon = getDrawable(iconRes); contentDescription = label })
        fun LinearLayout.char(c: Char) = addView(specialKey(c.toString(), 1f, SMALL_KEY_DP) { onKey(c) })
        fun LinearLayout.modifier(label: String, m: Modifier) =
            addView(specialKey(label, 1f, SMALL_KEY_DP) { toggleModifier(m) }.also { modifierKeys[m] = it })
        return listOf(
            halves({
                tap("Escape", AndroidKey.ESCAPE); char('/'); char('-')
            }, {
                tap("Home", AndroidKey.MOVE_HOME); arrow("↑", R.drawable.ic_arrow_up, AndroidKey.DPAD_UP); tap("End", AndroidKey.MOVE_END)
                held("Page up", AndroidKey.PAGE_UP)
            }),
            halves({
                tap("Tab", AndroidKey.TAB); modifier("Control", Modifier.CTRL); modifier("Alt", Modifier.ALT)
            }, {
                arrow("←", R.drawable.ic_arrow_left, AndroidKey.DPAD_LEFT); arrow("↓", R.drawable.ic_arrow_down, AndroidKey.DPAD_DOWN)
                arrow("→", R.drawable.ic_arrow_right, AndroidKey.DPAD_RIGHT)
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
        addView(half(left))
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
        // In the measure of the key, which larger system text doesn't make any larger.
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (!special) (if (split) 20f else 22f) else if (heightDp != SMALL_KEY_DP) 15f else if (split) 11f else 12f)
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
        background = Look.raised(resources.displayMetrics.density, 30)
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

        trackpad = TrackpadView(this).apply { setBackgroundColor(PANEL_BG); onRawTouch = { usage.touch(it) } }
        root.addView(trackpad, FrameLayout.LayoutParams(MATCH, MATCH))
        root.pad = trackpad
        plate = Plate(this).apply { place = ::placeOfPlate }
        root.addView(plate, FrameLayout.LayoutParams(MATCH, MATCH))
        places = WindowButtons(this, ::place, gap = 6).apply { visibility = View.GONE }
        root.addView(places, FrameLayout.LayoutParams(0, 0))
        fan = Fan(this, ::fanButtons, ::freePad) { usage.note(it) }
        root.addView(fan, FrameLayout.LayoutParams(MATCH, MATCH))
        root.onControl = { fan.stop() }
        trackpad.takes = { x -> padHere && (!split || keyboardPanel.visibility != View.VISIBLE || keyboardPanel.inGap(x)) }
        trackpad.onPadFrame = { f -> if (service == null) turnOn(f) else fan.onFrame(f) { service?.submitPadFrame(it) } }

        statusBar = buildStatusBar()
        draftCard = buildDraftCard()
        root.addView(statusBar, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.TOP })
        root.addView(draftCard, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.BOTTOM })
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeDraft(); plate.invalidate(); root.post(::placePlaces) }

        keyboardPanel = buildKeyboardPanel()
        dockPanel = buildDockPanel()
        for (f in finders()) { connect(f); root.addView(f, FrameLayout.LayoutParams(MATCH, MATCH)) }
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

        again = View(this).apply { visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; setOnClickListener { onAgain() } }
        root.addView(again)

        menu = buildMenu()
        root.addView(menu, FrameLayout.LayoutParams(MATCH, MATCH))
        consent = Consent(this, ::agree)
        root.addView(consent, FrameLayout.LayoutParams(MATCH, MATCH))

        placePanels(); dockPanel.refresh(); refreshDraft(); applyGear()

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
            for (f in finders()) f.setPadding(side.left, top, side.right, 0)
            menu.setPadding(side.left, 0, side.right, 0)
            consent.setPadding(side.left + dp(14), top + dp(14), side.right + dp(14), nav + dp(14))
            val low = if (Look.onSide(resources.configuration)) 6 else 12
            for (p in panels()) p.setPadding(side.left + dp(8), dp(8), side.right + dp(8), dp(low) + nav)
            root.post(::refreshDraft)
            insets
        }
        return root
    }

    /** From Android 13 on, with what the manifest says, "back" comes only to what is registered here. */
    @Suppress("DEPRECATION")
    private fun takeBack() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::onBackPressed)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (consent.isOpen) consent.close()
        else if (dockPanel.menu.isOpen) dockPanel.menu.close()
        else if (finder != null) finder?.close()
        else if (menu.isOpen) closeMenu()
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** Rotating doesn't recreate the activity, so rebuild the panels at the new size. */
    private val shape = Configuration()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // A keyboard or a mouse that comes or goes changes nothing here.
        if (shape.updateFrom(newConfig) and SHAPE == 0) return
        fan.stop()
        finder?.close()
        morph.finish(); endAgain.run()
        val index = root.indexOfChild(finders().first())
        for (p in panels() + finders() + dockPanel.menu) root.removeView(p)
        keyboardPanel = buildKeyboardPanel()
        dockPanel = buildDockPanel()
        for (f in finders()) { connect(f); root.addView(f, index, FrameLayout.LayoutParams(MATCH, MATCH)) }
        for (p in panels()) root.addView(p, index + finders().size, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.BOTTOM })
        root.addView(dockPanel.menu, root.indexOfChild(keyPreview), FrameLayout.LayoutParams(MATCH, MATCH))
        root.panels = panels()
        placePanels(); dockPanel.refresh(); refreshDraft()
        applied = null; applyGear()
        refreshModifiers()
        refreshDictation()
        refreshDraft()
        root.requestApplyInsets()
    }

    private fun panels() = listOf(keyboardPanel, dockPanel)

    private fun finders() = listOf(dockPanel.appList, clipList)

    private fun connect(f: Finder) {
        f.onEdit = { splitOrEnd() }
        f.carried = { service?.carryDraft().orEmpty() }
        f.onServed = { service?.useUpDraft() }
        f.field.copy = { service?.copy(it) }
        f.field.copied = { service?.copied() }
        f.field.onTouch = { focus(Needed(Need.SEARCH)) }
    }

    /** The same as the [Header], in the same order, so the hand learns them once. Each shows what it switches to. */
    private fun fanButtons() = rowButtons(if (screen.keys) Panel.DOCK else Panel.KEYBOARD).filter { screen.switches || it.label != Panel.KEYBOARD.label }

    /** The three, wherever they show: on the Dock, on the keyboard, over a list and around a finger. Only the switch depends on where. */
    private fun rowButtons(next: Panel) = screen.row(listening, next).map { b ->
        when (b) {
            Screen.Button.CLIPBOARD -> Fan.Button(R.drawable.ic_clipboard, b.label) { if (clipList.isOpen) clipList.close() else clipList.open() }
            Screen.Button.DOCK -> Fan.Button(R.drawable.ic_dock, b.label) { show(Panel.DOCK) }
            Screen.Button.KEYBOARD -> Fan.Button(R.drawable.ic_keyboard, b.label) { show(Panel.KEYBOARD) }
            Screen.Button.STOP -> Fan.Button(R.drawable.ic_stop, b.label) { dictation.stop() }
            Screen.Button.DICTATE -> Fan.Button(R.drawable.ic_mic, b.label) { startDictation() }
        }
    }

    private fun refreshRow() = headers.values.forEach { it.refresh() }

    /** There is trackpad between two halves of the keyboard. */
    private val gapOpen get() = keyboardPanel.visibility == View.VISIBLE && split

    private fun freePad(): RectF? {
        if (menu.isOpen || finder != strip) return null
        val top = strip?.bottom ?: statusBar.bottom
        val draftTop = if (draftCard.isShown) root.height + (draftAt ?: 0f).toInt() - draftCard.height else Int.MAX_VALUE
        if (gapOpen) return RectF(keyboardPanel.gapLeft, top.toFloat(), keyboardPanel.gapRight, minOf(root.height, draftTop).toFloat())
        val bottom = minOf(panels().first { it.isShown }.top, draftTop)
        // Above a keyboard in one piece on a short screen there is only the top bar. It leaves room between its ends.
        return RectF(0f, (if (strip != null || bottom - top >= dp(LOW_PAD_DP)) top else topInset).toFloat(), root.width.toFloat(), bottom.toFloat())
    }

    private fun buildDockPanel(header: Header = Header(Panel.DOCK)) = DockPanel(
        this, root, catalog, prefs,
        onOpen = { id ->
            disarm()
            val opened = !nowhere() && service?.openApp(id) == true
            if (!opened && service?.hasMonitor == true) tell(R.drawable.ic_apps, "Couldn't open")
            opened
        },
        isOpen = { service?.isOpen(it) == true },
        onQuit = { id -> if (!nowhere()) service?.quitApp(id) { if (!it) tell(R.drawable.ic_apps, "Couldn't quit") } },
        onPlace = ::place,
        ask = { on(it) },
        onFull = ::refuse,
        header = header,
    )

    /** A window button, on the Dock or in the trackpad's place. */
    private fun place(place: Place, icon: Int) {
        if (!nowhere()) service?.placeWindow(place) { if (it) say(icon, "Again for another width") else tell(icon, "No window") } ?: tell(icon, "No window")
    }

    /** Without a monitor every press gets the same answer. Why is already said at the top, and stays there. */
    private fun nowhere() = (state?.monitor == null && service?.hasMonitor != true).also { if (it) refuse() }

    /** The panels differ in height, so the switch moves away as it is pressed. For a moment its old place still works. */
    private fun switchAt(pressed: View, to: Panel) {
        if (pressed !== again) {
            val at = IntArray(2).also(pressed::getLocationInWindow); val origin = IntArray(2).also(root::getLocationInWindow)
            again.layoutParams = FrameLayout.LayoutParams(pressed.width, pressed.height).apply { leftMargin = at[0] - origin[0]; topMargin = at[1] - origin[1] }
        }
        (again.layoutParams as FrameLayout.LayoutParams).let { change(to, it.leftMargin + it.width / 2f, it.topMargin + it.height / 2f) }
        stay { switchAt(again, if (screen.keys) Panel.DOCK else Panel.KEYBOARD) }
    }

    private var onAgain = {}

    /** Where the finger was, a tap does [then] for a moment, and not what has come there meanwhile. */
    private fun linger(then: () -> Unit) {
        val size = dp(LINGER_DP)
        again.layoutParams = FrameLayout.LayoutParams(size, size).apply { leftMargin = (root.fingerX - size / 2).toInt(); topMargin = (root.fingerY - size / 2).toInt() }
        stay(then)
    }

    private fun stay(then: () -> Unit) {
        onAgain = then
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
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END // it takes what the buttons leave
        }
        bar.addView(statusText, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(iconButton(R.drawable.ic_apps, "Applications") { dockPanel.appList.open() })
        bar.addView(iconButton(R.drawable.ic_notifications, "Notifications") { service?.openNotifications() ?: openAccessibilitySettings() })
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
            setPadding(0, dp(4), 0, 0)
        }
        menuScroll = ScrollView(context).apply { // a phone on its side is too short for all of it
            background = Look.raised(resources.displayMetrics.density, DockPanel.ROUND_DP)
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
        if (padHere) {
            menuItem(R.drawable.ic_reader, "Reader", if (screen.reader) "On" else "Off") { read(!screen.reader) }
            menuDivider()
        }
        menuItem(R.drawable.ic_feedback, "Feedback") { openLink(R.drawable.ic_feedback, "$REPO/issues") }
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
                LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(8) })
            addView(TextView(context).apply { text = "Topcase ${BuildConfig.VERSION_NAME}"; setTextColor(MUTED); textSize = 12f })
            setOnClickListener { closeMenu(); openLink(R.drawable.ic_github, REPO) }
        }, LinearLayout.LayoutParams(MATCH, dp(48)))
    }

    private fun menuDivider() = menuCard.addView(View(this).apply { setBackgroundColor(Look.PREVIEW_EDGE) },
        LinearLayout.LayoutParams(MATCH, dp(1)).apply { setMargins(0, dp(6), 0, dp(6)) })

    /** On the monitor if there is one, so Topcase stays here to scroll and type with. */
    private fun openLink(icon: Int, url: String) {
        val page = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (service?.openLink(page) == true) return
        try { startActivity(page) } catch (e: ActivityNotFoundException) { tell(icon, "Couldn't open") }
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
            addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(14) })
            addView(TextView(context).apply { text = label; setTextColor(TEXT); textSize = 15f },
                LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(TextView(context).apply { text = value; setTextColor(MUTED); textSize = 12f })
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
        const val SHAPE = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SCREEN_LAYOUT
        const val REPO = "https://github.com/omarchehab98/topcase"
        const val POLL_MS = 1500L
        const val FOCUS_MOVE_MS = 1000L
        const val SETTLE_MS = 150L
        const val REQUEST_MIC = 1
        const val PREF_PANEL = "keyboard_mode"
        const val PREF_READER = "reader"
        const val PREF_AGREED = "agreed"
        const val PREF_GEAR = "gear"
        const val ASK_MS = 120L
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
        const val AGAIN_MS = 350L // a second press comes sooner; later ones are for the key that is there now
        const val TAP_DP = 12
        const val LINGER_DP = 56
        const val DRAFT_GAP_DP = 14 // inside the plate
        const val PLATE_INSET_DP = 8
        const val PLATE_LEAST_DP = 48
        const val PLACES_WIDTH_DP = 420
        const val PLACES_HEIGHT_DP = 88
        const val DRAFT_MS = 260L
        const val TOLD_MS = 4000L
        const val LOW_PAD_DP = 160
        const val MAX_PANEL_FRACTION = 0.7f
        const val AROUND_DP = 116 // the top bar and system bars
        const val HALF_DP = 260
        const val HALF_FRACTION = 0.36f

    }
}
