package com.omarchehab.topcase

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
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
 * It holds the finger and the pointer, and nothing read from the screen: no text, no apps, no buttons.
 *
 * Lines are CSV; the first field is the kind and the second the time in ms since boot:
 *  - `m` start of a file: wall clock ms, app version, pointer gain (slow-fast), pad density
 *  - `d` display: width, height, density
 *  - `f` finger: D/M/U/C (down, move, up, cancel) or h (an earlier point batched with the next M),
 *    finger count, then x,y per finger
 *  - `a` what Topcase did: action, its two values, pointer x, y. For a window button, after each step: the width
 *    asked for and the width it got, in percent of the monitor (0: unknown)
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
    @Volatile private var displayW = 0
    @Volatile private var displayH = 0
    @Volatile private var displayDensity = 0f

    @Volatile var enabled = prefs.getBoolean("on", false)
        private set

    fun setEnabled(on: Boolean) {
        enabled = on
        prefs.edit().putBoolean("on", on).apply()
        worker.post { runCatching { store.close() } }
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
            GestureAction.Catch -> Triple("twofingers", 0f, 0f)
            GestureAction.ScrollEnd -> Triple("scrollend", 0f, 0f)
            is GestureAction.Flick -> Triple("fling", 0f, a.vy)
            is GestureAction.DragMove -> Triple("dragmove", a.dx, a.dy)
            GestureAction.LeftClick -> Triple("click", 0f, 0f)
            GestureAction.RightClick -> Triple("rightclick", 0f, 0f)
            GestureAction.DragStart -> Triple("dragstart", 0f, 0f)
            GestureAction.DragEnd -> Triple("dragend", 0f, 0f)
            is GestureAction.Spread -> Triple(if (a.open) "spread" else "unspread", 0f, 0f)
        }
        write(listOf("a,$timeMs,$name,${r(v1)},${r(v2)},${r(at.x)},${r(at.y)}"))
    }

    /** Something Topcase itself showed or did, by name, and what came of it where that can differ. */
    fun note(name: String, asked: Int = 0, got: Int = 0) {
        if (enabled) write(listOf("a,${SystemClock.uptimeMillis()},$name,$asked,$got,-1,-1"))
    }

    // ---- the menu ----

    /** [done] runs on the main thread, as for the others here. */
    fun size(done: (Long) -> Unit) = onWorker({ store.flush(); store.bytes() }, 0L, done)

    fun delete(done: () -> Unit) = onWorker({
        store.delete(); shareDir.deleteRecursively()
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

    companion object {
        private const val FLUSH_MS = 5000L

        @Volatile private var instance: UsageRecorder? = null

        fun get(context: Context): UsageRecorder = instance ?: synchronized(this) {
            instance ?: UsageRecorder(context.applicationContext).also { instance = it }
        }
    }
}
