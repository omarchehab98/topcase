package com.omarchehab.topcase

import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.omarchehab.topcase.core.GestureAction
import com.omarchehab.topcase.core.Point
import com.omarchehab.topcase.core.PointerCurve
import com.omarchehab.topcase.core.UsageStore
import java.io.File
import kotlin.math.roundToInt

/**
 * Optional record of how the trackpad is used, for tuning it. Off until the user turns it on, kept in
 * the app's private storage, and only leaves the phone through the share button.
 *
 * It never records text: no typed or dictated words, clipboard, labels, window titles or view ids.
 *
 * Lines are CSV; the first field is the kind and the second the time in ms since boot:
 *  - `m` start of a file: wall clock ms, app version, pointer gain (slow-fast), pad density
 *  - `d` display: width, height, density
 *  - `f` finger: D/M/U/C (down, move, up, cancel) or h (an earlier point batched with the next M),
 *    finger count, then x,y per finger
 *  - `a` what Topcase did: action, its two values, pointer x, y
 *  - `w` a window on the monitor: snapshot number, window id, app, left, top, right, bottom
 *  - `e` an element in it: snapshot number, window id, type, flags, left, top, right, bottom
 *  - `s` the app scrolled: window id, type, delta x, y, position y, max y (-1 where not reported)
 */
class UsageRecorder private constructor(context: Context) {

    private val prefs = context.getSharedPreferences("usage", Context.MODE_PRIVATE)
    private val shareDir = File(context.cacheDir, "share")
    private val density = context.resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())
    private val worker = Handler(HandlerThread("topcase-usage").apply { start() }.looper)

    // Everything below is used only on the worker, apart from the volatile ones.
    private val store = UsageStore(File(context.filesDir, "usage")) {
        "m,${SystemClock.uptimeMillis()},${System.currentTimeMillis()},${BuildConfig.VERSION_NAME},${PointerCurve.SLOW}-${PointerCurve.FAST},$density" +
            "\nd,${SystemClock.uptimeMillis()},$displayW,$displayH,$displayDensity"
    }
    private val flush = Runnable { runCatching { store.flush() } }
    private var flushDue = false
    private var snapshotNo = 0
    private var lastSnapshot = emptyList<String>()
    private var windowIds = emptySet<Int>()
    @Volatile private var displayW = 0
    @Volatile private var displayH = 0
    @Volatile private var displayDensity = 0f
    private var lastSnapshotMs = 0L // main thread

    @Volatile var enabled = prefs.getBoolean("on", false)
        private set

    fun setEnabled(on: Boolean) {
        enabled = on
        prefs.edit().putBoolean("on", on).apply()
        worker.post { runCatching { store.close() }; lastSnapshot = emptyList() }
    }

    private fun write(lines: List<String>) {
        if (!enabled || lines.isEmpty()) return
        worker.post { append(lines) }
    }

    private fun append(lines: List<String>) {
        // A full disk must not break the trackpad.
        runCatching { lines.forEach(store::append) }
        if (!flushDue) {
            flushDue = true
            worker.postDelayed({ flushDue = false; flush.run() }, FLUSH_MS)
        }
    }

    fun flushNow() { worker.post(flush) }

    fun display(width: Int, height: Int, density: Float) {
        if (width == displayW && height == displayH && density == displayDensity) return
        displayW = width; displayH = height; displayDensity = density
        write(listOf("d,${SystemClock.uptimeMillis()},$width,$height,$density"))
    }

    fun touch(e: MotionEvent) {
        if (!enabled) return
        val n = e.pointerCount
        val lines = ArrayList<String>(e.historySize + 1)
        for (h in 0 until e.historySize) {
            lines += "f,${e.getHistoricalEventTime(h)},h,$n" +
                (0 until n).joinToString("") { ",${r(e.getHistoricalX(it, h))},${r(e.getHistoricalY(it, h))}" }
        }
        val kind = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> "D"
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> "U"
            MotionEvent.ACTION_CANCEL -> "C"
            else -> "M"
        }
        lines += "f,${e.eventTime},$kind,$n" + (0 until n).joinToString("") { ",${r(e.getX(it))},${r(e.getY(it))}" }
        write(lines)
    }

    fun action(timeMs: Long, a: GestureAction, at: Point) {
        if (!enabled) return
        val (name, v1, v2) = when (a) {
            is GestureAction.Move -> Triple("move", a.dx, a.dy)
            is GestureAction.Scroll -> Triple("scroll", a.dx, a.dy)
            GestureAction.TwoFingers -> Triple("twofingers", 0f, 0f)
            GestureAction.ScrollEnd -> Triple("scrollend", 0f, 0f)
            is GestureAction.Flick -> Triple("fling", 0f, a.vy)
            is GestureAction.DragMove -> Triple("dragmove", a.dx, a.dy)
            GestureAction.LeftClick -> Triple("click", 0f, 0f)
            GestureAction.RightClick -> Triple("rightclick", 0f, 0f)
            GestureAction.DragStart -> Triple("dragstart", 0f, 0f)
            GestureAction.DragEnd -> Triple("dragend", 0f, 0f)
        }
        write(listOf("a,$timeMs,$name,${r(v1)},${r(v2)},${r(at.x)},${r(at.y)}"))
    }

    /** Something Topcase itself showed or did, by name. */
    fun note(name: String) {
        if (enabled) write(listOf("a,${SystemClock.uptimeMillis()},$name,0,0,-1,-1"))
    }

    /**
     * Note what could be aimed at, as a gesture begins. Reading it takes the app's UI thread a moment,
     * so it is limited in how often, how many elements and how long.
     */
    fun snapshot(windows: () -> List<AccessibilityWindowInfo>) {
        val now = SystemClock.uptimeMillis()
        if (!enabled || now - lastSnapshotMs < SNAPSHOT_GAP_MS) return
        lastSnapshotMs = now
        worker.post {
            runCatching {
                val found = windows()
                windowIds = found.mapTo(HashSet()) { it.id }
                val body = describe(found)
                if (body != lastSnapshot) {
                    lastSnapshot = body
                    snapshotNo++
                    append(body.map { "${it[0]},$now,$snapshotNo,${it.drop(2)}" })
                }
            }
        }
    }

    private fun describe(windows: List<AccessibilityWindowInfo>): List<String> {
        val out = ArrayList<String>()
        val deadline = SystemClock.uptimeMillis() + SNAPSHOT_MS
        var left = SNAPSHOT_NODES
        val rect = Rect()
        fun visit(node: AccessibilityNodeInfo, window: Int) {
            if (left-- <= 0 || SystemClock.uptimeMillis() > deadline || !node.isVisibleToUser) return
            val flags = buildString {
                if (node.isClickable) append('c')
                if (node.isLongClickable) append('l')
                if (node.isEditable) append('e')
                if (node.isScrollable) append('s')
                if (node.isCheckable) append('k')
            }
            if (flags.isNotEmpty()) {
                node.getBoundsInScreen(rect)
                out += "e,$window,${type(node.className)},$flags,${rect.left},${rect.top},${rect.right},${rect.bottom}"
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, window) }
        }
        for (w in windows) {
            val root = w.root
            w.getBoundsInScreen(rect)
            out += "w,${w.id},${root?.packageName ?: ""},${rect.left},${rect.top},${rect.right},${rect.bottom}"
            root?.let { visit(it, w.id) }
        }
        return out
    }

    fun scrolled(e: AccessibilityEvent) {
        if (!enabled) return
        val window = e.windowId
        val line = "s,${e.eventTime},$window,${type(e.className)},${e.scrollDeltaX},${e.scrollDeltaY},${e.scrollY},${e.maxScrollY}"
        // Only what is on the monitor, not the phone's own apps.
        worker.post { if (enabled && window in windowIds) append(listOf(line)) }
    }

    // ---- the menu ----

    /** [done] runs on the main thread, as for the others here. */
    fun size(done: (Long) -> Unit) = onWorker({ store.flush(); store.bytes() }, 0L, done)

    fun delete(done: () -> Unit) = onWorker({
        store.delete(); shareDir.deleteRecursively(); lastSnapshot = emptyList()
    }, Unit) { done() }

    /** Packs the logs into one zip for sharing; null if that failed. */
    fun export(name: String, done: (File?) -> Unit) = onWorker({
        shareDir.deleteRecursively(); shareDir.mkdirs()
        File(shareDir, name).also { f -> f.outputStream().use { store.zipTo(it) } }
    }, null, done)

    private fun <T> onWorker(work: () -> T, failed: T, done: (T) -> Unit) {
        worker.post {
            val result = runCatching(work).getOrDefault(failed)
            main.post { done(result) }
        }
    }

    private fun r(v: Float) = (v * 10).roundToInt() / 10f

    private fun type(className: CharSequence?) = className?.toString()?.substringAfterLast('.')?.replace(',', ' ').orEmpty()

    companion object {
        private const val FLUSH_MS = 5000L
        private const val SNAPSHOT_GAP_MS = 1000L
        private const val SNAPSHOT_MS = 200L
        private const val SNAPSHOT_NODES = 800

        @Volatile private var instance: UsageRecorder? = null

        fun get(context: Context): UsageRecorder = instance ?: synchronized(this) {
            instance ?: UsageRecorder(context.applicationContext).also { instance = it }
        }
    }
}
