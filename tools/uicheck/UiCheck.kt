package com.omarchehab.topcase
import android.graphics.*
import android.os.Looper
import android.view.*
import android.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.Duration
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiCheck {
    /** Only the trackpad looks like one: the plate is where the finger moves the pointer, and a list has neither it nor the light. */
    private fun onlyThePadIsAPad(gap: Boolean) {
        sixApps()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        repeat(8) { Thread.sleep(40); idle(40) }
        val plate = all(root).filterIsInstance<Plate>().single()
        fun drawn() = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
        fun at() = drawn().let { Plate::class.java.getDeclaredField("at").apply { isAccessible = true }.get(plate) as RectF }
        /** Whether a finger moving here leaves light behind. */
        fun lights(x: Float, y: Float): Boolean {
            val t = android.os.SystemClock.uptimeMillis(); val before = drawn()
            root.dispatchTouchEvent(MotionEvent.obtain(t, t, 0, x, y, 0)); for (i in 1..5) root.dispatchTouchEvent(MotionEvent.obtain(t, t + i * 16, 2, x, y - i * 20, 0)); idle(120)
            root.dispatchTouchEvent(MotionEvent.obtain(t, t + 96, 2, x, y - 101, 0)); idle(400)
            val lit = !before.sameAs(drawn()); root.dispatchTouchEvent(MotionEvent.obtain(t, t + 120, 3, x, y - 101, 0)); idle(900); return lit
        }
        for (p in com.omarchehab.topcase.core.Panel.entries) {
            show(a, p); idle(900); val r = at(); val panel = all(root).first { it.isShown && it.javaClass.simpleName == if (p.name == "DOCK") "DockPanel" else "KeyboardPanel" }
            assertTrue("$p $r", r.height() > 100 && r.left > 0 && r.right < root.width)
            if (p.name == "DOCK" || !gap) assertTrue("$p $r over ${panel.top}", r.bottom < panel.top) else assertTrue(r.left > root.width / 5 && r.right < root.width * 4 / 5)
        }
        val mid = at().let { it.centerX() to it.centerY() + 60 }
        svc.clearDraft(); idle(5000); assertTrue(lights(mid.first, mid.second))
        idle(5000) // the buttons that stroke left around it are gone
        if (gap) assertFalse("above the keys", lights(root.width * 0.15f, at().top + 30))
        for (list in all(root).filterIsInstance<Finder>()) {
            if (list is ClipList) svc.clips.add("lemon cake")
            list.open(); idle(900)
            if (list is ClipList) { // a strip, with trackpad below it
                assertTrue("${at()}", at().top >= list.bottom && at().height() > 100); assertTrue(lights(at().centerX(), at().centerY() + 60)); list.type('l'); idle(50)
                var i = 0; while (list.compact && i < 20) { svc.clips.add("lemon cake ${++i}"); idle(50) }; assertFalse(list.compact) // too many for a strip, too few to scroll
            }
            // the ground beside its rows, which light up themselves
            val last = all(list).lastOrNull { it is TextView && it.isShown && it.text.toString() == "lemon cake" }?.let { IntArray(2).also(it::getLocationInWindow)[1] + it.height + 160f }
            assertFalse(list.javaClass.simpleName, lights(mid.first, last ?: mid.second)); list.close(); idle(900)
        }
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun padPortrait() = onlyThePadIsAPad(gap = false)
    @Test @Config(qualifiers = "w923dp-h411dp-land-420dpi") fun padLandscape() = onlyThePadIsAPad(gap = true)
    /** A finger creeping along during a drag moves the held touch in whole px, each piece starting where the last one ended. */
    @Test fun dragCreepsInWholePixels() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get(); val shadow = Shadows.shadowOf(svc); var cancelled = 0
        val sink = AccessibilityInputSink(svc, PointerOverlay(svc)) { cancelled++ }; sink.setDisplayBounds(2560f, 1902f, 1.6f)
        fun ends(i: Int) = shadow.gesturesDispatched[i].description().getStroke(0).path.let { PathMeasure(it, false) }.let { m -> listOf(0f, m.length).map { d -> FloatArray(2).also { p -> m.getPosTan(d, p, null) }.toList() } }
        sink.grab(3, 1712.9f, 914.8f)
        for (i in 1..40) { sink.movePointer(3, 1712.9f - i * 0.3f, 914.8f + i * 0.1f); shadow.gesturesDispatched.last().let { it.callback()!!.onCompleted(it.description()) } }
        val n = shadow.gesturesDispatched.size; assertTrue(n > 40)
        for (i in 1 until n) {
            val (from, to) = ends(i); assertEquals(ends(i - 1)[1], from); assertNotEquals(from, to)
            assertTrue("$to", to.all { it == Math.round(it).toFloat() }); assertTrue(shadow.gesturesDispatched[i].description().getStroke(0).willContinue())
        }
        assertEquals(1701f, ends(n - 1)[1][0], 1f); assertEquals(0, cancelled)
        shadow.gesturesDispatched.last().let { it.callback()!!.onCancelled(it.description()) }; assertEquals(1, cancelled)
        // taken away by Android, it goes on from there, or clicks nothing
        val last = ends(n - 1)[1]; sink.movePointer(3, 1690f, 920f); assertEquals(n + 1, shadow.gesturesDispatched.size); assertEquals(last[0], ends(n)[0][0], 2f)
        shadow.gesturesDispatched.last().let { it.callback()!!.onCancelled(it.description()) }; sink.drop(1690f, 920f); assertEquals(n + 1, shadow.gesturesDispatched.size)
        // the monitor goes in the middle of one: what is still to be heard of it is nothing to the next monitor, where a tap is a tap
        sink.grab(3, 100f, 100f); sink.movePointer(3, 110f, 100f); val gone = shadow.gesturesDispatched.last(); sink.reset()
        gone.callback()!!.onCompleted(gone.description()); gone.callback()!!.onCancelled(gone.description()); assertEquals(n + 2, shadow.gesturesDispatched.size); assertEquals(2, cancelled)
        sink.grab(4, 50f, 50f); sink.drop(50f, 50f); assertEquals(n + 3, shadow.gesturesDispatched.size); assertFalse(shadow.gesturesDispatched.last().description().getStroke(0).willContinue())
    }
    /** Turned on with the clipboard open, it shows what was copied before and what is copied next. */
    /** "Back" as Android 16 sends it, to what was registered, and not by calling onBackPressed. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun backIsRegistered() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get(); val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val menu = all(root).filterIsInstance<Popover>().last { it !is Consent }
        fun back(): android.window.OnBackInvokedCallback {
            val d = root.viewRootImplDispatcher()
            return d.javaClass.getDeclaredMethod("getTopCallback").apply { isAccessible = true }.invoke(d) as android.window.OnBackInvokedCallback
        }
        all(root).first { it.contentDescription == "Menu" }.performClick(); repeat(8) { Thread.sleep(30); idle(40) }; assertTrue(menu.isOpen)
        back().onBackInvoked(); assertFalse(menu.isOpen); assertFalse(a.isFinishing)
    }

    private fun View.viewRootImplDispatcher(): Any {
        val r = View::class.java.getDeclaredMethod("getViewRootImpl").apply { isAccessible = true }.invoke(this)!!
        return r.javaClass.getDeclaredMethod("getOnBackInvokedDispatcher").apply { isAccessible = true }.invoke(r)!!
    }

    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun clipsOpenBeforeTheService() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val list = all(a.findViewById<ViewGroup>(android.R.id.content)).filterIsInstance<ClipList>().single(); list.open(); idle(900)
        fun has(s: String) = all(list).any { it.isShown && (it as? TextView)?.text?.toString() == s }
        val svc = Robolectric.buildService(TopcaseService::class.java).get(); svc.clips.add("Gate B12"); assertFalse(has("Gate B12"))
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600); assertTrue(has("Gate B12"))
        svc.clips.add("Gate C3"); idle(50); assertTrue(has("Gate C3"))
        MainActivity::class.java.getDeclaredMethod("onPause").apply { isAccessible = true }.invoke(a); assertNull(svc.front)
    }
    /** A click right after a drop comes when that is over, and what ended without having begun touches nothing. */
    @Test fun aDropIsNotCutShort() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get(); val shadow = Shadows.shadowOf(svc); val sent = shadow.gesturesDispatched
        val sink = AccessibilityInputSink(svc, PointerOverlay(svc)); sink.setDisplayBounds(2560f, 1902f, 1.6f)
        fun done(i: Int = sent.size - 1) = sent[i].let { it.callback()!!.onCompleted(it.description()) }
        fun ms(i: Int) = sent[i].description().getStroke(0).duration
        sink.drop(50f, 50f); sink.scrollEnd(); assertEquals(0, sent.size); assertFalse(sink.busy)
        sink.grab(3, 100f, 100f); assertEquals(0, sent.size); sink.movePointer(3, 300f, 100f); done(); sink.drop(300f, 100f); sink.click(3, 300f, 100f, true); sink.scroll(3, 300f, 100f, 0f, 90f)
        assertEquals("held, and on its way", 2, sent.size); done(); assertEquals("the lift", 3, sent.size); assertFalse(sent[2].description().getStroke(0).willContinue()); done(2); assertEquals("the click, and nothing in its way", 4, sent.size); assertEquals(40L, ms(3))
        // a right click is busy until it is over, and an answer to what is long gone changes nothing
        sink.reset(); val n = sent.size; sink.click(3, 5f, 5f, false); assertTrue(sink.busy); done(0); done(2); assertTrue(sink.busy); done(n); assertFalse(sink.busy)
    }
    /** Android 16's title bar: two parts offer the same three actions, do them, and answer false. */
    @Test fun windowButtonsActOnce() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        val done = mutableListOf<String>(); var drags = 0
        fun node(clickable: Boolean) = android.view.accessibility.AccessibilityNodeInfo.obtain().apply {
            packageName = "com.android.systemui"; isClickable = clickable; isLongClickable = clickable; isVisibleToUser = true
            val names = mapOf(0x7f0a0001 to "Resize app window left", 0x7f0a0002 to "Resize app window right", 0x7f0a0003 to "Maximize or restore window size")
            for ((id, label) in names) addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(id, label))
            Shadows.shadowOf(this).setOnPerformActionListener { id, _ -> done += names[id] ?: "click"; false }
        }
        fun window(id: Int, bottom: Int, root: android.view.accessibility.AccessibilityNodeInfo) = android.view.accessibility.AccessibilityWindowInfo.obtain().also {
            Shadows.shadowOf(it).apply { setId(id); setRoot(root); setBoundsInScreen(android.graphics.Rect(383, 133, 2225, bottom)) }
        }
        val bar = node(false); Shadows.shadowOf(bar).addChild(node(true))
        val mail = android.view.accessibility.AccessibilityNodeInfo.obtain().apply { packageName = "app.mail" }
        Shadows.shadowOf(svc).setWindowsOnDisplay(3, listOf(window(1, 208, bar), window(2, 1503, mail)))
        val windows = DesktopWindows(svc, { _, _, _, _, _, _, _, _ -> drags++ }, { it.run() }, { emptyList() })
        val monitor = com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1902, false)
        for ((place, name) in listOf("CENTER" to "Maximize or restore window size", "LEFT" to "Resize app window left", "RIGHT" to "Resize app window right")) {
            done.clear(); val found = windows.place(monitor, com.omarchehab.topcase.core.Place.valueOf(place)); assertEquals(listOf(name), done); assertTrue(found); DesktopWindows::class.java.getDeclaredField("move").apply { isAccessible = true }.set(windows, null)
        }
        assertEquals(0, drags)
        // the close button is the one after maximize, as Android reports them
        fun button(name: String, left: Int, holds: Boolean) = android.view.accessibility.AccessibilityNodeInfo.obtain().apply {
            isClickable = true; isLongClickable = holds; setBoundsInScreen(android.graphics.Rect(left, 134, left + 76, 210))
            Shadows.shadowOf(this).setOnPerformActionListener { _, _ -> done += name; false }
        }
        val real = android.view.accessibility.AccessibilityNodeInfo.obtain().apply { packageName = "com.android.systemui" }
        for (b in listOf(button("close", 2136, false), button("app", 402, false), button("maximize", 2047, true), button("minimize", 1958, false))) Shadows.shadowOf(real).addChild(b)
        Shadows.shadowOf(svc).setWindowsOnDisplay(3, listOf(window(1, 210, real), window(2, 1503, mail)))
        done.clear(); assertFalse(windows.close(3, "app.notes")); assertTrue(done.isEmpty()); assertTrue(windows.close(3, "app.mail")); assertEquals(listOf("close"), done)
    }
    /** Pressed again, the window buttons drag the window's corners to the next width, as Android lets them. */
    @Test fun windowButtonsCycle() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        val monitor = com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1902, false)
        val full = Rect(0, 38, 2560, 1813); var mail = Rect(504, 335, 2347, 1705); var chat: Rect? = null
        var min = 600; var snaps = 0; var drags = 0; var whole = true; var stuck = false; val steps = mutableListOf<Pair<Int, Int>>()
        fun show() {
            fun window(id: Int, app: String, r: Rect) = android.view.accessibility.AccessibilityWindowInfo.obtain().also {
                val root = android.view.accessibility.AccessibilityNodeInfo.obtain().apply { packageName = app }
                if (id == 1) {
                    val names = listOf("Resize app window left", "Resize app window right", "Maximize or restore window size")
                    names.forEachIndexed { i, n -> root.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x7f0a0001 + i, n)) }
                    Shadows.shadowOf(root).setOnPerformActionListener { a, _ ->
                        snaps++; mail = when (a) { 0x7f0a0001 -> Rect(0, 38, 1280, 1813); 0x7f0a0002 -> Rect(1280, 38, 2560, 1813); else -> Rect(full) }; show(); false
                    }
                }
                Shadows.shadowOf(it).apply { setId(id); setRoot(root); setBoundsInScreen(r) }
            }
            fun both(id: Int, app: String, r: Rect) = listOf(window(id, "com.android.systemui", Rect(r.left, r.top, r.right, r.top + 75)), window(id + 1, app, r))
            Shadows.shadowOf(svc).setWindowsOnDisplay(3, both(1, "mail", mail) + chat?.let { both(3, "chat", it) }.orEmpty())
        }
        show()
        val windows = DesktopWindows(svc, { _, x1, y1, x2, y2, _, _, done ->
            drags++
            assertTrue("in a bottom corner", y1 > mail.bottom - 35 && y1 < mail.bottom && y1 == y2 && minOf(x1 - mail.left, mail.right - x1) in 1f..35f)
            val by = if (stuck && mail != full) 0 else (x2 - x1).toInt()
            if (x1 - mail.left < 35) mail = Rect(minOf(mail.left + by, mail.right - min), 38, mail.right, 1813) else mail = Rect(mail.left, 38, maxOf(mail.right + by, mail.left + min), 1813)
            show(); done(whole)
        }, { it.run() }, { emptyList() }) { _, asked, got -> steps += asked to got }
        fun press(p: String) { assertTrue(windows.place(monitor, com.omarchehab.topcase.core.Place.valueOf(p))) }
        fun go(p: String): Pair<Int, Int> { press(p); repeat(80) { idle(60) }; return mail.left to mail.right }
        assertEquals(listOf(0 to 1280, 0 to 853, 0 to 1706, 0 to 1280), List(4) { go("LEFT") })
        assertEquals(listOf(1280 to 2560, 1707 to 2560, 854 to 2560, 1280 to 2560), List(4) { go("RIGHT") })
        assertEquals(listOf(0 to 2560, 427 to 2133, 853 to 1707, 0 to 2560), List(4) { go("CENTER") })
        // two quick presses are two steps
        assertTrue(windows.place(monitor, com.omarchehab.topcase.core.Place.LEFT, 2)); repeat(80) { idle(60) }; assertEquals(0 to 853, mail.left to mail.right)
        // an app that can't get narrower goes on to the next width, in the same press
        min = 1280; mail = Rect(504, 335, 2347, 1705); show(); assertEquals(0 to 1280, go("LEFT")); assertEquals(0 to 1706, go("LEFT")); min = 600
        // beside another window its edge just moves, without a jump over the full screen
        go("LEFT"); chat = Rect(1280, 38, 2560, 1813); show(); snaps = 0; drags = 0
        assertEquals(0 to 853, go("LEFT")); chat = Rect(853, 38, 2560, 1813); show()
        assertEquals(0 to 1706, go("LEFT")); assertEquals(0 to 2, snaps to drags)
        // joined so that its edge doesn't give, it is parted first
        go("LEFT"); chat = Rect(1280, 38, 2560, 1813); stuck = true; show(); snaps = 0; drags = 0
        steps.clear(); assertEquals(0 to 853, go("LEFT")); assertEquals(1 to 2, snaps to drags)
        assertEquals("every step is told, the one over the full screen too", listOf(33 to 50, 33 to 100, 33 to 33), steps); stuck = false; chat = null; show()
        // a drag cut short is followed by one more, for what is left to do, and then it ends
        go("CENTER"); whole = false; drags = 0; assertEquals(427 to 2133, go("CENTER")); assertEquals(2, drags); assertEquals(67 to 0, steps.last()); whole = true
    }
    /** A narrated recording of 1.21, replayed: what lies behind isn't reported, and a window's place comes late. */
    @Test fun windowButtonsKnowTheNeighbors() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        val monitor = com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1902, false)
        val clock = android.os.Handler(Looper.getMainLooper())
        val desk = LinkedHashMap<String, Rect>() // front first
        val open = com.omarchehab.topcase.core.OpenApps(); var drags = 0; var snaps = 0; var min = 600
        fun show(late: Rect? = null) {
            val front = desk.keys.first(); val seen = if (desk[front]!!.width() == 2560 && late == null) listOf(front) else desk.keys.toList()
            fun window(id: Int, app: String, r: Rect) = android.view.accessibility.AccessibilityWindowInfo.obtain().also {
                val root = android.view.accessibility.AccessibilityNodeInfo.obtain().apply { packageName = app }
                if (id % 2 == 1 && id == front.hashCode() * 2 + 1) {
                    listOf("Resize app window left", "Resize app window right", "Maximize or restore window size").forEachIndexed { i, n -> root.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x7f0a0001 + i, n)) }
                    Shadows.shadowOf(root).setOnPerformActionListener { a, _ ->
                        snaps++; desk[front] = when (a) { 0x7f0a0001 -> Rect(0, 38, 1280, 1813); 0x7f0a0002 -> Rect(1280, 38, 2560, 1813); else -> Rect(0, 38, 2560, 1813) }; show(); false
                    }
                }
                Shadows.shadowOf(it).apply { setId(id); setRoot(root); setBoundsInScreen(r) }
            }
            Shadows.shadowOf(svc).setWindowsOnDisplay(3, seen.flatMap { app ->
                val r = if (app == front && late != null) late else desk[app]!!; val id = app.hashCode() * 2
                listOf(window(id + 1, "com.android.systemui", Rect(r.left, r.top, r.right, r.top + 75)), window(id, app, r))
            })
            open.see(seen.map { val r = desk[it]!!; com.omarchehab.topcase.core.DeskWindow(it.hashCode() * 2, it, r.left, r.top, r.right, r.bottom) })
        }
        fun open(app: String) { val others = LinkedHashMap(desk).apply { remove(app) }; desk.clear(); desk[app] = Rect(0, 38, 2560, 1813); desk.putAll(others); show() }
        val windows = DesktopWindows(svc, { _, x1, _, x2, _, _, _, done ->
            drags++
            val was = desk.values.first(); val by = (x2 - x1).toInt()
            val now = if (x1 - was.left < 35) Rect(minOf(was.left + by, was.right - min), 38, was.right, 1813) else Rect(was.left, 38, maxOf(was.right + by, was.left + min), 1813)
            desk[desk.keys.first()] = now
            show(Rect((was.left + now.left * 5) / 6, 38, (was.right + now.right * 5) / 6, 1813)); clock.postDelayed({ show() }, 200); done(true)
        }, { it.run() }, { open.behind(it) })
        fun go(p: String): List<Int> { drags = 0; snaps = 0; assertTrue(windows.place(monitor, com.omarchehab.topcase.core.Place.valueOf(p))); repeat(80) { idle(60) }; return desk.values.first().let { listOf(it.left, it.right, snaps, drags) } }
        desk["chat"] = Rect(0, 38, 858, 1813); show()
        open("code"); assertEquals("the room beside a third", listOf(854, 2560, 1, 1), go("RIGHT"))
        open("chat"); assertEquals("and the other way round", listOf(0, 853, 1, 1), go("LEFT"))
        desk.clear(); desk["code"] = Rect(1707, 38, 2560, 1813); desk["chat"] = Rect(0, 38, 858, 1813); show()
        open("terminal"); assertEquals("between the two, each edge once", listOf(858, 1707, 0, 2), go("CENTER"))
        assertEquals(listOf(0, 2560, 1, 0), go("CENTER")); assertEquals(listOf(858, 1707, 0, 2), go("CENTER"))
        // too wide for the room, it lies over one side only, and the next press still leads on
        go("CENTER"); min = 1000; assertEquals(listOf(858, 1858, 0, 2), go("CENTER")); assertEquals(2560, go("CENTER")[1])
        // alone it is in the middle, where each edge goes by the other: by where that is, not by where it was said to be
        min = 600; desk.clear(); open.clear(); open("terminal"); assertEquals(listOf(427, 2133, 0, 2), go("CENTER")); assertEquals(listOf(853, 1707, 0, 2), go("CENTER"))
    }
    /** Icon, window button, icon, window button, without waiting: each window button is for the icon before it. */
    @Test fun theDeskIsSetInOrder() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get(); plug(svc); monitor(svc, 3)
        val desk = LinkedHashMap<String, Rect>(); val did = mutableListOf<String>(); val said = mutableListOf<Boolean>()
        fun show() {
            fun window(id: Int, app: String, r: Rect, of: String? = null) = android.view.accessibility.AccessibilityWindowInfo.obtain().also {
                val root = android.view.accessibility.AccessibilityNodeInfo.obtain().apply { packageName = app }
                if (of != null) {
                    listOf("Resize app window left", "Resize app window right", "Maximize or restore window size").forEachIndexed { i, n -> root.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x7f0a0001 + i, n)) }
                    Shadows.shadowOf(root).setOnPerformActionListener { a, _ -> if (a == 0x7f0a0001) { desk[of] = Rect(0, 38, 1280, 1400); did += "$of left" } else { desk[of] = Rect(1280, 38, 2560, 1400); did += "$of right" }; show(); false }
                }
                Shadows.shadowOf(it).apply { setId(id); setRoot(root); setBoundsInScreen(r) }
            }
            Shadows.shadowOf(svc).setWindowsOnDisplay(3, desk.entries.reversed().flatMap { (app, r) -> val id = app.hashCode() * 2; listOf(window(id + 1, "com.android.systemui", Rect(r.left, r.top, r.right, r.top + 75), app), window(id, app, r)) })
        }
        fun opens() = Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.component?.packageName?.also { did += "$it opens" }
        fun pass(n: Int) = repeat(n) { Thread.sleep(3); idle(60) }
        assertTrue(svc.openApp("app.chat/.Main")); svc.placeWindow(com.omarchehab.topcase.core.Place.LEFT) { said += it }
        assertTrue(svc.openApp("app.code/.Main")); svc.placeWindow(com.omarchehab.topcase.core.Place.RIGHT) { said += it }
        assertEquals("app.chat", opens()); pass(5); assertNull(opens()); assertEquals(emptyList<Boolean>(), said)
        desk["app.chat"] = Rect(0, 38, 2560, 1400); show(); pass(30); assertEquals("app.code", opens())
        desk["app.code"] = Rect(0, 38, 2560, 1400); show(); pass(30)
        assertEquals(listOf("app.chat opens", "app.chat left", "app.code opens", "app.code right"), did); assertEquals(listOf(true, true), said)
        // the monitor goes while a press waits: it is answered, and nothing is left for the next one
        said.clear(); svc.openApp("app.mail/.Main"); svc.placeWindow(com.omarchehab.topcase.core.Place.LEFT) { said += it }; opens(); monitor(svc, -1); pass(5); assertEquals(listOf(false), said); assertFalse(svc.openApp("app.chat/.Main"))
    }
    /**
     * Android 16 as its source has it: what it puts at a side itself it keeps beside the other one, with a bar between them. The
     * bar takes a drag only from where it has passed the slop. A corner dragged parts them.
     */
    @Test fun windowButtonsKeepThePair() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        val monitor = com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1902, false)
        val desk = LinkedHashMap<String, Rect>(); val kept = HashMap<Boolean, String>() // at the left, or not
        var seam = 1280; var min = 600; var joins = true; var raises = true; var tugs = 0; var corners = 0; var snaps = 0; var lost = 0
        val open = com.omarchehab.topcase.core.OpenApps()
        fun pair() = joins && kept.size == 2
        fun front(app: String) { val r = desk.remove(app)!!; val rest = LinkedHashMap(desk); desk.clear(); desk[app] = r; desk.putAll(rest) }
        fun lay() { kept[true]?.let { desk[it] = Rect(0, 38, seam - 10, 1813) }; kept[false]?.let { desk[it] = Rect(seam + 10, 38, 2560, 1813) } }
        fun show() {
            val first = desk.keys.first(); val seen = if (desk[first]!!.width() == 2560) listOf(first) else desk.keys.toList()
            fun window(id: Int, app: String, of: String, r: Rect) = android.view.accessibility.AccessibilityWindowInfo.obtain().also {
                val root = android.view.accessibility.AccessibilityNodeInfo.obtain().apply { packageName = app }
                if (app != of) {
                    listOf("Resize app window left", "Resize app window right", "Maximize or restore window size").forEachIndexed { i, n -> root.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x7f0a0001 + i, n)) }
                    Shadows.shadowOf(root).setOnPerformActionListener { a, _ ->
                        snaps++; val left = a == 0x7f0a0001; kept.values.remove(of)
                        if (a == 0x7f0a0003) desk[of] = Rect(0, 38, 2560, 1813) else { if (!pair() && kept[!left] == null) seam = 1280; kept[left] = of; if (!joins) kept.remove(!left); lay() }
                        if (raises) front(of); show(); false
                    }
                }
                Shadows.shadowOf(it).apply { setId(id); setRoot(root); setBoundsInScreen(r) }
            }
            Shadows.shadowOf(svc).setWindowsOnDisplay(3, seen.flatMap { app -> val r = desk[app]!!; val id = app.hashCode() * 2; listOf(window(id + 1, "com.android.systemui", app, Rect(r.left, r.top, r.right, r.top + 75)), window(id, app, app, r)) })
            open.see(seen.map { val r = desk[it]!!; com.omarchehab.topcase.core.DeskWindow(it.hashCode() * 2, it, r.left, r.top, r.right, r.bottom) })
        }
        fun open(app: String) { desk.remove(app); kept.values.remove(app); desk[app] = Rect(0, 38, 2560, 1813); front(app); show() }
        val windows = DesktopWindows(svc, { _, x1, y1, x2, _, bend, _, done ->
            if (lost > 0) { lost--; done(false) } else {
            val hit = desk.entries.firstOrNull { it.value.contains(x1.toInt(), y1.toInt()) }?.key
            if (pair() && x1.toInt() in seam - 10 until seam + 10) {
                tugs++; assertEquals("by its middle", 925f, y1, 60f); assertTrue("down first, past what Android ignores", bend > 60)
                seam = (seam + (x2 - x1).toInt()).coerceIn(min + 10, 2560 - min - 10); lay()
            } else if (hit == null) Unit // between the two, where nothing is
            else if (y1 < 38 + 75) front(hit) else {
                corners++; assertTrue("never inside an app", y1 > 1813 - 35); val r = desk[hit]!!; val by = (x2 - x1).toInt(); kept.values.remove(hit)
                desk[hit] = if (x1 - r.left < 35) Rect(minOf(r.left + by, r.right - min), 38, r.right, 1813) else Rect(r.left, 38, maxOf(r.right + by, r.left + min), 1813)
            }
            show(); done(true) }
        }, { it.run() }, { open.behind(it) })
        fun go(p: String): String { tugs = 0; corners = 0; snaps = 0; assertTrue(windows.place(monitor, com.omarchehab.topcase.core.Place.valueOf(p))); repeat(120) { idle(60) }; return desk.keys.first() }
        fun at(app: String, left: Int, right: Int) { val r = desk[app]!!; assertEquals("$app $r", left.toFloat(), r.left.toFloat(), 40f); assertEquals("$app $r", right.toFloat(), r.right.toFloat(), 40f) }
        for (r in listOf(true, false)) {
            raises = r; desk.clear(); kept.clear(); open.clear()
            open("chat"); go("LEFT"); go("LEFT"); at("chat", 0, 853) // alone, by its corner
            open("code"); assertEquals("code", go("RIGHT")); at("code", 853, 2560); at("chat", 0, 853); assertTrue("raises $r", pair())
            // from here on the bar does it all, and both fit
            for ((l, x) in listOf(1280 to 1280, 1707 to 1707, 853 to 853)) { assertEquals("code", go("RIGHT")); at("chat", 0, l); at("code", x, 2560); assertTrue(pair()); assertEquals(0, corners + snaps); assertEquals("each in one pull", 1, tugs) }
        }
        // pressed again while it is at its half on the way to a third, that is the third asked for
        desk.clear(); kept.clear(); open.clear(); open("chat"); desk["chat"] = Rect(500, 300, 1900, 1500); show(); assertTrue(windows.place(monitor, com.omarchehab.topcase.core.Place.LEFT, 2)); var n = 0
        while (desk["chat"]!!.right > 1300 && n++ < 50) idle(20); at("chat", 0, 1280); assertTrue(windows.isOnItsWay(com.omarchehab.topcase.core.Place.LEFT)); assertFalse("once", windows.isOnItsWay(com.omarchehab.topcase.core.Place.LEFT)); repeat(120) { idle(60) }; at("chat", 0, 853)
        desk.clear(); kept.clear(); open.clear(); open("chat"); go("LEFT"); go("LEFT"); open("code"); go("RIGHT"); go("RIGHT"); go("RIGHT"); go("RIGHT")
        // a touch that ends a pull doesn't end the move, but two in a row do
        lost = 1; go("RIGHT"); at("code", 1280, 2560); at("chat", 0, 1280); lost = 2; go("RIGHT"); at("code", 1280, 2560); assertEquals(0, lost); go("RIGHT"); go("RIGHT"); at("code", 853, 2560)
        // three side by side: one opened over a pair goes to the middle, and then both make room
        desk.clear(); kept.clear(); open.clear(); open("chat"); go("LEFT"); open("code"); go("RIGHT"); assertTrue(pair())
        open("mail"); go("CENTER"); go("CENTER"); at("mail", 853, 1707)
        front("chat"); show(); go("LEFT"); at("chat", 0, 853); front("code"); show(); go("RIGHT"); at("code", 1707, 2560); at("chat", 0, 853); at("mail", 853, 1707)
        front("mail"); show(); go("CENTER"); at("mail", 0, 2560); go("CENTER"); at("mail", 853, 1707) // full screen and back between them
        desk.clear(); kept.clear(); open.clear(); open("chat"); go("LEFT"); go("LEFT"); open("code"); go("RIGHT")
        // one that can't get narrower goes on to the next width
        min = 1000; go("RIGHT"); at("code", 1280, 2560); go("RIGHT"); assertTrue("${desk["code"]}", desk["code"]!!.width() >= 1000); min = 600
        // where Android joins none, it is tried twice and then left
        joins = false; desk.clear(); kept.clear(); open.clear(); open("chat"); go("LEFT"); go("LEFT"); open("code")
        repeat(2) { go("RIGHT") }; go("RIGHT"); at("code", 1707, 2560)
    }
    /** Whoever had the keys gets them back, and a second tap isn't for what was behind the first. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun keysGoBack() {
        sixApps(); val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600); repeat(8) { Thread.sleep(40); idle(40) }
        fun call(m: String, vararg v: Any) = MainActivity::class.java.declaredMethods.first { it.name == m && it.parameterCount == v.size }.apply { isAccessible = true }.invoke(a, *v)
        fun find(d: String) = all(root).first { it.isShown && (it.contentDescription == d || (it as? Button)?.text?.toString().equals(d, true)) }
        fun press(d: String) { find(d).performClick(); idle(50) }
        fun mid(v: View): Pair<Float, Float> { val p = IntArray(2).also(v::getLocationInWindow); return p[0] + v.width / 2f to p[1] + v.height / 2f }
        fun tap(p: Pair<Float, Float>) { val t = android.os.SystemClock.uptimeMillis(); for (act in 0..1) root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, p.first, p.second, 0)); idle(60) }
        fun takes() = a.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0
        val monitor = TopcaseService.State(com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1440, false)); call("renderState", monitor)
        TopcaseService::class.java.getDeclaredField("displayManager").apply { isAccessible = true }.set(svc, a.getSystemService(android.hardware.display.DisplayManager::class.java))
        val second = org.robolectric.shadows.ShadowDisplayManager.addDisplay("w2560dp-h1440dp"); monitor(svc, second); plug(svc)
        (TopcaseService::class.java.getDeclaredField("pointer").apply { isAccessible = true }.get(svc) as com.omarchehab.topcase.core.PointerController).setBounds(second, com.omarchehab.topcase.core.Bounds(2560f, 1440f))
        // after a call, or a look at something else on the phone
        call("focus", com.omarchehab.topcase.core.Focus.Event.Taken); call("onPause"); assertTrue(takes()); call("onResume"); a.onWindowFocusChanged(true); assertFalse(takes())
        // a list over the whole trackpad can be left with Android's back gesture, which only a window with the keys gets
        all(root).filterIsInstance<DockPanel>().single().appList.open(); idle(400); assertFalse(root.padInView); assertTrue(takes()); a.onWindowFocusChanged(true); assertTrue(takes()); press("Back"); idle(400); assertFalse(takes())
        // also when a window of the monitor got the keys meanwhile
        all(root).filterIsInstance<DockPanel>().single().appList.open(); idle(400); call("focus", com.omarchehab.topcase.core.Focus.Event.Taken); assertTrue(takes()); press("Back"); idle(400); assertFalse(takes())
        // a finger at work on the draft keeps them, until it is cleared, left, or a click sends it off
        for (leave in listOf<() -> Unit>({ svc.clearDraft() }, { svc.act(com.omarchehab.topcase.core.KeyAct.LEAVE_DRAFT, com.omarchehab.topcase.core.Key.Press(111)) })) {
            svc.useDraft(); svc.changeDraft(com.omarchehab.topcase.core.TextEdit("hi")); assertFalse(takes())
            val card = all(root).filterIsInstance<DraftCard>().single(); val box = all(card).filterIsInstance<EditText>().first(); for (act in 0..1) box.dispatchTouchEvent(MotionEvent.obtain(0, 0, act, 5f, 5f, 0)); idle(20); assertTrue(takes())
            leave(); idle(50); assertFalse(takes())
        }
        svc.clearDraft(); idle(900); monitor(svc, -1)
        // why not stands where the name does
        for (i in 1..6) svc.clips.add("clip $i")
        val list = all(root).filterIsInstance<ClipList>().single(); press("Clipboard"); idle(700)
        val words = all(list).filterIsInstance<EditText>().single(); press("Control"); press("C"); assertEquals("Nothing selected", words.hint.toString()); shot(root, "told-in-field"); idle(4100); assertEquals("Clipboard", words.hint.toString())
        // the fan offers what the row does
        val fan = all(root).filterIsInstance<Fan>().single(); val offered = Fan::class.java.getDeclaredField("buttons").apply { isAccessible = true }.get(fan) as () -> List<Fan.Button>
        assertEquals(listOf("Clipboard", "Dock", "Dictate"), offered().map { it.label })
        // one deleted after the other
        fun number() = all(list).filterIsInstance<TextView>().first { it.isShown && " / " in it.text }.text.toString()
        press("↓"); press("↓"); assertEquals("3 / 6", number()); list.lose { svc.delete("clip 4") }; assertEquals("3 / 5", number()); assertFalse("clip 4" in svc.clips.items)
        // one that comes while a finger is on the row doesn't lose the tap
        press("↑"); press("↑"); val row = mid(all(list).first { it.isShown && it is TextView && it.text.toString() == "clip 6" }); val t = android.os.SystemClock.uptimeMillis()
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, 0, row.first, row.second, 0)); svc.clips.add("clip 7"); root.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, 1, row.first, row.second, 0)); idle(60)
        assertEquals("clip 6", svc.draft.text); assertFalse(list.isOpen)
        // the same tap again is for nothing
        var frames = 0; val pad = root.pad as TrackpadView; val real = pad.onPadFrame; pad.onPadFrame = { frames++; real?.invoke(it) }
        tap(row); assertEquals(0, frames); idle(400); tap(row); assertEquals(2, frames); svc.clearDraft()
        // Enter pastes, and Enter again is Enter, though the Dock is back
        press("Clipboard"); idle(700); val enter = mid(find("Enter")); tap(enter); assertEquals("clip 6", svc.draft.text); tap(enter); assertEquals("clip 6\n", svc.draft.text); svc.clearDraft()
    }
    /** After a symbol and a space the letters are back, after a number they aren't, and a capital goes with the caret. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun lettersComeBack() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun has(d: String) = all(root).any { it.isShown && it is KeyButton && (it.contentDescription == d || it.text.toString().equals(d, true)) }
        fun press(vararg ds: String) { for (d in ds) { all(root).first { it.isShown && (it.contentDescription == d || it is Button && it.text.toString().equals(d, true)) }.performClick(); idle(50) } }
        press("Keyboard"); idle(700); press("?123", "4", "Space"); assertFalse(has("q")); press("(", "2", "Space"); assertTrue(has("q")); assertEquals("4 (2 ", svc.draft.text)
        press("?123", "-", "Enter"); assertTrue(has("q")); svc.clearDraft()
        // and the keyboard comes up with letters, also after a search left on symbols over the Dock
        press("Dock"); idle(900); press("Applications"); idle(900); press("?123"); assertFalse(has("q")); press("Back"); idle(900); press("Keyboard"); idle(900); assertTrue(has("q"))
        press("?123", "Dock"); idle(900); press("Keyboard"); idle(900); assertTrue(has("q"))
        fun letter() = all(root).first { it.isShown && it is KeyButton && it.text.toString().equals("e", true) }.let { (it as KeyButton).text.toString() }
        press("h", "i", ".", "Space"); idle(200); assertEquals("E", letter()); press("←", "←", "←"); idle(200); assertEquals("e", letter())
    }
    /** Nothing is silent: a key with nothing to do is refused, and the words that say "tap" are on what takes it. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi", fontScale = 1.5f) fun nothingIsSilent() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val opened = Shadows.shadowOf(RuntimeEnvironment.getApplication()); while (opened.nextStartedActivity != null) Unit
        fun stroke(by: Float) { val t = android.os.SystemClock.uptimeMillis(); val x = root.width / 2f; val y = root.height * 0.3f; root.dispatchTouchEvent(MotionEvent.obtain(t, t, 0, x, y, 0)); root.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, 2, x + by, y, 0)); root.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, 1, x + by, y, 0)); idle(50) }
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        stroke(200f); assertNull(opened.nextStartedActivity); stroke(2f); assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, opened.nextStartedActivity.action)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        for (c in listOf("lemon cake", "lemon tart", "plum")) svc.clips.add(c)
        val list = all(root).filterIsInstance<ClipList>().single(); list.open(); idle(900)
        for (k in all(root).filterIsInstance<KeyButton>().filter { it.isShown && it.text.isNotEmpty() }) assertTrue("${k.text} fits", k.layout.height <= k.height)
        fun refused(code: Int) = !list.press(code, false)
        val k = android.view.KeyEvent.KEYCODE_DPAD_UP; val down = android.view.KeyEvent.KEYCODE_DPAD_DOWN; val del = android.view.KeyEvent.KEYCODE_DEL
        assertEquals(listOf(true, false, false, true, true), listOf(k, down, down, down, del).map(::refused))
        "lemon".forEach(list::type); idle(50); shot(root, "lit-clip")
        val rows = all(list).filterIsInstance<TextView>().filter { it.isShown && it.text.toString().startsWith("lemon ") }; assertEquals(listOf(Look.TEXT, Look.MUTED), rows.map { it.currentTextColor })
        assertFalse(refused(del)); assertFalse(list.moveCaret(true)); assertTrue(list.moveCaret(false))
    }
    /** A search is a text field like any other: Control with A, C, X, V and Z, a caret to move, and a finger to select with. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun searchesAreTextFields() {
        sixApps(); val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600); repeat(8) { Thread.sleep(40); idle(40) }
        fun press(vararg ds: String) { for (d in ds) { all(root).first { it.isShown && it is KeyButton && (it.contentDescription == d || it.text.toString().equals(d, true)) }.performClick(); idle(50) } }
        for (f in all(root).filterIsInstance<Finder>()) {
            val which = f.javaClass.simpleName; svc.clips.add("from before"); f.open(); idle(900)
            val words = all(f).filterIsInstance<EditText>().single(); fun says() = words.text.toString()
            press("a", "b", "c", "Control", "a"); assertEquals(which, 0 to 3, words.selectionStart to words.selectionEnd)
            press("Control", "c"); assertEquals(which, "abc", svc.clips.items.first()); assertEquals("abc", says()); shot(root, "$which-selected")
            press("x"); assertEquals(which, "x", says()); press("Control", "z"); assertEquals(which, "abc", says())
            press("Control", "a", "Control", "x"); assertEquals(which, "", says()); assertTrue(which, f.isOpen)
            press("y"); press("Control", "v"); assertEquals(which, "yabc", says()); assertTrue(which, f.isOpen); assertTrue(svc.draft.isEmpty)
            if (f is ClipList) { press("←", "←", "d"); assertEquals("yadbc", says()); press("Backspace"); assertEquals("yabc", says()) }
            // a finger held on it
            val at = IntArray(2).also(words::getLocationInWindow); val t = android.os.SystemClock.uptimeMillis(); val x = at[0] + words.totalPaddingLeft + 20f; val y = at[1] + words.height / 2f
            press("Control", "a"); press("w", "o", "r", "d"); assertEquals(which, "word", says())
            root.dispatchTouchEvent(MotionEvent.obtain(t, t, 0, x, y, 0)); idle(700); root.dispatchTouchEvent(MotionEvent.obtain(t, t + 700, 1, x, y, 0)); idle(300)
            assertEquals(which, 0 to 4, words.selectionStart to words.selectionEnd); assertTrue(which, f.isOpen && f.typing)
            press("Backspace"); assertEquals(which, "", says()); press("Escape"); idle(900); assertFalse(which, f.isOpen)
        }
    }
    /** The draft comes along into a search, and is still there unless it has served. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun draftComesAlong() {
        sixApps(); val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); monitor(svc, 3); plug(svc); TopcaseService::class.java.getDeclaredField("displayManager").apply { isAccessible = true }.set(svc, a.getSystemService(android.hardware.display.DisplayManager::class.java)); idle(1600); repeat(8) { Thread.sleep(40); idle(40) }
        val apps = all(root).filterIsInstance<AppList>().single(); val clips = all(root).filterIsInstance<ClipList>().single()
        fun says(f: Finder) = all(f).filterIsInstance<EditText>().single()
        fun draft(s: String) { svc.clearDraft(); svc.useDraft(); svc.changeDraft(com.omarchehab.topcase.core.TextEdit(s)); idle(50) }
        val names = "abcdef".map { c -> "$c" }
        fun tiles() = all(apps).filter { it.isShown && it.contentDescription in names }
        listOf("first one", "second two").forEach(svc.clips::add)
        // a message that finds nothing: it is there, all apps are too, and typing replaces it
        draft("See you\nat noon"); apps.open(); idle(900); assertEquals("See you at noon", says(apps).text.toString()); assertEquals(0 to 15, says(apps).selectionStart to says(apps).selectionEnd)
        assertTrue("seen to be selected", says(apps).isFocused); assertEquals(6, tiles().size); shot(root, "draft-along"); assertFalse("nothing to take", apps.press(android.view.KeyEvent.KEYCODE_ENTER, false))
        apps.type('b'); idle(50); assertEquals("b", says(apps).text.toString()); assertEquals(listOf("b"), tiles().map { it.contentDescription })
        tiles().single().performClick(); idle(900); assertFalse(apps.isOpen); assertEquals("See you\nat noon", svc.draft.text)
        // closed again, or erased there, it is still the draft
        apps.open(); idle(900); apps.press(android.view.KeyEvent.KEYCODE_DEL, false); assertEquals("", says(apps).text.toString()); apps.close(); idle(900); assertEquals("See you\nat noon", svc.draft.text)
        assertTrue(all(root).filterIsInstance<DraftCard>().single().isShown)
        // what finds the app has served
        draft("c"); apps.open(); idle(900); assertEquals(listOf("c"), tiles().map { it.contentDescription }); assertTrue(apps.press(android.view.KeyEvent.KEYCODE_ENTER, false)); idle(900); assertFalse(apps.isOpen); assertEquals("", svc.draft.text)
        // the same with clips: one that isn't found joins the draft, one that is found goes alone
        draft("Meet at "); clips.open(); idle(900); assertEquals("Meet at", says(clips).text.toString()); assertTrue(says(clips).isFocused); shot(root, "draft-along-clips"); clips.press(android.view.KeyEvent.KEYCODE_ENTER, false); idle(1500); assertEquals("Meet at second two", svc.draft.text)
        draft("first"); clips.open(); idle(900); clips.press(android.view.KeyEvent.KEYCODE_ENTER, false); idle(1500); assertEquals("first one", svc.draft.text)
        // what is copied there keeps its lines
        draft("One\ntwo"); clips.open(); idle(900); assertTrue(clips.shortcut(com.omarchehab.topcase.core.Key.Shortcut('c', setOf(com.omarchehab.topcase.core.Modifier.CTRL)))); assertEquals("One\ntwo", svc.clips.items.first()); clips.close(); idle(900); assertEquals("One\ntwo", svc.draft.text)
        // without a draft nothing comes along
        svc.clearDraft(); apps.open(); idle(900); assertEquals("", says(apps).text.toString()); assertEquals(6, tiles().size)
    }
    /** Enter comes once, after the last words, also where writing them ends the utterance or listening can't go on. */
    @Test fun enterWaitsForTheLastWords() {
        val app = org.robolectric.RuntimeEnvironment.getApplication(); org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        fun ear() = Shadows.shadowOf(org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        fun words(s: String) = android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(s)) }
        val enter = com.omarchehab.topcase.core.Key.Press(66); val stop = enter.copy(code = 67)
        for (inside in listOf<Dictation.() -> Unit>({}, { split() }, { cancel() }, { hurry() })) {
            val log = mutableListOf<String>(); lateinit var d: Dictation
            d = Dictation(app, { w, f -> if (w.isNotEmpty()) { log += "$w $f"; if (f) d.inside() } }, { log += "key ${it.code}" }, { log += "listens $it" }, { log += it })
            fun said() = log.toList().also { log.clear() }
            d.start(); idle(50); assertEquals(listOf("listens true"), said())
            ear().triggerOnPartialResults(words("on my")); d.press(enter); idle(50); assertEquals(listOf("on my false"), said()); assertTrue(d.listening)
            ear().triggerOnResults(words("on my way")); idle(50); assertEquals(listOf("on my way true", "key 66"), said().filter { "listens" !in it })
            if (!d.listening) { d.start(); idle(50); said() }
            // another key before they are in
            d.press(enter); d.press(stop); idle(2000); assertEquals(listOf("key 66", "key 67"), said()); assertTrue(d.listening)
            // it can't go on
            d.press(enter); org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false); idle(2000)
            assertFalse(d.listening); assertFalse(d.active); said().let { assertEquals("key 66", it[0]); assertTrue("$it", "listens false" in it) }; org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
            d.start(); idle(50); assertTrue(d.listening); d.cancel(); assertFalse(d.active)
        }
    }
    /** Nothing said is lost or written over, however it was cut short, and Enter waits for the last of it. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun spokenWordsAreKept() {
        sixApps(); Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun mic(to: String) { all(root).first { it.isShown && it is ImageButton && it.contentDescription == to }.performClick(); idle(50) }
        fun words(s: String) = android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(s)) }
        fun ear() = Shadows.shadowOf(org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        fun hear(s: String) { ear().triggerOnPartialResults(words(s)); idle(20) }
        fun heard(s: String) { ear().triggerOnResults(words(s)); idle(20) }
        mic("Dictate"); hear("One thought"); assertEquals("One thought", svc.draft.text)
        // stopped, and no last words ever come
        mic("Stop dictation"); idle(2000); mic("Dictate"); hear("and another"); assertEquals("One thought and another", svc.draft.text)
        // on again before the last words are in
        mic("Stop dictation"); mic("Dictate"); heard("and another one"); assertEquals("One thought and another one", svc.draft.text)
        hear("and more"); assertEquals("One thought and another one and more", svc.draft.text)
        // Enter, a new line here, comes after them
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); idle(900)
        all(root).first { it.isShown && it is KeyButton && it.contentDescription == "Enter" }.performClick(); idle(50)
        assertEquals("One thought and another one and more", svc.draft.text); heard("and more still"); assertEquals("One thought and another one and more still\n", svc.draft.text)
        // or after a moment without them
        // and it goes on listening
        assertTrue(svc.front!!.dictation.listening); hear("last"); all(root).first { it.isShown && it is KeyButton && it.contentDescription == "Enter" }.performClick(); idle(2000); assertTrue(svc.draft.text, svc.draft.text.endsWith("last\n"))
        assertTrue(svc.front!!.dictation.listening); mic("Stop dictation"); idle(2000)
        // what plays is asked to pause while it listens, and no longer
        val audio = Shadows.shadowOf(a.getSystemService(android.media.AudioManager::class.java)); fun asked() = audio.lastAudioFocusRequest?.audioFocusRequest
        fun given() = audio.lastAbandonedAudioFocusRequest
        svc.clearDraft(); mic("Dictate"); assertEquals(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE, asked()!!.focusGain)
        // silence, as while looking for a field, doesn't end it, and neither does a click: what was said stays, the rest comes after
        hear("buy milk"); ear().triggerOnError(android.speech.SpeechRecognizer.ERROR_NO_MATCH); idle(200); ear().triggerOnError(android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle(200)
        assertTrue(all(root).any { it.isShown && it.contentDescription == "Stop dictation" }); hear("and call"); svc.front!!.dictation.split(); assertTrue(svc.front!!.dictation.listening)
        val before = svc.draft.text; svc.changeDraft(com.omarchehab.topcase.core.TextEdit("")); hear("and call Sam"); idle(800); assertEquals("buy milk and call", before); assertEquals("Sam", svc.draft.text); heard("and call Sam today"); assertEquals("Sam today", svc.draft.text)
        hear("at noon"); assertEquals("Sam today at noon", svc.draft.text)
        // nobody there for long
        idle(61_000); ear().triggerOnError(android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle(200); assertTrue(all(root).any { it.isShown && it.contentDescription == "Dictate" }); assertTrue(asked() === given()); assertEquals("Sam today at noon", svc.draft.text)
        // just after a click, words wait for the field
        mic("Dictate"); TopcaseService::class.java.getDeclaredMethod("holdWords", Long::class.java).apply { isAccessible = true }.invoke(svc, 400L); svc.clearDraft()
        hear("one"); hear("one two"); svc.front!!.dictation.split(); hear("one two three"); assertEquals("", svc.draft.text); idle(500); assertEquals("one two three", svc.draft.text)
        // typing doesn't end it: what was said stays, and what is said meanwhile comes after what is typed, whole
        fun key(s: String) { all(root).first { it.isShown && it is KeyButton && (it.contentDescription == s || it.text.toString().equals(s, true)) }.performClick(); idle(20) }
        idle(800); svc.clearDraft(); heard("one two three"); svc.clearDraft(); hear("call"); key("Space"); key("m"); hear("call them"); key("e"); hear("call them now"); assertEquals("call me", svc.draft.text)
        assertTrue(svc.front!!.dictation.listening); idle(800); assertEquals("call me them now", svc.draft.text)
        key("Backspace"); heard("call them now please"); idle(800); assertEquals("call me them no please", svc.draft.text)
        // Enter right after a typed letter has what was said meanwhile before it, and a letter right after Enter comes after it
        key("x"); hear("yes"); key("Enter"); key("y"); assertEquals("call me them no pleasex yes\ny", svc.draft.text); assertTrue(svc.front!!.dictation.listening)
        // into a search and out again
        val list = all(root).filterIsInstance<AppList>().single(); idle(800); list.open(); idle(900); hear("app"); list.type('s'); assertTrue(svc.front!!.dictation.listening); hear("app store"); assertTrue(list.isOpen)
        list.close(); idle(900); assertTrue(svc.front!!.dictation.listening); val kept = svc.draft.text; hear("app store bye"); assertEquals("$kept bye", svc.draft.text)
        // an icon picked up from the list takes the keys away from the search, and what was said there stays there
        heard(""); list.open(); idle(900); hear("clock"); list.stopTyping(); idle(20); val there = svc.draft.text; hear("clock too"); idle(800); assertFalse(svc.draft.text, svc.draft.text.drop(there.length).contains("clock")); heard("clock too"); list.close(); idle(900)
        // a caret moved by hand while speaking doesn't say it all again
        svc.clearDraft(); svc.useDraft(); idle(800); hear("one"); svc.changeDraft(com.omarchehab.topcase.core.TextEdit("one", 0)); idle(800); heard("one two"); idle(800); assertEquals(1, Regex("one").findAll(svc.draft.text).count())
        // another list over the clipboard is the end of it too
        val clips = all(root).filterIsInstance<ClipList>().single(); fun watching() = TopcaseService::class.java.getDeclaredField("watching").apply { isAccessible = true }.get(svc) as Boolean
        clips.open(); idle(900); assertTrue(watching()); list.open(); idle(900); assertFalse(watching()); list.close(); idle(900)
        // clicks on the monitor, of either kind, and a drag
        svc.clearDraft(); hear("app store bye")
        fun field(n: String) = TopcaseService::class.java.getDeclaredField(n).apply { isAccessible = true }
        val sent = mutableListOf<String>(); val sink = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.omarchehab.topcase.core.InputSink::class.java)) { _, m, _ -> sent += m.name; null } as com.omarchehab.topcase.core.InputSink
        val pointer = field("pointer").get(svc) as com.omarchehab.topcase.core.PointerController; pointer.setBounds(3, com.omarchehab.topcase.core.Bounds(2560f, 1440f)); monitor(svc, 3)
        field("pipeline").set(svc, com.omarchehab.topcase.core.InputPipeline(sink, pointer)); val perform = TopcaseService::class.java.declaredMethods.first { it.name == "perform" }.apply { isAccessible = true }
        for (acts in with(com.omarchehab.topcase.core.GestureAction.LeftClick) { listOf(listOf(this), listOf(com.omarchehab.topcase.core.GestureAction.RightClick), listOf(com.omarchehab.topcase.core.GestureAction.DragStart, com.omarchehab.topcase.core.GestureAction.DragEnd), listOf(this, this)) }) {
            perform.invoke(svc, com.omarchehab.topcase.core.Fingers.Down(3, picks = false), acts, 0L); assertTrue("$acts", svc.front!!.dictation.listening); idle(3500); assertTrue("$acts", svc.front!!.dictation.listening)
        }
        assertTrue(sent.contains("click") && sent.contains("grab") && sent.contains("drop")); val then = svc.draft.text; hear("app store bye for now"); assertEquals("$then for now", svc.draft.text)
        // what was heard while typing isn't lost by stopping and typing on
        val mine = svc.draft.text; svc.clearDraft(); svc.useDraft(); idle(800); show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); idle(900)
        key("x"); hear("${"app store bye for now"} yes"); mic("Stop dictation"); key("y"); idle(2500); assertTrue(svc.draft.text, svc.draft.text.equals("xy yes", true))
        svc.clearDraft(); svc.useDraft(); svc.changeDraft(com.omarchehab.topcase.core.TextEdit(mine)); mic("Dictate"); idle(100)
        // a Stop that was still in sight doesn't start it
        val late = (Fan::class.java.getDeclaredField("buttons").apply { isAccessible = true }.get(all(root).filterIsInstance<Fan>().single()) as () -> List<Fan.Button>)().single { it.label == "Stop dictation" }
        mic("Stop dictation"); idle(2000); assertFalse(svc.front!!.dictation.listening); late.run(); idle(100); assertFalse(svc.front!!.dictation.listening)
    }
    @Test fun icon() {
        val app = RuntimeEnvironment.getApplication(); val b = android.graphics.Bitmap.createBitmap(1024, 512, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
        c.drawColor(0xFFE8EAED.toInt())
        for ((i, layers) in listOf(listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground), listOf(R.drawable.ic_launcher_monochrome)).withIndex()) {
            c.save(); c.translate(i * 512f, 0f); c.clipPath(android.graphics.Path().apply { addCircle(256f, 256f, 220f, android.graphics.Path.Direction.CW) }); if (i == 1) c.drawColor(0xFF2F4A6B.toInt())
            for (l in layers) app.getDrawable(l)!!.apply { setBounds(256 - 330, 256 - 330, 256 + 330, 256 + 330); draw(c) }; c.restore()
        }
        java.io.File(System.getenv("UICHECK_OUT"), "icon.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val kept get() = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("MainActivity", 0)
    @org.junit.Before fun agreed() { kept.edit().putBoolean("agreed", true).commit() }

    /** It looks at what is open on the monitor only while Topcase is on the phone's screen. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun looksOnlyWhileOpen() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        val c = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        assertTrue(svc.onScreen); c.pause(); assertFalse(svc.onScreen); c.resume(); idle(50); assertTrue(svc.onScreen)
    }

    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun consentPortrait() = consent("portrait")
    @Test @Config(qualifiers = "w411dp-h923dp-port-notnight-420dpi") fun consentDay() = consent("day")
    @Test @Config(qualifiers = "w923dp-h411dp-land-420dpi") fun consentLandscape() = consent("landscape")

    /** Nothing of the service before a yes, and only "Agree" is one. */
    private fun consent(name: String) {
        kept.edit().clear().commit()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get(); val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val card = all(root).filterIsInstance<Consent>().single()
        fun wait() = repeat(8) { Thread.sleep(30); idle(40) }
        fun ask() { a.javaClass.getDeclaredMethod("openAccessibilitySettings").apply { isAccessible = true }.invoke(a); wait(); assertTrue(card.isOpen) }
        fun tap(t: String) { val b = all(card).first { it is Button && it.text.toString() == t }; assertTrue(b.isShown && b.height >= 48 * a.resources.displayMetrics.density - 1); b.performClick(); wait() }
        fun settings() = Shadows.shadowOf(a).nextStartedActivity?.action
        val service = a.javaClass.getDeclaredMethod("getService").apply { isAccessible = true }
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, Robolectric.buildService(TopcaseService::class.java).get())
        assertNull(service.invoke(a))
        ask(); shot(root, "$name-consent")
        all(card).filterIsInstance<android.widget.ScrollView>().single().let { assertFalse("all of it in sight", it.canScrollVertically(1)) }
        tap("Not now"); assertFalse(card.isOpen); assertNull(settings())
        ask(); a.onBackPressed(); wait(); assertFalse(card.isOpen); assertFalse(a.isFinishing)
        ask(); card.performClick(); wait(); assertFalse(card.isOpen); assertNull(settings()); assertNull(service.invoke(a))
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        ask(); tap("Agree"); assertFalse(card.isOpen); assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, settings())
        assertTrue(kept.getBoolean("agreed", false))
    }

    @org.junit.After fun noService() { TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null) }
    private fun all(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())
    private fun ev(v: View, a: Int, x: Float = 5f) = MotionEvent.obtain(0, 0, a, x, 5f, 0).let { v.dispatchTouchEvent(it) }
    /** As from the menu. */
    private fun read(a: MainActivity, on: Boolean) { MainActivity::class.java.getDeclaredMethod("read", Boolean::class.java).apply { isAccessible = true }.invoke(a, on); idle(50) }
    /** What the service has once it is connected. */
    private fun monitor(svc: TopcaseService, id: Int) {
        fun field(n: String) = TopcaseService::class.java.getDeclaredField(n).apply { isAccessible = true }
        field("monitor").set(svc, if (id < 0) null else com.omarchehab.topcase.core.DisplayInfo(id, 2560, 1440, false))
        if (id >= 0) (field("pointer").get(svc) as com.omarchehab.topcase.core.PointerController).setBounds(id, com.omarchehab.topcase.core.Bounds(2560f, 1440f))
    }
    private fun plug(svc: TopcaseService) {
        fun set(n: String, v: Any) = TopcaseService::class.java.getDeclaredField(n).apply { isAccessible = true }.set(svc, v)
        val sink = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.omarchehab.topcase.core.InputSink::class.java)) { _, _, _ -> null } as com.omarchehab.topcase.core.InputSink
        set("pipeline", com.omarchehab.topcase.core.InputPipeline(sink, com.omarchehab.topcase.core.PointerController()))
        val overlay = PointerOverlay(svc) { false }; set("overlay", overlay); set("sink", AccessibilityInputSink(svc, overlay) {})
    }
    private fun idle(ms: Long) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun show(a: MainActivity, p: com.omarchehab.topcase.core.Panel) { MainActivity::class.java.declaredMethods.first { it.name == "show" }.apply { isAccessible = true }.invoke(a, p); idle(50); all(a.window.decorView).filterIsInstance<Morph>().forEach { it.finish() } }
    private fun shot(root: View, name: String) {
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); root.draw(Canvas(b))
        File(System.getenv("UICHECK_OUT"), "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun run(name: String) {
        UsageRecorder::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        fun btn(t: String) = all(root).filterIsInstance<Button>().first { it.text.toString() == t }
        fun shown(t: String) = all(root).any { it is Button && it.text.toString() == t && it.isShown }
        idle(50); assertFalse(shown("q")); assertFalse(shown("Escape"))
        // the sides are the trackpad's, all the way down, which takes the navigation bar away
        assertEquals(listOf(android.graphics.Rect(0, 0, root.width, root.height)), root.systemGestureExclusionRects)
        assertEquals(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE, a.window.insetsController!!.systemBarsBehavior)
        // anywhere else the edges are Android's
        val surface = root as LivingSurface; val menu = all(root).filterIsInstance<Popover>().last { it !is Consent }
        fun open(yes: Boolean) { repeat(8) { Thread.sleep(30); idle(40) }; assertEquals(!yes, surface.padInView); assertEquals(yes, root.systemGestureExclusionRects.isEmpty()) }
        all(root).first { it.contentDescription == "Menu" }.performClick(); open(true); assertEquals(1f, menu.getChildAt(0).scaleX)
        a.onBackPressed(); assertFalse(menu.isOpen); open(false); assertEquals(View.GONE, menu.visibility)
        val list = all(root).filterIsInstance<AppList>().single()
        all(root).filterIsInstance<DockPanel>().single().appList.open(); open(true); a.onBackPressed(); open(false); assertFalse(list.isShown); assertFalse(a.isFinishing)
        shot(root, "$name-dock-empty"); show(a, com.omarchehab.topcase.core.Panel.KEYBOARD)
        assertTrue(shown("q")); assertTrue(shown("Escape"))
        btn("Control").performClick(); idle(50); shot(root, name)
        fun keyTouch(t: String, act: Int) { val k = btn(t); val at = IntArray(2).also(k::getLocationInWindow); val now = android.os.SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(now, now, act, at[0] + k.width / 2f, at[1] + k.height / 2f, 0)) }
        val shift = all(root).first { it.contentDescription == "Shift" } as KeyButton
        repeat(2) { shift.performClick() }; idle(50); assertEquals("Caps lock", shift.contentDescription); assertTrue(shown("G"))
        keyTouch("G", 0); idle(60); shot(root, "$name-key"); keyTouch("G", 3); shift.performClick(); idle(400); assertTrue(shown("g")); assertEquals("Shift", shift.contentDescription)
        println("$name root=${root.width}x${root.height} qwerty=${btn("q").height} panelTop=${(btn("Escape").parent.parent as View).top}")
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc)
        fun enterAt() = IntArray(2).also { all(root).single { v -> v is KeyButton && v.contentDescription == "Enter" }.getLocationInWindow(it) }[1]
        val enter0 = enterAt()
        listOf("a longer clip that was copied", "https://example.com/a/page", "See you at 7").forEach(svc.clips::add)
        fun byDesc(d: String) = all(root).filter { it.contentDescription == d }
        fun says(t: String) = all(root).any { it is TextView && it.isShown && it.text.toString().contains(t) }
        assertFalse(says("field ready")); assertFalse(says("enable Topcase accessibility"))
        idle(1600) // activity picks up the service
        val u = UsageRecorder.get(a)
        fun settle() { repeat(4) { Thread.sleep(60); idle(60) } }
        fun openMenu() { byDesc("Menu").single().performClick(); settle() }
        fun row(t: String) = all(root).first { it is TextView && it.isShown && it.text.toString() == t }
        fun press(t: String) { (row(t).parent as View).performClick(); settle() }
        openMenu(); assertTrue((row("Reader").parent as View).isEnabled)
        assertTrue(says("Reader")); assertTrue(says("Off")); assertFalse(says("Share logs")); assertFalse(says("Delete logs"))
        press("Record trace"); assertTrue(u.enabled); assertFalse(says("Reader")) // a choice closes the menu
        openMenu(); for (t in listOf("Share logs", "Delete logs")) { val r = row(t).parent as View; assertFalse(r.isEnabled); assertTrue(r.alpha < 0.5f) } // recording, nothing yet
        assertTrue(says("On")); assertTrue(says("Topcase ${BuildConfig.VERSION_NAME}"))
        val dots = all(root).filterIsInstance<StatusDot>().filter { it.isShown }; assertEquals(2, dots.size); assertTrue(dots.all { it.blinking })
        val seen = (0..20).map { idle(70); dots.map { it.alpha } }; for (i in 0..1) { assertTrue("$seen", seen.minOf { it[i] } < 0.4f); assertTrue(seen.maxOf { it[i] } > 0.8f) }
        fun status(ext: Boolean) { val d = if (ext) com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1440, false) else null; MainActivity::class.java.declaredMethods.first { it.name == "renderState" }.apply { isAccessible = true }.invoke(a, TopcaseService.State(d)); idle(20) }
        status(true); assertTrue(says("Recording")); shot(root, "$name-rec"); status(false); assertTrue(says("Connect a monitor")); assertTrue(u.enabled); all(root).first { it is FrameLayout && it.isShown && it.hasOnClickListeners() && it.width == root.width }.performClick(); idle(50)
        assertFalse(says("Reader"))
        val pad = all(root).filterIsInstance<TrackpadView>().single()
        ev(pad, 0); ev(pad, 2, 40f); ev(pad, 1, 40f); settle()
        openMenu(); shot(root, "$name-menu"); assertTrue((row("Share logs").parent as View).isEnabled); assertTrue((row("Delete logs").parent as View).isEnabled)
        var zip: File? = null; u.export("t.zip") { zip = it }; settle()
        val text = java.util.zip.ZipFile(zip!!).use { z -> z.entries().toList().joinToString("") { z.getInputStream(it).reader().readText() } }
        println(text.trim()); assertTrue(text.startsWith("m,")); assertEquals(3, text.lines().count { it.startsWith("f,") })
        press("Share logs"); val sent = Shadows.shadowOf(a).nextStartedActivity; assertEquals(android.content.Intent.ACTION_CHOOSER, sent.action)
        val inner = sent.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)!!
        val uri = inner.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)!!
        val sp = Robolectric.setupContentProvider(ShareProvider::class.java, uri.authority)
        val got = android.os.ParcelFileDescriptor.AutoCloseInputStream(sp.openFile(uri, "r")).use { it.readBytes() }
        assertEquals("PK", String(got, 0, 2)); println("shared ${uri} ${got.size} bytes")
        sp.query(uri, null, null, null, null).use { it.moveToFirst(); assertEquals(got.size.toLong(), it.getLong(1)) }
        for (bad in listOf("..", "..%2F..%2Ffiles%2Fusage%2Fusage-000001.csv", "")) assertThrows(java.io.FileNotFoundException::class.java) { sp.openFile(android.net.Uri.parse("content://${uri.authority}/$bad"), "r") }

        openMenu(); press("Delete logs"); assertFalse(says("Reader"))
        fun dialog() = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        dialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick(); settle(); openMenu(); assertTrue(says("Share logs"))
        press("Delete logs"); dialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle()
        openMenu(); assertFalse((row("Share logs").parent as View).isEnabled); press("Record trace"); assertFalse(u.enabled)
        openMenu(); assertFalse(says("Share logs")); assertFalse(says("Delete logs")); all(root).first { it is FrameLayout && it.isShown && it.hasOnClickListeners() && it.width == root.width }.performClick(); idle(50)
        assertFalse(says("Reader")); assertFalse(all(root).filterIsInstance<StatusDot>().any { it.blinking }); status(true); assertTrue(says("Moving. Two fingers scroll")); assertFalse(says("Recording")); status(false)
        svc.dictate("remind me to", false); svc.dictate("Remind me to call", true); svc.dictate("Sam tonight", false); idle(50)
        assertEquals("Remind me to call Sam tonight", svc.draft.text)
        assertTrue(says("Remind me to call Sam tonight")); assertFalse(says("Click a text field")); status(true); assertTrue(says("Click a text field")); assertEquals(2, byDesc("Dictate").size)
        shot(root, "$name-draft"); status(false)
        byDesc("Clear").single { it.isShown }.performClick(); idle(50)
        assertEquals("", svc.draft.text); assertFalse(says("Click a text field"))
        all(root).first{it.contentDescription=="Clipboard"}.performClick(); idle(50); shot(root, "$name-clip")
        for (c in svc.clips.items.take(1)) assertTrue(c, all(root).first{it is TextView && it.text.toString()==c}.let { (it.parent as View).height > 120 })
        all(root).first{it is ImageButton && it.contentDescription=="Menu"}.let { assertTrue(it.left < 60) }
        for (t in listOf("c", "x", "a")) { btn("Control").performClick(); btn(t).performClick(); idle(20); assertTrue(shown("Escape")); assertTrue(all(root).filterIsInstance<ClipList>().single().isOpen) } // for the monitor: stays open
        assertTrue(shown("q")); assertTrue(shown("Escape")); assertTrue(all(root).any{it is TextView && it.text.toString()=="See you at 7" && it.isShown})
        assertEquals(enter0, enterAt()) // the keys stay where they were
        all(root).first{it is TextView && it.text.toString()=="See you at 7"}.let { (it.parent as View).performLongClick() }; idle(400); assertEquals(3, svc.clips.items.size)
        val actions = all(root).filterIsInstance<DockMenu>().single().getChildAt(0)
        fun box(v: View) = Rect(0, 0, v.width, v.height).also { r -> (root as ViewGroup).offsetDescendantRectToMyCoords(v, r) }
        val menuBox = box(actions).apply { offset(actions.translationX.toInt(), actions.translationY.toInt()) }; val held = all(root).first { it is TextView && it.typeface == Typeface.MONOSPACE && it.text.toString() == "See you at 7" }.parent as View
        for (v in listOf(held, all(root).filterIsInstance<SearchField>().single { it.isShown })) assertFalse("the menu covers what it is about", Rect.intersects(menuBox, box(v)))
        assertEquals(Look.PREVIEW_BG, (actions.background as android.graphics.drawable.GradientDrawable).color!!.defaultColor)
        shot(root, "$name-clip-hold"); all(root).first{it.contentDescription=="Delete" && it.isShown}.performClick(); idle(400); assertEquals(2, svc.clips.items.size)
        assertFalse(all(root).any{it is TextView && it.text.toString()=="See you at 7" && it.isShown})
        all(root).first{it.contentDescription=="Back" && it.isShown}.performClick(); idle(50); assertTrue(shown("Q")) // a letter would start a sentence
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        val h = (btn("Escape").parent.parent as View).height
        btn("?123").performClick(); idle(50); shot(root, "$name-sym"); assertEquals(h, (btn("Escape").parent.parent as View).height)
        btn("=\\<").performClick(); idle(50); assertEquals(h, (btn("Escape").parent.parent as View).height)
        show(a, com.omarchehab.topcase.core.Panel.DOCK); assertFalse(shown("Escape"))
    }
    /** By day: the same screens in light colors, to look at. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun day() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        fun byDesc(d: String) = all(root).first { it.contentDescription == d && it.isShown }
        idle(50); assertFalse(Look.dark)
        shot(root, "day-dock"); show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); shot(root, "day-keyboard")
        byDesc("Menu").performClick(); repeat(6) { Thread.sleep(40); idle(40) }; shot(root, "day-menu")
    }
    /** Lift after moving the pointer and the far controls come to the finger. */
    private fun fan(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val fan = all(root).filterIsInstance<Fan>().single(); val pad = all(root).filterIsInstance<TrackpadView>().single()
        val passed = ArrayList<com.omarchehab.topcase.core.PadFrame>(); pad.onPadFrame = { f -> fan.onFrame(f) { passed += it } }
        fun panel() = MainActivity::class.java.getDeclaredMethod("getPanel").apply { isAccessible = true }.invoke(a).toString()
        fun touch(act: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, x, y, 0)) }
        fun two(act: Int, x: Float, y: Float) {
            val props = Array(2) { i -> MotionEvent.PointerProperties().apply { id = i } }
            val at = Array(2) { i -> MotionEvent.PointerCoords().apply { this.x = x + 150 * i; this.y = y; pressure = 1f; size = 1f } }
            val t = android.os.SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, 2, props, at, 0, 0, 1f, 1f, 0, 0, 0, 0))
        }
        val second = MotionEvent.ACTION_POINTER_DOWN or (1 shl 8); val lift = MotionEvent.ACTION_POINTER_UP or (1 shl 8)
        fun at(d: String) = (0 until fan.childCount).map { fan.getChildAt(it) }.first { it.contentDescription == d }.let { Pair(it.x + it.width / 2f, it.y + it.height / 2f) }
        fun tap(p: Pair<Float, Float>) { touch(0, p.first, p.second); touch(1, p.first, p.second) }
        fun tap(d: String) { tap(at(d)); idle(300) }
        fun move(x: Float, y: Float) { touch(0, x - 100, y); touch(2, x - 50, y); touch(2, x, y); touch(1, x, y) }
        fun scroll(x: Float, y: Float) { touch(0, x, y); two(second, x, y); two(2, x, y + 100); two(lift, x, y + 100); touch(1, x, y + 100) }
        val x = root.width / 2f; val top = all(root).first { it is ImageButton && it.contentDescription == "Menu" }.height
        val y = (top + all(root).filterIsInstance<DockPanel>().single().top) / 2f + 60; idle(50)
        tap(Pair(x, y)); idle(390); assertFalse(fan.isOpen); idle(300); assertTrue(fan.isOpen); fan.stop() // after a click too
        passed.clear(); tap(Pair(x, y)); idle(250); tap(Pair(x, y)); assertFalse(fan.isOpen); assertEquals("a double click is whole", 4, passed.size); idle(700); assertTrue(fan.isOpen); fan.stop()
        tap(Pair(x, y)); idle(250); touch(0, x, y); touch(2, x + 60, y); idle(1000); assertFalse("nothing in the way of a drag", fan.isOpen); touch(1, x + 60, y); fan.stop()
        touch(0, x, y); idle(1000); assertFalse(fan.isOpen); touch(1, x, y); idle(1000); assertFalse(fan.isOpen) // nor a rest
        touch(0, x - 200, y); touch(2, x, y); idle(1500); assertFalse(fan.isOpen); touch(1, x, y); idle(390); assertFalse(fan.isOpen) // nor while down
        idle(300); assertTrue(fan.isOpen); shot(root, "$name-fan"); val row = listOf("Clipboard", "Keyboard", "Dictate"); assertEquals(row, (0 until fan.childCount).map { fan.getChildAt(it).contentDescription }); if (root.height > root.width) assertEquals("left to right", row, row.sortedBy { at(it).first }); assertEquals("as on the Dock", row, all(root).filter { it is ImageButton && it.isShown && it.contentDescription in row && generateSequence(it.parent) { p -> p.parent }.any { p -> p is DockPanel } }.sortedBy { v -> IntArray(2).also(v::getLocationInWindow)[0] }.map { it.contentDescription })
        val keyboard = at("Keyboard"); passed.clear(); tap("Keyboard")
        assertTrue("no click on the monitor", passed.isEmpty()); assertEquals("KEYBOARD", panel()); assertFalse(fan.isOpen)
        show(a, com.omarchehab.topcase.core.Panel.DOCK)
        val opened = Fan::class.java.getDeclaredField("openedMs").apply { isAccessible = true } // here, the opening is over at once
        // what follows at once is the monitor's: before the buttons come, and before they can have been seen
        for (seen in listOf(false, true)) { move(x, y); if (seen) { idle(700); opened.setLong(fan, android.os.SystemClock.uptimeMillis() - 150) } else idle(150); passed.clear(); tap(keyboard); assertEquals(2, passed.size); assertFalse(fan.isOpen); fan.stop() }
        move(x, y); idle(300); touch(0, x - 100, y); touch(2, x, y); idle(800); assertFalse(fan.isOpen); touch(1, x, y); idle(700); assertTrue(fan.isOpen) // the next stroke
        passed.clear(); at("Keyboard").let { touch(0, it.first, it.second); assertTrue(passed.isEmpty()); touch(2, it.first - 90, it.second); touch(1, it.first - 90, it.second) } // a move that starts on a button
        assertEquals(3, passed.size); assertEquals("DOCK", panel()); assertFalse(fan.isOpen); idle(700); assertTrue(fan.isOpen)
        passed.clear(); tap(Pair(x - 90 + (at("Keyboard").first - keyboard.first), y)); idle(1500); fan.stop(); move(x, y); idle(700); tap(Pair(x, y + 10)); assertFalse(fan.isOpen) // a click beside them is a click
        idle(300); move(x, y); idle(700); assertTrue(fan.isOpen); idle(3000); assertTrue(fan.isOpen); idle(1000); assertFalse(fan.isOpen) // unused, they leave
        scroll(x, y - 100); idle(1000); assertFalse(fan.isOpen)
        move(x, y); idle(200); tap(all(root).first { it.contentDescription == "Center" }.let { v -> IntArray(2).also(v::getLocationInWindow).let { Pair(it[0] + v.width / 2f, it[1] + v.height / 2f) } }); idle(700); assertFalse(fan.isOpen) // a press on the Dock
        // reader mode: scrolling and moving the pointer both open the fan
        fun says(t: String) = all(root).any { it is TextView && it.isShown && it.text.toString() == t }
        fun mark() = fan.reader
        val state = MainActivity::class.java.getDeclaredField("state").apply { isAccessible = true }
        idle(4000) // "No window", from the press above, has been said
        // as with a monitor; looking for the service, which isn't here, would undo it
        (MainActivity::class.java.getDeclaredField("handler").apply { isAccessible = true }.get(a) as android.os.Handler).removeCallbacksAndMessages(null)
        state.set(a, TopcaseService.State(com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1902, false)))
        val tools = all(root).filterIsInstance<ImageButton>().count { it.isShown }
        assertFalse(mark()); move(x, y); idle(700); read(a, true); assertTrue(mark()); assertTrue(says("Scrolling. Two fingers move")); assertEquals("nothing new at the top", tools, all(root).filterIsInstance<ImageButton>().count { it.isShown })
        touch(0, x, y); touch(2, x, y - 60); idle(50); shot(root, "$name-reader"); touch(1, x, y - 60); idle(700); assertTrue(fan.isOpen); fan.stop(); read(a, false); assertFalse(mark()); assertTrue(says("Moving. Two fingers scroll"))
        move(x, y); idle(700); read(a, true); tap(Pair(x, y)); idle(700); assertTrue(fan.isOpen); fan.stop()
        scroll(x, y - 100); idle(700); shot(root, "$name-reader-fan"); fan.stop(); read(a, false); assertFalse(mark()); move(x, y); idle(700); read(a, true); assertTrue(mark()); move(x, y); idle(700); fan.stop(); read(a, false); assertFalse(mark()); state.set(a, null)
        // at the edge, and above the keyboard
        touch(0, root.width - 206f, y); touch(2, root.width - 6f, y); touch(1, root.width - 6f, y); idle(700); shot(root, "$name-fan-edge"); fan.stop()
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD)
        fun barIsPad() { (all(root).first { it.contentDescription == "Menu" }.parent as View).isClickable = false } // as once Topcase is on
        barIsPad(); move(x, 100f); idle(700); shot(root, "$name-fan-keyboard"); barIsPad(); tap("Dock"); assertEquals("DOCK", panel())
    }
    /** The microphone and the switch are in the same corner of either panel, and the switch can be pressed again without moving. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun panelTools() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0); idle(50)
        fun find(d: String) = all(root).single { it.contentDescription == d && it.isShown }
        fun has(d: String) = all(root).any { it.contentDescription == d && it.isShown }
        fun mid(v: View) = IntArray(2).also(v::getLocationInWindow).let { Pair(it[0] + v.width / 2f, it[1] + v.height / 2f) }
        fun press(p: Pair<Float, Float>) { val t = android.os.SystemClock.uptimeMillis(); for (act in 0..1) root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, p.first, p.second, 0)); idle(100) }
        fun corner(d: String): List<Float> { val v = find(d); var panel = v; while (panel.parent !== root) panel = panel.parent as View; return mid(v).let { listOf(it.first, it.second - panel.top, v.width.toFloat(), v.height.toFloat()) } }
        val dock = corner("Dictate") + corner("Keyboard"); val spot = mid(find("Keyboard"))
        press(spot); assertTrue(has("Shift")); assertEquals(dock, corner("Dictate") + corner("Dock"))
        for (k in all(root).filterIsInstance<KeyButton>()) assertTrue("${k.text} is flat", k.stateListAnimator == null && k.elevation == 0f && k.translationZ == 0f)
        press(spot); assertTrue(has("Add an application")); press(spot); assertTrue(has("Shift"))
        idle(800); press(mid(find("Dock"))); assertFalse(has("Shift")); idle(800); press(spot); assertTrue(has("Shift")); idle(800)
        press(spot); assertTrue(has("Shift")) // later on it is a key again
    }
    /** What was copied is a stack: swipes flip through it, a search goes back in time, and what is pasted comes out on top. */
    /** Everything copied is in sight, numbered, and typing finds it. */
    private fun clips(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun named(d: String) = all(root).filter { it.isShown && (it.contentDescription == d || (it as? TextView)?.text?.toString() == d) }
        fun has(d: String) = named(d).isNotEmpty()
        fun press(vararg ds: String) { for (d in ds) { named(d).first { it.hasOnClickListeners() || it is KeyButton }.performClick(); idle(50) } }
        val list = all(root).filterIsInstance<ClipList>().single()
        val scroll = all(list).filterIsInstance<RowScroll>().single()
        fun rows() = (scroll.getChildAt(0) as ViewGroup).let { l -> (0 until l.childCount).map { i -> all(l.getChildAt(i)).filterIsInstance<TextView>().map { it.text.toString() } } }
        fun field() = all(list).filterIsInstance<SearchField>().single()
        val clips = listOf("Flight 22 to Rome, gate 4", "lemon cake", "Flight 117, seat 14C", "See you at seven, by the fountain. Bring the blue umbrella and the two tickets, and call when you are at the bridge.", "https://example.com/recipes/lemon-cake?serves=8", "def greet(name):\n    print(f\"Hello, {name}\")\n\ngreet(\"you\")", "Gate B12")
        clips.forEach(svc.clips::add)
        press("Clipboard"); idle(900); shot(root, "$name-clips")
        assertEquals(clips.reversed().mapIndexed { i, c -> listOf(c, "${i + 1} / ${clips.size}") }, rows()) // newest first, each with its number
        assertTrue(has("q")); for (k in listOf("Escape", "Control", "Page down", "Dock", "Dictate")) assertTrue(k, has(k)); for (k in listOf("Copy", "Select all")) assertFalse(k, has(k))
        for (r in (scroll.getChildAt(0) as ViewGroup).let { l -> (0 until l.childCount).map(l::getChildAt).filter { it.isShown } }) { assertTrue(all(r).any { it is ImageView }); assertTrue(r.height >= 46 * a.resources.displayMetrics.density) }
        // one of them, above the trackpad, until something is typed
        fun seen() = (scroll.getChildAt(0) as ViewGroup).let { l -> (0 until l.childCount).filter { l.getChildAt(it).isShown } }
        val strip = list.height; assertTrue("$strip", strip < root.height / 2 && root.padInView); assertEquals(listOf(0), seen())
        press("→", "↓"); idle(50); assertEquals(listOf(2), seen()); assertEquals(strip, list.height); shot(root, "$name-clips-third"); press("←", "↑"); assertEquals(listOf(0), seen())
        // it stays one while there is room for all that is found, or for saying that nothing is
        press("f", "l"); idle(50); assertTrue("${list.height}", list.height in strip + 1 until root.height * 2 / 3 && root.padInView); assertEquals(2, seen().size); shot(root, "$name-clips-two")
        press("z"); idle(50); assertTrue(list.height <= strip && root.padInView); assertTrue(has("Nothing like it")); shot(root, "$name-clips-nothing"); press("Backspace", "Backspace")
        press("Backspace"); idle(50); assertEquals(strip, list.height); assertTrue(root.padInView); assertEquals(listOf(0), seen())
        press("f", "l", "i"); assertEquals(listOf(listOf(clips[2], "5"), listOf(clips[0], "7")), rows()); assertTrue(svc.draft.isEmpty); shot(root, "$name-clips-found")
        press("Space", "r"); assertEquals(1, rows().size); press("z"); assertTrue(rows().isEmpty()); assertTrue(has("Nothing like it")); press("Enter"); assertTrue(svc.draft.isEmpty)
        press("Backspace", "Backspace", "Enter"); idle(900)
        assertEquals(clips[2], svc.draft.text); assertEquals(clips[2], svc.clips.items.first()); assertTrue(has("Add an application")); assertFalse(has("Escape"))
        // the arrows go through what is there, and Enter takes the one that is lit
        fun lit() = (scroll.getChildAt(0) as ViewGroup).let { l -> (0 until l.childCount).filter { ((l.getChildAt(it).background as android.graphics.drawable.GradientDrawable).color!!.defaultColor) == Look.KEY_BG } }
        press("Clipboard"); idle(900); assertEquals(listOf(0), lit()); press("↓", "↓"); assertEquals(listOf(2), lit()); shot(root, "$name-clips-lit"); press("↑"); assertEquals(listOf(1), lit()); press("↑", "↑"); assertEquals(listOf(0), lit())
        press("Page down"); assertTrue(lit()[0] > 0); press("End"); assertEquals(listOf(clips.size - 1), lit()); val last = rows().last()[0]
        Rect().let { r -> val v = (scroll.getChildAt(0) as ViewGroup).let { it.getChildAt(it.childCount - 1) }; assertTrue("not in sight", v.bottom - scroll.scrollY <= scroll.height - scroll.paddingBottom && v.top >= scroll.scrollY) }
        press("Home"); assertEquals(0, scroll.scrollY); press("Tab"); assertEquals(listOf(1), lit()); press("End", "Enter"); idle(900); assertTrue(last in svc.draft.text); assertEquals(last, svc.clips.items.first()); svc.clearDraft()
        svc.clips.add(clips[2]); svc.dictate(clips[2], true)
        press("Clipboard"); idle(900); press("e", "Escape"); idle(900); assertFalse(list.isOpen); assertTrue(has("Add an application"))
        // said instead of typed
        press("Clipboard"); idle(900); list.dictate("Flight", false); list.dictate("Flight one", false); list.dictate("Flight 117.", true); idle(50); assertEquals(1, rows().size); assertTrue(has("Flight 117")); press("Backspace"); assertTrue(has("Flight 11"))
        // the four buttons of the keyboard do what they say
        press("Clipboard"); idle(900); assertFalse(list.isOpen); assertTrue(has("Add an application"))
        press("Clipboard"); idle(900); read(a, true); idle(900); assertTrue(list.isOpen); assertTrue(root.reader); read(a, false); assertFalse(root.reader); press("Clipboard"); idle(900); assertFalse(list.isOpen)
        press("Clipboard"); idle(900); press("Dock"); idle(900); assertTrue("the list stays", list.isOpen); assertTrue(has("Add an application")); assertFalse(has("q")); shot(root, "clips-over-dock")
        press("Keyboard"); idle(900); assertTrue(list.isOpen && list.typing); assertTrue(has("q")); press("Dock"); idle(900); press("Back"); idle(900); assertFalse(list.isOpen); assertTrue(has("Add an application")); assertFalse(has("q"))
        val apps = all(root).filterIsInstance<AppList>().single(); apps.open(); idle(900); press("Clipboard"); idle(900); assertTrue(list.isOpen); assertFalse(apps.isOpen); assertTrue(has("q")); press("Control", "v"); idle(900); assertFalse(list.isOpen); assertTrue(has("Add an application"))
        svc.clearDraft(); svc.dictate(clips[2], true); idle(50)
        // closing leads back to where it was opened, and the next search starts empty
        press("Clipboard"); idle(900); press("g"); press("Back"); idle(900); assertTrue(has("Add an application")); assertFalse(has("Enter"))
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); idle(900); press("Clipboard"); idle(900); assertEquals(clips.size, rows().size); press("Space", "x"); assertTrue(has("x"))
        val x = all(field()).single { it.contentDescription == "Clear" }; assertTrue(x.isShown); x.performClick(); idle(50); assertFalse(x.isShown); assertEquals(clips.size, rows().size)
        press("c", "Backspace"); assertTrue(list.isOpen); press("Backspace", "Backspace"); idle(900); assertTrue(list.isOpen); press("c"); a.onBackPressed(); idle(900); assertTrue(has("Escape")); assertFalse(list.isOpen); assertTrue(has("Enter")); assertEquals(clips[2], svc.draft.text.trim())
        // however it was left, it opens at the newest, also one copied elsewhere in the meantime
        for (i in 1..13) svc.clips.add("Clip number $i"); press("Clipboard"); idle(900); press("c", "l"); idle(50); assertEquals(root.height, list.height); assertFalse(root.padInView); assertTrue(seen().size > 12); shot(root, "$name-clips-many"); press("Backspace", "Backspace"); idle(50); assertEquals(strip, list.height); scroll.scrollTo(0, 400); press("Back"); idle(900); press("Clipboard"); idle(900); assertEquals(0, scroll.scrollY); assertEquals("Clip number 13", rows()[0][0]); press("Back"); idle(900)
        for (from in com.omarchehab.topcase.core.Panel.entries) {
            show(a, from); idle(900)
            (a.getSystemService("clipboard") as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(null, "Copied before $from"))
            press("Clipboard"); idle(900); assertEquals("Copied before $from", rows()[0][0]); press("Back"); idle(900)
        }
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun clipsPortrait() = clips("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun clipsLandscape() = clips("landscape")
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun clipsDay() = clips("day")
    /** What is alike looks and acts alike. A new screen is held to this too, without being named here. */
    private fun siblings(name: String) {
        sixApps()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        repeat(8) { Thread.sleep(40); idle(40) }
        val dp = a.resources.displayMetrics.density
        fun at(v: View) = Rect(0, 0, v.width, v.height).also { root.offsetDescendantRectToMyCoords(v, it) }
        fun key(d: String) { all(root).first { it is KeyButton && it.isShown && (it.contentDescription == d || it.text.toString() == d) }.performClick(); idle(50) }
        /** One size of everything, wherever it is. */
        fun look(where: String) {
            for (v in all(root).filter { it.isShown }) when {
                v is TextView && v !is KeyButton && v.text.isNotEmpty() -> assertTrue("$where: \"${v.text}\" is ${v.textSize / dp}", Math.round(v.textSize / dp) in listOf(16, 15, 12))
                v is ImageView && v.colorFilter != null -> // not an app's own
                    (v.imageMatrix.mapRadius(v.drawable.bounds.width().toFloat()) / dp).let { size -> assertTrue("$where: an icon of $size", Math.round(size) in listOf(24, 20, 16)) }
            }
            for (v in all(root).filter { it.isShown && (it is EditText || it.contentDescription == "Clear") }) { var p: Any? = v; while (p is View && p !is TextBox) p = p.parent; assertTrue("$where: text is written outside a TextBox", p is TextBox) }
        }
        /** Its icon, words and X, from its own left and top. */
        fun shape(box: TextBox): List<Any> = (0 until box.childCount).map(box::getChildAt).let { (icon, words, clear) ->
            listOf(icon.left, icon.top, icon.width, words.left, words.paddingLeft, words.paddingTop, (words as TextView).textSize, words.currentHintTextColor, box.width - clear.right, clear.top, clear.width, clear.height, box.height) }
        val sheet = mutableListOf<Bitmap>()
        fun keep() { sheet += Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) } }
        look("Dock"); keep()
        /** The keyboard, every key and button of it in its place. */
        fun keyboard() = all(all(root).filterIsInstance<KeyboardPanel>().single()).filter { it.isShown && (it is KeyButton || it is ImageButton) }.map { listOf(it.contentDescription ?: (it as TextView).text.toString().lowercase(), at(it)) }
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); idle(900); val whole = keyboard(); assertTrue(whole.size > 50)
        val finders = all(root).filterIsInstance<Finder>(); assertEquals(2, finders.size)
        svc.clips.add("app note"); val seen = mutableListOf<Any>()
        for (from in com.omarchehab.topcase.core.Panel.entries) for (f in finders) {
            val which = "${f.javaClass.simpleName} from $from"
            show(a, from); idle(900); f.open(); idle(900); look(which); assertEquals("$which: the keyboard changed", whole, keyboard())
            val box = all(f).filterIsInstance<TextBox>().single(); val words = box.getChildAt(1) as TextView
            assertTrue(which, f.typing); assertTrue(which, words.hint.isNotEmpty() && words.hint != "Search"); assertFalse(which, box.clearable)
            seen.add(listOf(shape(box), at(box), at(all(f).single { it.contentDescription == "Back" }))); if (from == com.omarchehab.topcase.core.Panel.KEYBOARD) keep()
            assertTrue("$which: not a real text field", words is EditText)
            key("a"); assertTrue(which, box.clearable); assertEquals(which, "a", words.text.toString()); repeat(3) { key("Backspace") }; idle(900); assertTrue("$which: backspace closed it", f.isOpen && f.typing); key("Escape"); assertFalse(which, f.isOpen); idle(900)
            f.open(); idle(900); key("a"); a.onBackPressed(); assertFalse(which, f.isOpen); idle(900); assertEquals(which, from == com.omarchehab.topcase.core.Panel.KEYBOARD, all(root).filterIsInstance<KeyboardPanel>().single().isShown)
        }
        assertEquals(seen.toString(), 1, seen.distinct().size)
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); key("H"); idle(900); look("Draft"); val draft = all(root).filterIsInstance<DraftCard>().single(); assertTrue(draft.isShown && draft.clearable)
        assertEquals((seen[0] as List<*>)[0], shape(draft)); keep()
        all(root).first { it.contentDescription == "Menu" && it.isShown }.performClick(); idle(900); repeat(4) { Thread.sleep(40); idle(40) }; look("Menu"); keep()
        val across = if (root.width > root.height) 2 else sheet.size; val b = Bitmap.createBitmap((root.width + 40) * across, (root.height + 40) * ((sheet.size + across - 1) / across), Bitmap.Config.ARGB_8888); b.eraseColor(Color.GRAY)
        for ((i, s) in sheet.withIndex()) Canvas(b).drawBitmap(s, (root.width + 40f) * (i % across), (root.height + 40f) * (i / across), null)
        File(System.getenv("UICHECK_OUT"), "$name-siblings.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun siblingsPortrait() = siblings("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun siblingsLandscape() = siblings("landscape")
    /** Each hint has the icon of what it is about. The draft is offered when the keys come, and goes if nothing is typed. */
    private fun hints(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        fun says(t: String) = all(root).any { it is TextView && it.isShown && it.text.toString() == t }
        val displays = a.getSystemService(android.hardware.display.DisplayManager::class.java)
        val bar = all(root).first { it.contentDescription == "Menu" }.parent as ViewGroup
        fun icon() = Shadows.shadowOf(all(bar).first { it is ImageView && it !is ImageButton && it.isShown }.let { (it as ImageView).drawable }).createdFromResId
        assertTrue(says("Tap to turn on")); assertEquals(R.drawable.ic_power, icon())
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("displayManager").apply { isAccessible = true }.set(svc, displays)
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        assertTrue(says("Connect a monitor")); assertEquals(R.drawable.ic_monitor, icon())
        MainActivity::class.java.declaredMethods.first { it.name == "renderState" }.apply { isAccessible = true }.invoke(a, TopcaseService.State(com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1440, false))); idle(20)
        assertTrue(says("Moving. Two fingers scroll")); assertEquals(R.drawable.ic_pointer, icon()); shot(root, "$name-hint-pointer")
        fun press(d: String) { all(root).first { it.isShown && (it.contentDescription == d || (it as? Button)?.text?.toString() == d) }.performClick(); idle(50) }
        press("Right"); assertTrue(says("No window")); assertEquals(R.drawable.ic_window_right, icon()); idle(4100); assertEquals(R.drawable.ic_pointer, icon())
        read(a, true); assertEquals(R.drawable.ic_reader, icon()); shot(root, "$name-hint-reader"); read(a, false)
        val card = all(root).filterIsInstance<DraftCard>().single()
        press("Keyboard"); assertTrue(card.isShown); assertFalse(svc.draft.inUse); assertTrue(says("Click a text field to insert")); assertEquals(R.drawable.ic_text, icon()); idle(700); shot(root, "$name-hint-draft")
        idle(3000); assertTrue(card.isShown); idle(1000); assertFalse(card.isShown); assertEquals(R.drawable.ic_pointer, icon())
        svc.clips.add("Gate B12"); press("Clipboard"); assertFalse(card.isShown)
        press("Back"); assertTrue(card.isShown); press("H"); idle(4500); assertEquals("H", svc.draft.text); assertTrue(card.isShown) // typed in, so it stays
        press("Clipboard"); assertFalse(card.isShown); press("Back"); assertTrue(card.isShown); idle(4500) // one place to type at a time
        press("Backspace"); idle(50); assertFalse(card.isShown)
        press("Dock"); idle(50); assertFalse(card.isShown); press("Keyboard"); assertTrue(card.isShown)
        // a shortcut with nowhere to go says so, and Control doesn't outlive a change of panel
        idle(4500); press("Control"); press("W"); assertTrue(says("Click a text field first")); assertEquals("", svc.draft.text); idle(4100)
        press("Control"); press("Dock"); press("Keyboard"); idle(400); press("W"); assertEquals("W", svc.draft.text); press("Backspace"); idle(50)
        press("Control"); svc.front!!.clicked(true); press("W"); assertEquals("W", svc.draft.text); press("Backspace"); idle(50)
        // what was said before leaving isn't there on return, and neither is an empty draft
        fun call(m: String, vararg v: Any) = MainActivity::class.java.declaredMethods.first { it.name == m && it.parameterCount == v.size }.apply { isAccessible = true }.invoke(a, *v)
        press("Dock"); press("Right"); assertTrue(says("No window")); call("onPause"); call("onResume"); idle(50); assertFalse(says("No window"))
        // the clipboard borrows input focus from the monitor to see what was copied, and gives it back
        idle(1600); call("renderState", TopcaseService.State(com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1440, false)))
        fun takes() = a.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0
        for (arrives in listOf(true, false)) {
            call("focus", com.omarchehab.topcase.core.Focus.Event.Taken); assertFalse(takes()); press("Clipboard"); assertTrue(takes())
            if (arrives) { a.onWindowFocusChanged(true); assertFalse(takes()) }
            press("Back"); assertFalse(takes())
        }
        call("focus", com.omarchehab.topcase.core.Focus.Event.Gone); press("Clipboard"); a.onWindowFocusChanged(true); assertTrue(takes()); press("Back"); assertTrue(takes())
        // without a monitor there is one answer, already at the top
        call("renderState", TopcaseService.State(null)); press("Right"); assertTrue(says("Connect a monitor")); assertFalse(says("No window"))
        call("renderState", TopcaseService.State(com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1440, false))); press("Keyboard"); idle(700)
        // empty, it is in nobody's way
        var frames = 0; val pad = root.pad as TrackpadView; val real = pad.onPadFrame; pad.onPadFrame = { frames++; real?.invoke(it) }
        val at = IntArray(2).also(card::getLocationInWindow); val t = android.os.SystemClock.uptimeMillis()
        for (act in 0..1) root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, at[0] + card.width / 2f, at[1] + card.height / 2f, 0)); assertEquals(2, frames)
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun hintsPortrait() = hints("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun hintsLandscape() = hints("landscape")
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun hintsDay() = hints("day")
    /**
     * What comes up beside a keyboard or a mouse is what the table says, and the hand has the last word where it has a
     * choice: a keyboard keeps Topcase's away, a mouse puts the window buttons in the trackpad's place and takes reader mode.
     */
    private fun gears(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("displayManager").apply { isAccessible = true }.set(svc, a.getSystemService(android.hardware.display.DisplayManager::class.java))
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun beside(g: com.omarchehab.topcase.core.Gear) { svc.front!!.state(TopcaseService.State(com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1440, false), g)); idle(1500) }
        fun shown(d: String) = all(root).any { it.isShown && it.contentDescription == d }
        fun says(t: String) = all(root).any { it.isShown && it is TextView && it.text.toString() == t }
        fun press(d: String) { all(root).first { it.isShown && it.contentDescription == d }.performClick(); idle(1500) }
        fun panel() = if (all(root).any { it.isShown && it is DockPanel }) com.omarchehab.topcase.core.Panel.DOCK else com.omarchehab.topcase.core.Panel.KEYBOARD
        fun buttonsOnPad() = all(root).any { it.isShown && it is WindowButtons && it.parent === root }
        for (g in com.omarchehab.topcase.core.Gear.entries) for (from in com.omarchehab.topcase.core.Panel.entries) {
            beside(com.omarchehab.topcase.core.Gear.NONE); if (panel() != from) press(from.label)
            idle(4500); beside(g); val there = panel()
            assertEquals("$g $from", if (!g.keys) com.omarchehab.topcase.core.Panel.DOCK else g.panel ?: from, there)
            if (from.label == "Keyboard") shot(root, "$name-gear-${g.name.lowercase()}")
            assertEquals("$g: the switch", g.keys, shown(there.other.label))
            assertEquals("$g: the window buttons", !g.pad, buttonsOnPad())
            press("Menu"); repeat(4) { Thread.sleep(60); idle(60) } // it opens once it knows the size of the trace
            assertEquals("$g: reader mode", g.pad, says("Reader")); a.onBackPressed(); idle(500)
            if (g.keys) { press(there.other.label); assertEquals(there.other, panel()); beside(g); assertEquals("$g", there.other, panel()) }
            val now = panel()
            press("Clipboard"); beside(com.omarchehab.topcase.core.Gear.NONE); beside(g); assertTrue(shown("Back")); press("Back"); assertEquals("$g", g.panel ?: now, panel())
        }
        // not under a finger, but as soon as it is gone
        beside(com.omarchehab.topcase.core.Gear.NONE); if (panel().label != "Keyboard") press("Keyboard"); idle(4500)
        val t = android.os.SystemClock.uptimeMillis(); fun finger(act: Int) = root.dispatchTouchEvent(MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), act, root.width / 2f, root.height / 4f, 0))
        finger(MotionEvent.ACTION_DOWN); beside(com.omarchehab.topcase.core.Gear.KEYBOARD); assertEquals("Keyboard", panel().label); finger(MotionEvent.ACTION_CANCEL); idle(2000); assertEquals("Dock", panel().label)
        // a new start isn't a new connection: the hand's choice stays
        beside(com.omarchehab.topcase.core.Gear.NONE); press("Keyboard"); TopcaseService::class.java.getDeclaredField("gear").apply { isAccessible = true }.set(svc, com.omarchehab.topcase.core.Gear.MOUSE)
        val b = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get(); idle(1600)
        assertTrue(all(b.findViewById(android.R.id.content)).any { it.isShown && it.contentDescription == "Dock" })
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun gearsPortrait() = gears("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun gearsLandscape() = gears("landscape")
    /** The Dock turns into the keyboard for the clipboard, starting and ending as what is really there. A keyboard that is there stays as it is. */
    private fun clipWave(name: String, columns: Int) {
        sixApps(); RuntimeEnvironment.getApplication().getSharedPreferences("MainActivity", 0).edit().putString("dock_apps", "abcd".map { "app.$it/Main" }.joinToString("\n") + "\n\napp.e/Main\napp.f/Main").commit()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        listOf("lemon cake", "Flight 117, seat 14C", "See you at seven, by the fountain").forEach(svc.clips::add)
        val morph = all(root).filterIsInstance<Morph>().single()
        fun frame(): Bitmap { val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); root.draw(Canvas(b)); return b }
        fun press(d: String) { all(root).first { it.isShown && it.contentDescription == d }.performClick() }
        fun near(a: Bitmap, b: Bitmap): Float { var off = 0; var n = 0; for (y in 0 until a.height step 5) for (x in 0 until a.width step 5) { n++; val p = a.getPixel(x, y); val q = b.getPixel(x, y); if (maxOf(Math.abs(Color.red(p) - Color.red(q)), Math.abs(Color.green(p) - Color.green(q)), Math.abs(Color.blue(p) - Color.blue(q))) > 12) off++ }; return off.toFloat() / n }
        fun strip(of: String, frames: List<Bitmap>) {
            val w = root.width / 2; val h = root.height / 2; val b = Bitmap.createBitmap(w * columns, h * ((frames.size + columns - 1) / columns), Bitmap.Config.ARGB_8888); val c = Canvas(b)
            for ((i, f) in frames.withIndex()) c.drawBitmap(f, null, android.graphics.Rect(i % columns * w, i / columns * h, i % columns * w + w, i / columns * h + h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            File(System.getenv("UICHECK_OUT"), "$name-wave-$of.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        var t = 10_000L; morph.clock = { t }
        com.omarchehab.topcase.core.Panel.DOCK.let { p ->
            show(a, p); idle(4500); t += 2000; val runs = morph
            for ((of, d) in listOf("open" to "Clipboard", "close" to "Back")) {
                val before = frame(); press(d); idle(20); assertTrue("$p $of doesn't run", runs.isShown)
                val start = t; val film = (0..8).map { t = start + it * 40L; frame() }; strip("${p.name.lowercase()}-$of", listOf(before) + film)
                val draft = all(root).filterIsInstance<DraftCard>().single().takeIf { it.isShown } // offered at once
                // What is above the panel changes at once.
                val panel = all(root).first { if (p == com.omarchehab.topcase.core.Panel.DOCK) it is DockPanel else it is KeyboardPanel }; val keys = panel as? KeyboardPanel
                for (b in listOf(before, film[0])) Canvas(b).apply { drawRect(0f, 0f, root.width.toFloat(), root.height - panel.height.toFloat() + 60, Paint()); if (keys != null && keys.half > 0) drawRect(keys.gapLeft, 0f, keys.gapRight, root.height.toFloat(), Paint()) }
                for (b in listOf(before, film[0])) draft?.let { Canvas(b).drawRect(Rect(0, 0, it.width, it.height).also { r -> root.offsetDescendantRectToMyCoords(it, r); r.offset(0, it.translationY.toInt()) }, Paint()) }
                val from = near(before, film[0]); assertTrue("$p $of starts $from", from < 0.03f)
                t = start + 650; val end = frame(); idle(900); assertFalse(runs.isShown); val after = frame()
                val to = near(end, after); assertTrue("$p $of ends $to", to < 0.01f)
                t += 1000; idle(4500)
            }
        }
        // turned round halfway, and gone with a change of panels
        press("Clipboard"); idle(20); val start = t; t = start + 100; frame(); press("Back"); idle(20); assertTrue(morph.isShown); t = start + 900; frame(); idle(900); assertFalse(morph.isShown)
        for (v in all(root).filter { it is DockPanel || it is KeyboardPanel }) assertEquals(1f, v.alpha, 0f)
        // a keyboard that is there stays as it is, from the first frame
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); idle(4500); t += 2000
        val keys = all(root).filterIsInstance<KeyboardPanel>().single()
        fun own() = Bitmap.createBitmap(keys.width, keys.height, Bitmap.Config.ARGB_8888).also { keys.draw(Canvas(it)) }
        val still = own(); for (d in listOf("Clipboard", "Back")) { press(d); idle(20); assertFalse(morph.isShown); assertTrue("$d moved the keys", near(still, own()) < 0.03f); assertEquals(1f, keys.alpha, 0f); idle(900) }
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun wavePortrait() = clipWave("portrait", 5)
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun waveLandscape() = clipWave("landscape", 2)
    /** The clipboard opens from the Dock, and leads back to it. */
    private fun dockClips(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun named(d: String) = all(root).filter { it.isShown && (it.contentDescription == d || (it as? TextView)?.text?.toString() == d) }
        fun has(d: String) = named(d).isNotEmpty()
        fun press(d: String) { named(d).single().let { if (it.hasOnClickListeners()) it else it.parent as View }.performClick(); idle(900) }
        fun middle(d: String) = named(d).single().let { v -> IntArray(2).also(v::getLocationInWindow)[0] + v.width / 2 }
        val dock = all(root).filterIsInstance<DockPanel>().single()
        val at = middle("Clipboard")
        press("Clipboard"); shot(root, "$name-dock-clips-none"); assertTrue(has("Text you copy or cut here is kept here")); assertTrue(has("Escape")); assertFalse(has("Add an application"))
        press("Back"); assertTrue(has("Add an application")); assertFalse(has("Escape"))
        val clip = "See you at seven, by the fountain"
        listOf("Flight 117, seat 14C", "https://example.com/recipes/lemon-cake?serves=8", clip).forEach(svc.clips::add)
        press("Clipboard"); shot(root, "$name-dock-clips"); assertEquals(middle("Menu"), middle("Back")); assertFalse(dock.isShown)
        // it is live: one copied now comes first, whoever copied it
        svc.clips.add("Gate B12"); idle(400); assertTrue(has("Gate B12")); assertFalse(has(clip)); svc.clips.remove("Gate B12"); idle(50); assertFalse(has("Gate B12")); assertTrue(has(clip))
        (a.getSystemService("clipboard") as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(null, "From an app")); idle(400); assertTrue(has("From an app"))
        svc.clips.remove("From an app"); svc.takeCopied(); idle(50); assertFalse(has("From an app")) // and stays removed
        press(clip); assertTrue(has("Add an application")); assertEquals(clip, svc.draft.text)
        val kept = svc.clips.items.size; press("Clipboard"); press("End"); press("Flight 117, seat 14C"); assertEquals("Flight 117, seat 14C", svc.clips.items.first()); assertEquals(kept, svc.clips.items.size) // used last, so first
        press("Clipboard"); a.onBackPressed(); idle(50); assertTrue(has("Add an application")); assertFalse(a.isFinishing)
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); assertEquals(at, middle("Clipboard"))
        press("Clipboard"); shot(root, "$name-clips-back"); press("Back"); assertTrue(has("Shift"))
        val fan = all(root).filterIsInstance<Fan>().single()
        // it lasts until it is turned off, in every view, however often it is looked for a monitor that isn't there
        fun row(is_: String, not: String) { svc.front!!.state(TopcaseService.State(null)); idle(3000); assertEquals(is_ == "Pointer", fan.reader); assertFalse(has(is_)); assertFalse(has(not)) }
        read(a, true); row("Pointer", "Reader"); read(a, false); row("Reader", "Pointer"); read(a, true); row("Pointer", "Reader")
        press("Clipboard"); row("Pointer", "Reader"); press("Back"); row("Pointer", "Reader"); press("Dock"); row("Pointer", "Reader"); press("Clipboard"); row("Pointer", "Reader"); read(a, false); row("Reader", "Pointer")
        assertTrue(has("Back")); press("Back"); row("Reader", "Pointer"); press("Keyboard"); row("Reader", "Pointer") // the list stayed, as it is another matter
        read(a, true); svc.front!!.state(TopcaseService.State(com.omarchehab.topcase.core.DisplayInfo(3, 2560, 1440, false))); assertTrue(fan.reader); svc.front!!.state(TopcaseService.State(null)); assertTrue(fan.reader) // only the person ends it: not unplugging
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get(); idle(1600); assertTrue(svc.reader); assertTrue(all(again.findViewById<ViewGroup>(android.R.id.content)).filterIsInstance<Fan>().single().reader) // nor starting anew
    }
    /** The arrow on the monitor, on light and dark, moving and scrolling. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun pointer() {
        val b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val colors = listOf(Color.WHITE, Color.parseColor("#0D1117")).flatMapIndexed { row, ground -> listOf(false, true).mapIndexed { column, reads ->
            c.drawRect(column * 200f, row * 200f, column * 200f + 200, row * 200f + 200, Paint().apply { color = ground })
            val v = PointerView(RuntimeEnvironment.getApplication()).apply { reader = reads; measure(0, 0); layout(0, 0, measuredWidth, measuredHeight) }
            c.save(); c.translate(column * 200f + 40, row * 200f + 40); c.scale(2.5f, 2.5f); v.draw(c); c.restore()
            b.getPixel(column * 200 + 40 + (v.width * 2.5f * 0.2f).toInt(), row * 200 + 40 + (v.height * 2.5f * 0.4f).toInt())
        } }
        File(System.getenv("UICHECK_OUT"), "pointer.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(colors[0], colors[2]); assertEquals(colors[1], colors[3]); assertTrue(colors[0] != colors[1])
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun dockWhileReading() {
        val app = RuntimeEnvironment.getApplication(); val pm = Shadows.shadowOf(app.packageManager)
        fun idOf(n: String) = android.content.ComponentName("app.${n.lowercase()}", "Main")
        fun install(n: String) {
            val c = idOf(n)
            pm.addOrUpdateActivity(android.content.pm.ActivityInfo().apply { packageName = c.packageName; name = "Main"; nonLocalizedLabel = n; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = c.packageName } })
            pm.addIntentFilterForActivity(c, android.content.IntentFilter("android.intent.action.MAIN").apply { addCategory("android.intent.category.LAUNCHER") })
            pm.addActivityIcon(c, android.graphics.drawable.ColorDrawable(Color.CYAN))
        }
        for (names in listOf(listOf("Maps", "Music", "Notes", "Clock"), listOf("Radio"))) {
            val pinned = names.map { idOf(it).flattenToShortString() }
            AppCatalog::class.java.getDeclaredField("shared").apply { isAccessible = true }.set(null, null)
            app.getSharedPreferences("MainActivity", 0).edit().putString("dock_apps", com.omarchehab.topcase.core.DockApps(pinned).save()).commit()
            val screen = Robolectric.buildActivity(MainActivity::class.java).setup().visible(); val a = screen.get() // finds no apps yet, as before they are read
            val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0); idle(400)
            val row = all(root).filterIsInstance<DockRow>().single()
            fun seen(empty: Boolean) = (0 until row.childCount).map { row.getChildAt(it) }.filter { it.contentDescription != null && it.alpha > 0.3f && (it.contentDescription == "Add an application") == empty }
            val empty = seen(true).map { it.x }; assertEquals(if (pinned.size == 1) 2 else 0, empty.size); assertTrue(seen(false).isEmpty())
            shot(root, "dock-reading-${pinned.size}")
            names.forEach(::install); all(root).filterIsInstance<DockPanel>().single().refresh()
            for (i in 1..100) { Thread.sleep(20); idle(40); if (seen(false).size == pinned.size) break }
            idle(400); assertEquals(pinned.size, seen(false).size); assertEquals("nothing moves as they come", empty, seen(true).map { it.x })
            shot(root, "dock-read-${pinned.size}")
            names.forEach { pm.removeActivity(idOf(it)) }
            screen.pause().stop().destroy() // or what it still reads would change the next one's Dock
        }
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun dockClipsPortrait() = dockClips("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun dockClipsLandscape() = dockClips("landscape")
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun dockClipsDay() = dockClips("day")
    /** On its side the phone has the Dock in one row, and a half of the keyboard at each thumb with trackpad between. */
    private fun onSide(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun find(d: String) = all(root).filter { it.isShown && (it.contentDescription == d || (it as? Button)?.text?.toString() == d) }
        fun mid(v: View) = IntArray(2).also(v::getLocationInWindow).let { Pair(it[0] + v.width / 2f, it[1] + v.height / 2f) }
        fun touch(act: Int, vararg at: Pair<Float, Float>, from: Int = 0) { val t = android.os.SystemClock.uptimeMillis()
            val ids = Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = from + i } }; val c = Array(at.size) { i -> MotionEvent.PointerCoords().apply { x = at[i].first; y = at[i].second } }
            root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, at.size, ids, c, 0, 0, 1f, 1f, 0, 0, 0, 0)) }
        val pad = root.pad as TrackpadView; var frames = 0; val real = pad.onPadFrame; pad.onPadFrame = { frames++; real?.invoke(it) }
        // one row: nothing above or below anything else, nothing over anything else
        val row = listOf("Clipboard", "Left", "Center", "Right", "Add an application", "Keyboard", "Dictate").flatMap(::find).sortedBy { mid(it).first }; assertEquals(9, row.size)
        assertEquals(1, row.map { mid(it).second.toInt() / 4 }.distinct().size); for ((l, r) in row.zipWithNext()) assertTrue(mid(l).first + l.width / 2f <= 1 + mid(r).first - r.width / 2f)
        shot(root, "$name-side-dock"); val corner = listOf("Clipboard", "Keyboard", "Dictate").map { mid(find(it).single()).first }
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); shot(root, "$name-side-keyboard")
        assertEquals(corner, listOf("Clipboard", "Dock", "Dictate").map { mid(find(it).single()).first })
        val bar = all(root).first { it.contentDescription == "Menu" }.parent as View; val keys = all(root).filterIsInstance<KeyboardPanel>().single()
        assertTrue("${keys.top} ${bar.bottom}", keys.top >= bar.bottom); for (k in all(keys).filterIsInstance<KeyButton>().filter { it.isShown }) assertTrue(k.text.toString(), k.width > 0 && k.height >= 55)
        // between the halves it is trackpad down to the edge; on them it is keys
        val gap = Pair(root.width / 2f, root.height - 30f)
        touch(0, gap); touch(2, Pair(gap.first, gap.second - 200)); touch(1, Pair(gap.first, gap.second - 200)); assertEquals(3, frames); assertEquals("", svc.draft.text)
        fun key(k: String) = mid(find(k).first())
        val down = MotionEvent.ACTION_POINTER_DOWN or (1 shl 8); val up = MotionEvent.ACTION_POINTER_UP
        val h = key("H"); val e = key("E"); touch(0, h); touch(down, h, e); touch(up, h, e); touch(1, e, from = 1) // one thumb before the other has lifted
        idle(20); assertEquals("He", svc.draft.text); assertEquals(3, frames)
        for (s in find("Space")) { touch(0, mid(s)); touch(1, mid(s)); idle(20) }; assertEquals(2, find("Space").size); assertTrue(svc.draft.text, svc.draft.text.startsWith("He") && svc.draft.text.length > 2)
        // the draft is between them, in sight
        val card = all(root).filterIsInstance<DraftCard>().single(); assertTrue(card.isShown && (card.left >= keys.gapLeft) && (card.right <= keys.gapRight)); shot(root, "$name-side-draft")
        fun low() = root.height - IntArray(2).also(card::getLocationInWindow)[1] - card.height
        assertTrue(low() < 80 * a.resources.displayMetrics.density); val place = card.left to card.width; show(a, com.omarchehab.topcase.core.Panel.DOCK); assertEquals(place, card.left to card.width); shot(root, "$name-side-dock-draft"); show(a, com.omarchehab.topcase.core.Panel.KEYBOARD)
        // the clips are between the halves, and both type
        find("Clipboard").single().performClick(); idle(900); assertTrue(find("q").isNotEmpty() && find("Escape").isNotEmpty() && find("Copy").isEmpty()); shot(root, "$name-side-clips")
        val before = svc.draft.text; val words = all(root).filterIsInstance<SearchField>().single { it.isShown }
        for (k in listOf("q", "p")) { touch(0, key(k)); touch(1, key(k)); idle(20) }; assertTrue(all(words).any { (it as? TextView)?.text?.toString() == "qp" }); assertEquals(before, svc.draft.text)
        shot(root, "$name-side-search")
    }
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun sideLandscape() = onSide("landscape")
    @Test @Config(qualifiers = "w923dp-h411dp-land-420dpi") fun sideDay() = onSide("day")
    @Test @Config(qualifiers = "w740dp-h360dp-land-night-420dpi") fun sideSmall() = onSide("small")
    @Test @Config(qualifiers = "w640dp-h360dp-land-night-420dpi") fun sideSmallest() = onSide("smallest")
    /** The Dock becomes the keyboard and back: every moment of it, to look at. */
    private fun morph(name: String, columns: Int) {
        sixApps(); RuntimeEnvironment.getApplication().getSharedPreferences("MainActivity", 0).edit().putString("dock_apps", "abcd".map { "app.$it/Main" }.joinToString("\n") + "\n\napp.e/Main\napp.f/Main").commit()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get(); repeat(8) { Thread.sleep(40); idle(40) }
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val morph = all(root).filterIsInstance<Morph>().single(); val dock = all(root).filterIsInstance<DockPanel>().single(); val keys = all(root).filterIsInstance<KeyboardPanel>().single()
        fun frame(): Bitmap { val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); root.draw(Canvas(b)); return b }
        fun press(d: String) { all(root).first { it.isShown && it.contentDescription == d }.performClick() }
        fun strip(of: String, frames: List<Bitmap>) {
            val w = root.width / 2; val h = root.height / 2; val b = Bitmap.createBitmap(w * columns, h * ((frames.size + columns - 1) / columns), Bitmap.Config.ARGB_8888); val c = Canvas(b)
            for ((i, f) in frames.withIndex()) c.drawBitmap(f, null, android.graphics.Rect(i % columns * w, i / columns * h, i % columns * w + w, i / columns * h + h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            File(System.getenv("UICHECK_OUT"), "$name-morph-$of.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        fun near(a: Bitmap, b: Bitmap): Float { var off = 0; var n = 0; for (y in 0 until a.height step 7) for (x in 0 until a.width step 7) { n++; val p = a.getPixel(x, y); val q = b.getPixel(x, y); if (maxOf(Math.abs(Color.red(p) - Color.red(q)), Math.abs(Color.green(p) - Color.green(q)), Math.abs(Color.blue(p) - Color.blue(q))) > 12) off++ }; return off.toFloat() / n }
        var t = 10_000L; morph.clock = { t }
        for ((of, d) in listOf("open" to "Keyboard", "close" to "Dock")) {
            val before = frame(); press(d); idle(20); assertTrue("$of doesn't run", morph.isShown); assertEquals(of == "open", keys.isShown); assertEquals(of == "close", dock.isShown)
            val start = t; val film = (0..11).map { t = start + it * 32L; frame() }; strip(of, listOf(before) + film)
            assertTrue("${near(before, film[0])}", near(before, film[0]) < 0.01f) // it begins as what was there
            t = start + 600; val end = frame(); idle(800); assertFalse(morph.isShown); assertEquals(1f, dock.alpha, 0f); assertEquals(1f, keys.alpha, 0f)
            val after = frame(); assertTrue("${near(end, after)}", near(end, after) < 0.01f) // and ends as what stays
            t += 1000
        }
        // turned round halfway
        press("Keyboard"); idle(20); var start = t; val film = ArrayList<Bitmap>(); for (i in 0..4) { t = start + i * 32L; film += frame() }
        press("Dock"); idle(20); start = t; for (i in 0..8) { t = start + i * 32L; film += frame() }
        assertTrue("${near(film[4], film[5])}", near(film[4], film[5]) < 0.01f); strip("turn", film)
    }
    /** The new panel takes touches before it has been drawn once, the old one none, and pressing again turns it round. */
    private fun morphTouch(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        val morph = all(root).filterIsInstance<Morph>().single(); val keys = all(root).filterIsInstance<KeyboardPanel>().single(); val dock = all(root).filterIsInstance<DockPanel>().single()
        var frames = 0; val pad = root.pad as TrackpadView; val real = pad.onPadFrame; pad.onPadFrame = { frames++; real?.invoke(it) }
        fun mid(v: View) = IntArray(2).also(v::getLocationInWindow).let { Pair(it[0] + v.width / 2f, it[1] + v.height / 2f) }
        fun find(d: String) = all(root).first { it.isShown && (it.contentDescription == d || (it as? Button)?.text?.toString() == d) }
        fun tap(p: Pair<Float, Float>) { val t = android.os.SystemClock.uptimeMillis(); for (act in 0..1) root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, p.first, p.second, 0)) }
        fun frame() = root.draw(Canvas(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)))
        val places = all(dock).filter { it.isShown && it.contentDescription == "Add an application" }.size; assertEquals(places, dock.tiles.count { (it.parent as View).contentDescription == "Add an application" })
        val switch = mid(find("Keyboard")); val window = mid(find("Right")); var typed = ""
        tap(switch); idle(16); assertTrue(morph.isShown); assertEquals(0f, keys.alpha, 0f)
        tap(mid(find("H"))); idle(1); typed += "H"; assertEquals(typed, svc.draft.text); assertTrue(morph.isShown)
        tap(window); idle(1); assertFalse(all(root).any { it is TextView && it.isShown && it.text.toString() == "No window" }) // a key now, or trackpad
        frame(); val at = svc.draft.text
        // halfway, again at the same spot: back to the Dock, whose buttons are there at once
        tap(switch); idle(16); assertTrue(morph.isShown); assertTrue(dock.isShown); assertFalse(keys.isShown)
        frame(); frames = 0; tap(mid(find("Clipboard"))); idle(1); find("Back"); tap(mid(find("Back"))); idle(1); assertEquals(0, frames); assertEquals(at, svc.draft.text)
        for (i in 1..6) { tap(switch); idle(40); frame() }; assertTrue(dock.isShown) // as often as one likes
        idle(1500); assertFalse(morph.isShown); assertEquals(1f, dock.alpha, 0f); assertEquals(1f, keys.alpha, 0f)
        // the trackpad is free meanwhile
        tap(switch); idle(16); frames = 0; val card = all(root).filterIsInstance<DraftCard>().single(); tap(Pair(root.width / 2f, mid(card).second - card.height / 2f - 40)); assertEquals(2, frames)
        var t = android.os.SystemClock.uptimeMillis(); morph.clock = { t }; idle(1500); tap(mid(find("Dock"))); idle(16); frame(); t += 130; shot(root, "$name-morph-draft"); assertTrue(card.isShown); morph.clock = android.os.SystemClock::uptimeMillis; idle(1500); tap(mid(find("Keyboard"))); idle(16); assertTrue(morph.isShown)
        // going away ends it
        val turned = android.content.res.Configuration(a.resources.configuration).apply { orientation = 3 - orientation }
        a.onConfigurationChanged(turned); idle(50); assertFalse(morph.isShown); assertTrue(find("Shift").isShown)
        // a keyboard that comes or goes leaves everything as it is
        tap(mid(find("Clipboard"))); idle(1500); val field = all(root).filterIsInstance<android.widget.EditText>().first { it.isShown }; field.setText("hi")
        a.onConfigurationChanged(android.content.res.Configuration(turned).apply { keyboard = android.content.res.Configuration.KEYBOARD_QWERTY; navigation = android.content.res.Configuration.NAVIGATION_DPAD }); idle(50)
        assertTrue(field.isShown); assertEquals("hi", field.text.toString())
    }
    /** Without animations the panels change places at once. And while the apps are being read, nothing is drawn as missing. */
    @Test fun morphNone() {
        RuntimeEnvironment.getApplication().getSharedPreferences("MainActivity", 0).edit().putString("dock_apps", "app.a/Main\napp.b/Main\napp.c/Main\n\n").commit()
        AppCatalog::class.java.getDeclaredField("shared").apply { isAccessible = true }.set(null, null)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get(); val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val dock = all(root).filterIsInstance<DockPanel>().single(); val morph = all(root).filterIsInstance<Morph>().single()
        assertEquals(3, dock.tiles.size) // the window buttons
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.java).invoke(null, 0f)
        try {
            all(root).first { it.isShown && it.contentDescription == "Keyboard" }.performClick(); assertFalse(morph.isShown)
            val keys = all(root).filterIsInstance<KeyboardPanel>().single(); assertTrue(keys.isShown); assertEquals(1f, keys.alpha, 0f); assertFalse(dock.isShown)
        } finally { android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.java).invoke(null, 1f) }
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun morphTouchPortrait() = morphTouch("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun morphTouchLandscape() = morphTouch("landscape")
    /** Six applications on the Dock, each with its own color. */
    private fun sixApps() {
        val pm = Shadows.shadowOf(RuntimeEnvironment.getApplication().packageManager)
        for ((i, n) in "abcdef".withIndex()) {
            val c = android.content.ComponentName("app.$n", "Main")
            pm.addOrUpdateActivity(android.content.pm.ActivityInfo().apply { packageName = c.packageName; name = "Main"; nonLocalizedLabel = "$n"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = c.packageName } })
            pm.addIntentFilterForActivity(c, android.content.IntentFilter("android.intent.action.MAIN").apply { addCategory("android.intent.category.LAUNCHER") })
            pm.addActivityIcon(c, android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(Color.HSVToColor(floatArrayOf(i * 57f + 10, 0.6f, 0.9f))); setSize(96, 96) })
        }
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun morphPortrait() = morph("portrait", 7)
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun morphLandscape() = morph("landscape", 3)
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun morphDay() = morph("day", 7)
    /** Every open app spreads out on the monitor, from where its window is, and the one picked goes back over the others. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun windowsSpread() {
        sixApps(); val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val catalog = AppCatalog.of(a); catalog.refresh(); repeat(10) { Thread.sleep(50); idle(50) }; assertEquals(6, catalog.apps.size)
        Look.follow(a.resources.configuration)
        val at = listOf(Rect(0, 38, 1280, 1400), Rect(1280, 38, 2560, 1400), Rect(0, 38, 2560, 1400), Rect(500, 200, 1500, 1200), Rect(1700, 300, 2300, 1300))
        val cards = at.mapIndexed { i, r -> Spread.Card(catalog.apps[i], com.omarchehab.topcase.core.Pane(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat())) }
        val v = SpreadView(a, 2560f, 1440f, 1.5f, cards)
        v.measure(View.MeasureSpec.makeMeasureSpec(2560, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 2560, 1440)
        val to = SpreadView::class.java.getDeclaredField("spread").apply { isAccessible = true }
        for ((n, p) in listOf("start" to 0.1f, "way" to 0.5f, "open" to 1f)) { to.setFloat(v, p); if (p == 1f) v.hover(com.omarchehab.topcase.core.Point(1280f, 400f)); shot(v, "spread-$n") }
        val places = com.omarchehab.topcase.core.SpreadLayout.of(cards.map { it.from }, 2560f, 1440f, 60f, 48f)
        for ((i, p) in places.withIndex()) assertTrue(v.at(com.omarchehab.topcase.core.Point(p.x, p.y)) === cards[i])
        assertNull(v.at(com.omarchehab.topcase.core.Point(1f, 1f)))
        // closing turns around from wherever it is, and ends once
        to.setFloat(v, 0f); var ended = 0; v.go(1f) { ended += 10 }; idle(100); v.go(0f) { ended++ }; idle(400); assertEquals("once, and the way out may be over at once here", 1, ended % 10); assertEquals(0f, v.spread)
        // three fingers up, a click on a card, and the app comes forward; keys put it away
        val svc = Robolectric.buildService(TopcaseService::class.java).get(); val sent = mutableListOf<String>()
        fun field(n: String) = TopcaseService::class.java.getDeclaredField(n).apply { isAccessible = true }
        val spread = field("spread").get(svc) as Spread; val perform = TopcaseService::class.java.declaredMethods.first { it.name == "perform" }.apply { isAccessible = true }
        Spread::class.java.getDeclaredField("view").apply { isAccessible = true }.set(spread, v); v.leaving = false; to.setFloat(v, 1f); assertTrue(spread.isOpen)
        val sink = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.omarchehab.topcase.core.InputSink::class.java)) { _, m, _ -> sent += m.name; null } as com.omarchehab.topcase.core.InputSink
        val pointer = field("pointer").get(svc) as com.omarchehab.topcase.core.PointerController; pointer.setBounds(3, com.omarchehab.topcase.core.Bounds(2560f, 1440f)); monitor(svc, 3)
        field("pipeline").set(svc, com.omarchehab.topcase.core.InputPipeline(sink, pointer)); val here = v.at(pointer.positionFor(3))
        perform.invoke(svc, com.omarchehab.topcase.core.Fingers.Down(3, picks = true), listOf(com.omarchehab.topcase.core.GestureAction.LeftClick), 0L); assertEquals("nothing reaches the windows", emptyList<String>(), sent); assertFalse(spread.isOpen)
        val started = Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity; assertEquals(here?.app?.id?.substringBefore('/'), started?.component?.packageName)
        // what was held before the windows came is let go of where it belongs
        fun desk(vararg acts: com.omarchehab.topcase.core.GestureAction) = perform.invoke(svc, com.omarchehab.topcase.core.Fingers.Down(3, picks = false), acts.toList(), 0L)
        desk(com.omarchehab.topcase.core.GestureAction.DragStart); v.leaving = false; assertTrue(spread.isOpen); desk(com.omarchehab.topcase.core.GestureAction.DragEnd); assertEquals(listOf("grab", "drop"), sent); spread.close(); sent.clear()
        // a finger put down before there was a monitor clicks nothing on it
        fun pad(p: com.omarchehab.topcase.core.PadPhase, ms: Long) = svc.submitPadFrame(com.omarchehab.topcase.core.PadFrame(p, 1, 50f, 50f, ms))
        monitor(svc, -1); pad(com.omarchehab.topcase.core.PadPhase.DOWN, 1000); monitor(svc, 3); pad(com.omarchehab.topcase.core.PadPhase.UP, 1050); idle(300); assertEquals(emptyList<String>(), sent)
        // put away before it was there, it doesn't come
        val ways = listOf<() -> Unit>({ spread.close() }, { spread.remove() }, { svc.act(com.omarchehab.topcase.core.KeyAct.NOTHING, com.omarchehab.topcase.core.Key.Text("a")) }, { spread.ask() })
        for (w in ways) { val wanted = spread.ask(); assertTrue(wanted()); w(); assertFalse(wanted()) }
        // a mouse on the monitor itself lights a card and picks it
        val picked = mutableListOf<com.omarchehab.topcase.core.Point>(); val m = SpreadView(a, 2560f, 1440f, 1.5f, cards) { picked += it }; val card = places[1]
        fun mouse(act: Int) = MotionEvent.obtain(0, 0, act, card.x, card.y, 0)
        m.onHoverEvent(mouse(MotionEvent.ACTION_HOVER_MOVE)); assertEquals(1, SpreadView::class.java.getDeclaredField("lit").apply { isAccessible = true }.get(m))
        m.onTouchEvent(mouse(MotionEvent.ACTION_DOWN)); assertEquals(0, picked.size); m.onTouchEvent(mouse(MotionEvent.ACTION_UP)); assertEquals(listOf(com.omarchehab.topcase.core.Point(card.x, card.y)), picked)
    }
    /** While Topcase is off, what needs it leads to where it is turned on. */
    @Test fun offLeadsToOn() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0); idle(50)
        fun opened() = Shadows.shadowOf(a).nextStartedActivity?.action
        for (t in listOf("Notifications")) {
            all(root).first { it.isShown && it.contentDescription == t }.performClick(); idle(50)
            assertEquals(t, android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, opened())
        }
        all(root).first { it.contentDescription == "Dictate" }.performClick(); idle(50)
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, opened())
    }

    /** Without a monitor, Notifications opens the phone's own. */
    @Test fun notificationsWithoutMonitor() {
        val svc = Robolectric.buildService(TopcaseService::class.java).create().get()
        assertFalse(svc.hasMonitor); svc.openNotifications()
        assertEquals(listOf(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS), Shadows.shadowOf(svc).globalActionsPerformed)
    }

    /** A finger on the Dock, between its buttons, is lit like anywhere else. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun glowOnDock() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        idle(50); val row = all(root).filterIsInstance<DockRow>().single(); val at = IntArray(2).also(row::getLocationInWindow)
        val x = at[0] + 60f; val y = at[1] + row.height / 2f
        fun light(): Float { val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); root.draw(Canvas(b)); return Color.luminance(b.getPixel(x.toInt(), y.toInt())) }
        val dark = light(); val t = android.os.SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(t, t, 0, x, y, 0)); idle(100)
        assertTrue(light() > dark + 0.03f); shot(root, "glow-dock")
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun fanPortrait() = fan("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun fanLandscape() = fan("landscape")
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun fanDay() = fan("day")
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun portrait() = run("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun landscape() = run("landscape")
    /** One picture per interaction, side by side, each also checked for its color. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun glow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val w = 420; val sheet = Bitmap.createBitmap(w * 5, 500, Bitmap.Config.ARGB_8888); val out = Canvas(sheet)
        var one = 210f // where a lone finger is
        fun touch(v: View, action: Int, vararg ys: Float) {
            val props = Array(ys.size) { i -> MotionEvent.PointerProperties().apply { id = i } }
            val at = Array(ys.size) { i -> MotionEvent.PointerCoords().apply { x = if (ys.size == 1) one else 130f + 160 * i; y = ys[i]; pressure = 1f; size = 1f } }
            val t = android.os.SystemClock.uptimeMillis()
            MotionEvent.obtain(t, t, action, ys.size, props, at, 0, 0, 1f, 1f, 0, 0, 0, 0).let { v.dispatchTouchEvent(it); it.recycle() }
        }
        val second = MotionEvent.ACTION_POINTER_DOWN or (1 shl 8); val lift = MotionEvent.ACTION_POINTER_UP or (1 shl 8)
        val acts = listOf<(View) -> Unit>(
            { v -> touch(v, 0, 250f); idle(20); touch(v, 2, 290f) },
            { v -> touch(v, 0, 250f); idle(40); touch(v, 1, 250f); idle(90) },
            { v -> touch(v, 0, 250f); touch(v, second, 250f, 250f); idle(40); touch(v, lift, 250f, 250f); idle(90) },
            { v -> touch(v, 0, 200f); touch(v, second, 200f, 200f); idle(20); touch(v, 2, 260f, 260f) },
            { v -> touch(v, 0, 250f); idle(40); touch(v, 1, 250f); idle(90); touch(v, 0, 250f); idle(20); touch(v, 2, 290f); idle(400) })
        val lit = listOf(210 to 290, 210 to 250, 130 to 250, 290 to 260, 210 to 290)
        for ((i, act) in acts.withIndex()) {
            one = if (i == 2 || i == 3) 130f else 210f
            val inner = TrackpadView(a); val pad = LivingSurface(a).apply { addView(inner); this.pad = inner }; val f = FrameLayout(a); a.setContentView(f); f.addView(pad, w, 500); idle(50); act(pad)
            val b = Bitmap.createBitmap(w, 500, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(0xFF0B0F15.toInt()); pad.draw(this) }
            out.drawBitmap(b, (i * w).toFloat(), 0f, null)
            val got = b.getPixel(lit[i].first, lit[i].second); val want = TouchGlow.color(com.omarchehab.topcase.core.Interaction.entries[i])
            fun hue(c: Int) = FloatArray(3).also { Color.colorToHSV(c, it) }[0]
            assertTrue("$i bright ${Integer.toHexString(got)}", Color.luminance(got) > 0.03f); assertEquals("$i", hue(want), hue(got), 12f)
            // gone once lifted
            if (i == 0 || i == 4) touch(pad, 1, 290f); if (i == 3) touch(pad, lift, 260f, 260f)
            idle(500); b.eraseColor(Color.BLACK); pad.draw(Canvas(b)); assertEquals("$i fades", Color.BLACK, b.getPixel(lit[i].first, lit[i].second))
        }
        File(System.getenv("UICHECK_OUT"), "glow.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun dock(name: String) {
        val app = RuntimeEnvironment.getApplication(); val pm = Shadows.shadowOf(app.packageManager)
        val names = listOf("Calendar", "Chrome", "Claude", "Files", "Gmail", "Maps", "Messages", "Gallery", "Photos", "Settings", "Music", "Radio", "Tasks", "Terminal", "Voice", "YouTube", "Clock", "Camera", "Notes", "Phone", "Play Store", "Weather", "Wallet", "Drive", "Authenticator of codes", "Calculator", "Contacts", "Recorder")
        for ((i, n) in names.withIndex()) {
            val c = android.content.ComponentName("app.${n.lowercase().replace(' ', '.')}", "Main")
            val ai = android.content.pm.ActivityInfo().apply { packageName = c.packageName; this.name = "Main"; nonLocalizedLabel = n; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = c.packageName } }
            pm.addOrUpdateActivity(ai)
            pm.addIntentFilterForActivity(c, android.content.IntentFilter("android.intent.action.MAIN").apply { addCategory("android.intent.category.LAUNCHER"); if (n == "Chrome") addCategory("android.intent.category.APP_BROWSER") })
            pm.addActivityIcon(c, android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(Color.HSVToColor(floatArrayOf(i * 47f % 360, 0.6f, 0.9f))); setSize(96, 96) })
        }
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        fun field(n: String) = TopcaseService::class.java.getDeclaredField(n).apply { isAccessible = true }
        field("instance").set(null, svc); idle(1600)
        fun one(d: String) = all(root).first { it.contentDescription == d && it.isShown }
        fun has(d: String) = all(root).any { it.contentDescription == d && it.isShown }
        fun mid(v: View) = IntArray(2).also { v.getLocationInWindow(it) }.let { Pair(it[0] + v.width / 2f, it[1] + v.height / 2f) }
        fun touch(act: Int, p: Pair<Float, Float>) { val t = android.os.SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, p.first, p.second, 0)) }
        val row = all(root).filterIsInstance<DockRow>().single()
        fun icons() = (0 until row.childCount).map { row.getChildAt(it) }.filter { it.contentDescription != null && it.contentDescription != "Add an application" && it.alpha > 0.5f }.sortedBy { it.x }.map { it.contentDescription.toString() }
        fun drag(from: View, to: Pair<Float, Float>, shot: String? = null) {
            val p = mid(from); touch(0, p); idle(700); touch(2, Pair(p.first, p.second + (to.second - p.second) / 2)); touch(2, to); idle(250)
            if (shot != null) shot(root, shot); touch(1, to); idle(600)
        }
        fun places() = (0 until row.childCount).map { row.getChildAt(it) }.filter { it.contentDescription == "Add an application" && it.alpha > 0.3f }
        fun item(n: String) = all(root).filterIsInstance<android.widget.TextView>().firstOrNull { it.isShown && it.text.toString() == n }?.parent as View?
        fun menu() { one("Menu").performClick(); repeat(6) { Thread.sleep(40); idle(40) } }
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); menu(); assertNull(item("Applications")); one("Applications"); item("Feedback")!!; a.onBackPressed(); show(a, com.omarchehab.topcase.core.Panel.DOCK); repeat(6) { Thread.sleep(60); idle(60) }
        fun tile(n: String) = all(root).filterIsInstance<AppList>().single().let { s -> all(s).first { it.contentDescription == n } }
        fun icon(n: String) = (0 until row.childCount).map { row.getChildAt(it) }.first { it.contentDescription == n && it.alpha > 0.5f }
        fun after(n: String) = mid(icon(n)).let { Pair(it.first + icon(n).width * 0.8f, it.second) }
        // starts empty; an empty place opens the list, and so does the menu
        assertTrue(icons().isEmpty()); assertEquals(3, places().size); shot(root, "$name-dock-start")
        places()[1].let { touch(0, mid(it)); touch(1, mid(it)); idle(400) }; assertTrue(has("Back")); one("Back").performClick(); idle(50)
        menu(); shot(root, "$name-dock-menu"); a.onBackPressed(); idle(400); one("Applications").performClick(); idle(50); assertTrue(has("Back"))
        val opened = Shadows.shadowOf(app)
        fun appList() { if (!has("Back")) { one("Applications").performClick(); idle(50) } }
        appList(); assertTrue(has("Calculator")); shot(root, "$name-dock-all")
        one("Calculator").performClick(); idle(50); assertNull(opened.nextStartedActivity); assertFalse(has("Back")); assertTrue(all(root).any { it is TextView && it.isShown && it.text.toString() == "Connect a monitor" }); appList() // no monitor, which it says in sight
        monitor(svc, 3); plug(svc)
        // opening makes recents, newest first
        for (n in listOf("Calculator", "Calendar", "Camera")) { appList(); one(n).performClick(); idle(400); assertEquals("app.${n.lowercase()}", opened.nextStartedActivity.component!!.packageName); assertFalse(has("Back")) }
        assertEquals(listOf("Camera", "Calendar", "Calculator"), icons()); assertEquals(3, places().size)
        appList(); drag(tile("Chrome"), mid(places()[0]), "$name-dock-first"); one("Back").performClick(); idle(400); assertEquals(2, places().size)
        assertEquals(listOf("Chrome", "Camera", "Calendar", "Calculator"), icons()); shot(root, "$name-dock")
        // scrolling the list is silent; lifting an icon buzzes
        appList(); tile("Clock").let { t ->
            val buzz = { Shadows.shadowOf(t).lastHapticFeedbackPerformed() }; val none = buzz(); val p = mid(t)
            touch(0, p); touch(2, Pair(p.first, p.second - 150)); touch(2, Pair(p.first, p.second - 200)); touch(1, Pair(p.first, p.second - 200)); idle(900); assertEquals(none, buzz())
            val q = mid(t); touch(0, q); assertEquals(none, buzz()); idle(700); assertEquals(android.view.HapticFeedbackConstants.LONG_PRESS, buzz()); touch(1, q); idle(400)
        }
        // hold and drag from the list: pins, doesn't scroll, doesn't open
        appList(); drag(tile("Clock"), after("Chrome"), "$name-dock-drag"); assertEquals(listOf("Chrome", "Clock"), icons().take(2)); assertTrue(has("Back")); assertNull(opened.nextStartedActivity)
        drag(tile("Contacts"), Pair(mid(tile("Contacts")).first + 20, mid(tile("Camera")).second)); assertFalse("Contacts" in icons()) // dropped in the list
        one("Back").performClick(); idle(50)
        drag(icon("Chrome"), after("Clock")); assertEquals(listOf("Clock", "Chrome"), icons().take(2)) // reorder
        drag(icon("Camera"), Pair(2f + root.width / 2f - 400f, mid(row).second)); assertEquals(listOf("Camera", "Clock", "Chrome"), icons().take(3)) // pin a recent
        // held above the Dock, where the finger doesn't hide the icons, it still reorders; only far up it comes off
        drag(icon("Clock"), Pair(mid(icon("Chrome")).first, mid(row).second - 230f), "$name-dock-above"); assertEquals(listOf("Camera", "Chrome", "Clock"), icons().take(3))
        drag(icon("Clock"), Pair(root.width / 2f, root.height * 0.15f), "$name-dock-unpin"); assertEquals(listOf("Camera", "Chrome", "Clock"), icons().take(3)); assertEquals(1, places().size) // recent now
        drag(icon("Clock"), Pair(root.width / 2f, root.height * 0.15f)); assertFalse("Clock" in icons()) // and a recent one goes
        mid(icon("Camera")).let { touch(0, it); idle(700); assertNotNull(item("Unpin")); assertNull(item("Quit")); touch(1, it) }; idle(400); a.onBackPressed(); idle(50) // not open: nothing to quit
        (field("openApps").get(svc) as com.omarchehab.topcase.core.OpenApps).see(listOf("camera", "chrome").map { com.omarchehab.topcase.core.DeskWindow(1, "app.$it", 0, 0, 900, 900) })
        // and has a bar under its icon, as in Android's taskbar
        svc.front!!.openAppsChanged(); idle(400); shot(root, "$name-dock-open")
        fun bar(n: String) = (icon(n) as ViewGroup).getChildAt(1)
        for (n in listOf("Camera", "Chrome")) { val b = bar(n); val i = icon(n); assertEquals(n, 1f, b.alpha); assertEquals("Open", i.stateDescription); assertTrue("$n: under its icon, in its row", b.y >= i.height / 2f + DockRow.ICON_DP / 2f * all(i).first { it is FrameLayout && it !== i }.scaleX * b.resources.displayMetrics.density && b.y + b.height <= i.height) }
        for (i in icons().filter { it != "Camera" && it != "Chrome" }) assertEquals(i, 0f, bar(i).alpha)
        mid(icon("Camera")).let { touch(0, it); idle(700); assertNotNull(item("Quit")); touch(1, it) }; idle(400) // held still: its actions, which stay
        shot(root, "$name-dock-actions"); assertNotNull(item("Quit")); assertEquals("Camera", icons()[0]); assertNull(opened.nextStartedActivity)
        touch(0, Pair(root.width / 2f, root.height * 0.3f)); touch(1, Pair(root.width / 2f, root.height * 0.3f)); idle(400); assertNull(item("Quit"))
        val before = icons()
        fun act(n: String, what: String) { mid(icon(n)).let { touch(0, it); idle(700); touch(1, it) }; idle(400); mid(item(what)!!).let { touch(0, it); touch(1, it) }; idle(400); assertNull(item(what)) }
        act("Camera", "Unpin"); assertEquals(before - "Camera", icons().filter { it in before && it != "Camera" }); assertEquals(listOf("Chrome", "Camera"), icons().take(2)); assertEquals(2, places().size)
        act("Calendar", "Pin"); assertEquals(listOf("Chrome", "Calendar"), icons().take(2))
        mid(icon("Chrome")).let { touch(0, it); idle(700); touch(2, Pair(it.first + 60, it.second)); idle(50); assertNull(item("Quit")); touch(2, it); touch(1, it) }; idle(400) // moving on drags
        assertEquals(listOf("Chrome", "Calendar"), icons().take(2))
        // a covered app is brought to the front to close it; here no window ever comes, so it gives up
        act("Chrome", "Quit"); assertEquals("app.chrome", opened.nextStartedActivity.component!!.packageName); idle(4000); assertNull(opened.nextStartedActivity)
        act("Camera", "Remove"); assertFalse("Camera" in icons()); appList(); one("Camera").performClick(); idle(400); while (opened.nextStartedActivity != null) Unit; assertEquals("Camera", icons()[2])
        for (n in 1..2) drag(icon("Calendar"), Pair(root.width / 2f, root.height * 0.15f)); assertFalse("Calendar" in icons())
        appList(); drag(tile("Camera"), Pair(mid(row).first - 300f, mid(row).second)); one("Back").performClick(); idle(50); assertEquals(setOf("Camera", "Chrome"), icons().take(2).toSet())
        appList(); for (n in listOf("Clock", "Contacts", "Drive", "Files")) { if (name == "landscape" && !tile(n).isShown) continue; drag(tile(n), after("Chrome")) }
        val six = icons().take(6); assertTrue(six.toString(), six.containsAll(listOf("Camera", "Chrome", "Clock", "Contacts", "Drive", "Files")))
        shot(root, "$name-dock-six"); for (n in listOf("Claude", "Calculator")) drag(tile(n), after("Chrome"))
        val eight = icons().take(8); assertTrue(eight.toString(), eight.containsAll(six + "Claude" + "Calculator"))
        drag(tile("Calendar"), after("Chrome")); assertEquals(eight, icons().take(8)); assertFalse("Calendar" in icons()) // more wouldn't leave each 48 dp
        one("Back").performClick(); idle(50); shot(root, "$name-dock-full")
        for (v in (0 until row.childCount).map { row.getChildAt(it) }.filter { it.alpha > 0.5f }) assertTrue(v.x >= 0 && v.x + v.width <= row.width && v.width >= (48 * a.resources.displayMetrics.density).toInt() && v.height >= v.width)
        act("Claude", "Unpin"); assertEquals("Claude", icons()[7]); shot(root, "$name-dock-seven")
        icon("Chrome").let { touch(0, mid(it)); touch(1, mid(it)); idle(400) }; assertEquals("app.chrome", opened.nextStartedActivity.component!!.packageName) // still a button
        field("instance").set(null, null)
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun dockPortrait() = dock("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun dockLandscape() = dock("landscape")
    /** Type in the app list, and the app comes. Nothing typed there reaches the monitor. */
    private fun search(name: String) {
        val app = RuntimeEnvironment.getApplication(); val pm = Shadows.shadowOf(app.packageManager)
        val names = listOf("Almanac", "Beacon", "Calculator", "Calendar", "Camera", "Canvas", "Clock", "Compass", "Contacts", "Files", "Garden", "Harbor", "Lantern", "Letters", "Maps", "Meadow", "Messages", "Music Box", "Notes", "Orbit", "Phone", "Photos", "Postbox", "Quill", "Radio", "Settings", "Signal Lamp", "Tides", "Voyage", "Weather", "Willow", "Zephyr",
            "Ash", "Birch", "Cedar", "Dune", "Elm", "Fern", "Glade", "Heath", "Isle", "Juniper")
        for ((i, n) in names.withIndex()) {
            val c = android.content.ComponentName("app.${n.lowercase().replace(' ', '.')}", "Main")
            pm.addOrUpdateActivity(android.content.pm.ActivityInfo().apply { packageName = c.packageName; this.name = "Main"; nonLocalizedLabel = n; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = c.packageName } })
            pm.addIntentFilterForActivity(c, android.content.IntentFilter("android.intent.action.MAIN").apply { addCategory("android.intent.category.LAUNCHER") })
            if (n == "Postbox") pm.addIntentFilterForActivity(c, android.content.IntentFilter("android.intent.action.SENDTO").apply { addCategory("android.intent.category.DEFAULT"); addDataScheme("mailto") })
            pm.addActivityIcon(c, android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(Color.HSVToColor(floatArrayOf(i * 47f % 360, 0.6f, 0.9f))); setSize(96, 96) })
        }
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        fun field(n: String) = TopcaseService::class.java.getDeclaredField(n).apply { isAccessible = true }
        field("instance").set(null, svc); idle(1600); monitor(svc, 3); plug(svc)
        fun one(d: String) = all(root).first { it.contentDescription == d && it.isShown }
        fun has(d: String) = all(root).any { it.contentDescription == d && it.isShown }
        fun says(t: String) = all(root).any { it is TextView && it.isShown && it.text.toString() == t }
        fun settle() = repeat(6) { Thread.sleep(40); idle(40) }
        show(a, com.omarchehab.topcase.core.Panel.DOCK)
        val catalog = MainActivity::class.java.getDeclaredMethod("getCatalog").apply { isAccessible = true }.invoke(a) as AppCatalog
        for (i in 1..200) { settle(); if (catalog.search.find("mail").isNotEmpty()) break } // read in the background
        fun mid(v: View) = IntArray(2).also { v.getLocationInWindow(it) }.let { Pair(it[0] + v.width / 2f, it[1] + v.height / 2f) }
        fun touch(act: Int, p: Pair<Float, Float>) { val t = android.os.SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, p.first, p.second, 0)) }
        val apps = all(root).filterIsInstance<AppList>().single(); val scroll = all(apps).filterIsInstance<ScrollView>().single()
        val row = all(root).filterIsInstance<DockRow>().single()
        fun tiles() = all(scroll).filter { it is LinearLayout && it.contentDescription != null }.map { it.contentDescription.toString() }
        fun key(k: String) { all(root).filterIsInstance<Button>().first { it.isShown && (it.text.toString() == k || it.contentDescription == k) }.performClick(); idle(50) }
        fun type(s: String) { for (c in s) if (c == ' ') key("Space") else key(c.toString()) }
        fun open() { all(row).first { it.contentDescription == "Add an application" && it.isShown }.performClick(); idle(50) }
        val started = Shadows.shadowOf(app)

        val field = all(apps).filterIsInstance<SearchField>().single()
        open(); assertTrue(has("Enter")); assertFalse(row.isShown); assertTrue(all(root).any { it is Button && it.isShown && it.text.toString() == "Escape" }); assertTrue(has("Clipboard"))
        assertEquals(names.size, tiles().size); shot(root, "$name-search-empty")
        key("Enter"); assertNull(started.nextStartedActivity) // nothing asked for yet
        // touched on the glass, every key types itself
        for (k in "qwertyuiopasdfghjklzxcvbnm") {
            val b = all(root).filterIsInstance<KeyButton>().first { it.isShown && it.text.toString() == k.toString() }
            for (part in listOf(0.2f, 0.5f, 0.8f)) { val at = mid(b).let { Pair(it.first, it.second + (part - 0.5f) * b.height) }; touch(0, at); touch(1, at); idle(20); assertTrue("$k at $part", says(k.toString())); key("Backspace") }
        }
        type("ca"); assertEquals(setOf("Calculator", "Calendar", "Camera", "Canvas"), tiles().take(4).toSet()); assertTrue(says("ca")); shot(root, "$name-search")
        val keysTop = IntArray(2).also { (one("Enter").parent.parent as View).getLocationInWindow(it) }[1]
        val first = all(scroll).first { it.contentDescription == tiles()[0] }; assertTrue(IntArray(2).also(first::getLocationInWindow)[1] + first.height <= keysTop) // above the keys
        key("Backspace"); key("Backspace"); assertEquals(names.size, tiles().size)
        assertFalse(has("Clear")); type("orb"); one("Clear").performClick(); idle(50); assertTrue(has("Enter")); assertFalse(has("Clear")); assertEquals(names.size, tiles().size)
        type("mail"); assertEquals("Postbox", tiles()[0]); shot(root, "$name-search-meaning"); repeat(4) { key("Backspace") }
        type("zzx"); assertTrue(tiles().isEmpty()); assertTrue(says("Nothing like it")); shot(root, "$name-search-nothing"); key("Enter"); assertNull(started.nextStartedActivity); assertTrue(says("zzx"))
        // backspace only erases, and the arrow leads back, whatever was typed
        repeat(5) { key("Backspace") }; assertTrue(has("Back")); assertEquals(names.size, tiles().size); one("Back").performClick(); idle(50); assertFalse(has("Back")); assertFalse(has("Enter")); assertTrue(row.isShown)
        open(); type("n"); one("Back").performClick(); idle(50); assertTrue(row.isShown); assertFalse(has("Back"))
        // Enter opens the first, and the Dock is back
        open(); type("music b"); key("Enter")
        assertEquals("app.music.box", started.nextStartedActivity.component!!.packageName); assertFalse(has("Back")); assertTrue(row.isShown); assertFalse(has("Enter")); assertTrue(tiles().isEmpty())
        val kept = a.getPreferences(0).all.toString(); assertTrue(kept, "app.music.box" in kept && "music b" !in kept)
        open(); idle(300)
        val (x, y) = mid(scroll).let { Pair(it.first, IntArray(2).also(scroll::getLocationInWindow)[1] + 20f) }
        // holding one found puts the Dock back under the finger, to drop it on
        type("orbit"); val tile = all(scroll).first { it.contentDescription == "Orbit" }; val p = mid(tile)
        touch(0, p); idle(700); assertTrue(row.isShown); val to = mid(all(row).first { it.contentDescription == "Add an application" })
        touch(2, Pair(p.first, (p.second + to.second) / 2)); touch(2, to); idle(250); shot(root, "$name-search-drag"); touch(1, to); idle(600)
        assertTrue(all(row).any { it.contentDescription == "Orbit" && it.alpha > 0.5f }); assertTrue(says("orbit")); assertFalse(has("Enter"))
        field.performClick(); idle(50); assertTrue(has("Enter")); assertEquals("Orbit", tiles()[0])
        a.onBackPressed(); idle(50); assertFalse(has("Back")); assertTrue(row.isShown); open(); idle(900)
        // however it is let go, a whole row is at the top, with its icons
        val tall = (all(scroll).first { it.contentDescription == "Ash" }.parent as View).height
        val most = scroll.height - scroll.paddingBottom - 60f
        for (d in listOf(60f, 130f, 170f, 900f).map { it.coerceAtMost(most) }) { val from = Pair(x, y + 10 + d); touch(0, from); idle(20); for (i in 1..4) { touch(2, Pair(x, from.second - d * i / 4)); idle(16) }
            touch(1, Pair(x, from.second - d)); idle(3500); assertEquals("$d at ${scroll.scrollY}", 0, scroll.scrollY % tall) }
        assertTrue(scroll.scrollY > 0); shot(root, "$name-search-rest")
        a.onBackPressed(); idle(50); assertFalse(has("Back")); field("instance").set(null, null)
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun searchPortrait() = search("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun searchLandscape() = search("landscape")
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun searchDay() = search("day")

    /** The pad owns a touch that starts on it; a control only one that starts on it. */
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun touchRules() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LivingSurface
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun byDesc(d: String) = all(root).first { it.contentDescription == d && it.isShown }
        fun mid(v: View) = IntArray(2).also { v.getLocationInWindow(it) }.let { Pair(it[0] + v.width / 2f, it[1] + v.height / 2f) }
        fun touch(action: Int, vararg p: Pair<Float, Float>) {
            val props = Array(p.size) { i -> MotionEvent.PointerProperties().apply { id = i } }
            val at = Array(p.size) { i -> MotionEvent.PointerCoords().apply { x = p[i].first; y = p[i].second; pressure = 1f; size = 1f } }
            val t = android.os.SystemClock.uptimeMillis()
            MotionEvent.obtain(t, t, action, p.size, props, at, 0, 0, 1f, 1f, 0, 0, 0, 0).let { root.dispatchTouchEvent(it); it.recycle() }
        }
        var ticks = 0; root.tick = { ticks++ }
        var frames = 0; (root.pad as TrackpadView).onPadFrame = { frames++ }
        val mode = byDesc("Menu"); val pad = Pair(500f, 1200f)
        fun opened() = all(root).any { it is TextView && it.isShown && it.text.toString() == "Feedback" }
        fun same() { repeat(4) { Thread.sleep(40); idle(40) }; assertFalse(opened()) }
        // pad to button: one tick, no press, no click
        touch(0, pad); touch(2, Pair(500f, 600f)); assertEquals(0, ticks); touch(2, mid(mode)); touch(2, mid(mode)); assertEquals(1, ticks)
        idle(80); shot(root, "touch-wander"); assertFalse(mode.isPressed); assertEquals(1f, mode.scaleX); touch(1, mid(mode)); idle(50); same(); assertEquals(5, frames)
        // ... but the light goes along, over the button
        fun brightest(v: View): Float { val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); root.draw(Canvas(b)); val m = mid(v)
            return (-30..30).flatMap { dx -> (-20..20).map { dy -> Color.luminance(b.getPixel(m.first.toInt() + dx, m.second.toInt() + dy)) } }.max() }
        idle(500); val dark = brightest(mode); touch(0, pad); touch(2, mid(mode)); idle(80); assertTrue(brightest(mode) > dark + 0.02f); touch(1, mid(mode)); idle(500); frames = 0
        // a second finger landing on a button belongs to the pad
        touch(0, pad); touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), pad, mid(mode)); touch(MotionEvent.ACTION_POINTER_UP or (1 shl 8), pad, mid(mode)); touch(1, pad); idle(50); same()
        // the status words are trackpad
        frames = 0; val words = all(root).first { it is TextView && it.isShown && it.text.toString() == "Connect a monitor" }
        touch(0, mid(words)); idle(40); shot(root, "touch-words"); touch(1, mid(words)); idle(50); assertEquals(2, frames)
        // sliding off a button lets it go for good
        touch(0, mid(mode)); idle(130); assertTrue(mode.scaleX < 0.95f); shot(root, "touch-press")
        touch(2, pad); touch(2, mid(mode)); touch(1, mid(mode)); idle(400); same(); assertEquals(1f, mode.scaleX, 0.001f); assertEquals(2, frames)
        // a quick press works and springs back
        touch(0, mid(mode)); touch(1, mid(mode)); idle(400); repeat(6) { Thread.sleep(40); idle(40) }; assertTrue(opened()); assertEquals(1f, mode.scaleX, 0.001f)
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    }
    /** Typed with no field to go to, text is a draft on the phone that can be edited like any other. */
    private fun draft(name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc); idle(1600)
        fun byDesc(d: String) = all(root).first { it.contentDescription == d && it.isShown }
        fun btn(t: String) = all(root).filterIsInstance<Button>().first { it.text.toString().equals(t, ignoreCase = true) }
        fun tap(vararg keys: String) { for (k in keys) { if (k in listOf("Backspace", "Enter", "Space", "↑", "↓", "←", "→")) byDesc(k).performClick() else btn(k).performClick() }; idle(20) }
        show(a, com.omarchehab.topcase.core.Panel.KEYBOARD); org.robolectric.shadows.ShadowToast.reset()
        val field = all(all(root).filterIsInstance<DraftCard>().single()).filterIsInstance<EditText>().single(); fun text() = svc.draft.text.also { assertEquals(it, field.text.toString()) }
        fun at(from: Int, to: Int = from) { assertEquals(from, svc.draft.edit.start); assertEquals(to, svc.draft.edit.end); assertEquals(from, minOf(field.selectionStart, field.selectionEnd)); assertEquals(to, maxOf(field.selectionStart, field.selectionEnd)) }
        // without a draft these have nothing to do here, and say nothing
        idle(4200) // it was offered as the keyboard came
        tap("Escape", "Page up", "Page down", "Home", "End", "Tab", "↑", "←", "Enter", "Backspace", "Space"); assertFalse(field.isShown); assertNull(org.robolectric.shadows.ShadowToast.getLatestToast())
        tap("s", "e", "e", "Space", "y", "o", "u"); assertEquals("See you", text()); at(7); assertTrue(field.isShown); assertTrue(field.isFocused); assertFalse(field.showSoftInputOnFocus); val card = all(root).filterIsInstance<DraftCard>().single(); fun foot() = IntArray(2).also(card::getLocationInWindow)[1] + card.height
        val foot = foot(); assertTrue(name == "landscape-draft" || foot <= (btn("Escape").parent.parent.parent as View).let { IntArray(2).also(it::getLocationInWindow)[1] }); shot(root, "$name-typed")
        tap("Space", "Space", "o"); assertEquals("See you. O", text()); tap("Backspace", "Backspace", "Backspace"); assertEquals("See you", text())
        tap("←", "←", "←", "n", "Space"); assertEquals("See n you", text()); at(6); tap("Backspace", "Backspace"); assertEquals("See you", text()); at(4)
        val tall = card.height; tap("End", "Enter", "a"); assertEquals("See you\nA", text()); if (name != "landscape-draft") assertTrue(card.height > tall); assertEquals(foot, foot()); // grows upwards
        tap("↑"); assertTrue(svc.draft.edit.start <= 7); tap("Home"); at(0); tap("End"); at(7)
        // speaking goes over the selection, at the caret
        val shift = byDesc("Shift"); for (i in 1..3) { if (shift.let { (it as KeyButton).currentTextColor } != Look.TEXT) { idle(400); shift.performClick() }; tap("←") }; at(4, 7); shot(root, "$name-selected")
        svc.dictate("them", false); svc.dictate("them all", true); idle(20); assertEquals("See them all\nA", text()); at(12)
        tap("Control", "a"); at(0, 14); tap("Control", "x"); assertEquals("", text()); assertFalse(field.isShown); assertEquals("See them all\nA", svc.clips.items.first())
        tap("Control", "v"); assertEquals("See them all\nA", text()); tap("Control", "Backspace"); assertEquals("See them all\n", text()); tap("Backspace")
        byDesc("Clipboard").performClick(); idle(50); tap("Control", "a", "Control", "c"); assertEquals("See them all", svc.clips.items.first()); byDesc("Clipboard").performClick(); idle(50); assertEquals("See them all", text()); at(12) // what came along is what is copied
        // a finger chooses the place
        fun touch(act: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(t, t, act, x, y, 0)) }
        val o = IntArray(2).also(field::getLocationInWindow); val x = o[0] + field.totalPaddingLeft + field.layout.getPrimaryHorizontal(3) + 2f; val y = o[1] + field.totalPaddingTop + 10f
        // Escape gives the keys back to the monitor; touching it takes them again
        tap("Escape"); assertFalse(svc.draft.inUse); assertFalse(field.isFocused); shot(root, "$name-resting"); tap("↑", "Page down", "Enter"); assertEquals("See them all", text())
        touch(0, x, y); idle(30); touch(1, x, y); idle(400); assertTrue(svc.draft.inUse); at(3); tap("n"); assertEquals("Seen them all", text())
        for (w in "and then some more words until it needs several lines to hold all of them, which it does, up to five of them and no more than that because the trackpad needs the room".split(" ")) svc.dictate(w, true)
        idle(50); shot(root, "$name-long"); byDesc("Clear").performClick(); idle(50); assertEquals("", text()); assertFalse(field.isShown); assertFalse(svc.draft.inUse)
        assertNull(org.robolectric.shadows.ShadowToast.getLatestToast())
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun draftPortrait() = draft("portrait-draft")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun draftLandscape() = draft("landscape-draft")
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun draftDay() = draft("day-draft")

    /** The next field clicked gets the whole draft, spaced from what is there. */
    @Test fun draftDelivered() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        fun set(n: String, v: Any?) = TopcaseService::class.java.getDeclaredField(n).apply { isAccessible = true }.set(svc, v)
        val written = mutableListOf<String>()
        val node = android.view.accessibility.AccessibilityNodeInfo.obtain().apply {
            isEditable = true; isFocused = true; text = "Dear"; setTextSelection(4, 4); setBoundsInScreen(android.graphics.Rect(0, 0, 900, 900)); packageName = "app.notes"
            Shadows.shadowOf(this).setOnPerformActionListener { id, args -> if (id == android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT) written += args.getCharSequence("ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE").toString(); true }
        }
        Shadows.shadowOf(svc).setWindowsOnDisplay(3, listOf(android.view.accessibility.AccessibilityWindowInfo.obtain().also { Shadows.shadowOf(it).apply { setId(1); setRoot(node); setBoundsInScreen(android.graphics.Rect(0, 0, 900, 900)) } }))
        svc.changeDraft(com.omarchehab.topcase.core.TextEdit("all,\nhello ")); monitor(svc, 3)
        TopcaseService::class.java.getDeclaredMethod("deliverSoon").apply { isAccessible = true }.invoke(svc); idle(100)
        assertTrue(svc.writesDraft); set("lastClick", com.omarchehab.topcase.core.Point(50f, 50f)); idle(400)
        assertEquals(listOf("Dear all,\nhello "), written); assertTrue(svc.draft.isEmpty); assertFalse(svc.writesDraft)
        // a field that gets the keys by itself was clicked only if there is a mouse, and Topcase did nothing that may have led there
        fun delivers(): Boolean { svc.draft.stay(); svc.draft.use()
            TopcaseService::class.java.getDeclaredMethod("fieldTaken").apply { isAccessible = true }.invoke(svc)
            return svc.draft.onItsWay.also { assertEquals(!it, svc.draft.inUse) } }
        fun rest() { for (n in listOf("lastDesktopTouchMs", "ownMs", "openedMs")) set(n, -10_000L) }
        svc.changeDraft(com.omarchehab.topcase.core.TextEdit("hi")); rest(); assertFalse(delivers())
        for (g in com.omarchehab.topcase.core.Gear.entries) { set("gear", g); rest(); assertEquals("$g", g.clicks, delivers()) }
        for (n in listOf("lastDesktopTouchMs", "ownMs", "openedMs")) { rest(); set(n, android.os.SystemClock.uptimeMillis()); assertFalse(n, delivers()) }
        rest(); var armed = 1; set("front", java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(TopcaseService.Front::class.java)) { _, m, _ -> if (m.name == "elsewhere") armed = 0; null }); assertTrue(delivers()); assertEquals(0, armed)
    }

    /** Keys on the monitor with no field there: what they act on, and how. */
    @Test fun keysWithoutField() {
        val svc = Robolectric.buildService(TopcaseService::class.java).get(); val did = mutableListOf<String>()
        fun node(name: String, vararg can: android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction, box: android.graphics.Rect = android.graphics.Rect(0, 0, 1000, 1000)) =
            android.view.accessibility.AccessibilityNodeInfo.obtain().apply {
                isVisibleToUser = true; isEnabled = true; setBoundsInScreen(box); for (c in can) addAction(c)
                Shadows.shadowOf(this).setOnPerformActionListener { id, _ -> did += "$name ${android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(id, null).id}"; true }
            }
        val down = android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD; val up = android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD
        val screen = node("root"); val list = node("list", down); val shelf = node("shelf", down).apply { className = "android.widget.HorizontalScrollView" }
        val one = node("one").apply { isFocusable = true; isClickable = true }; val two = node("two").apply { isFocusable = true }
        for ((p, c) in listOf(screen to list, list to shelf, screen to one, screen to two)) Shadows.shadowOf(p).addChild(c)
        val window = android.view.accessibility.AccessibilityWindowInfo.obtain()
        Shadows.shadowOf(window).apply { setId(1); setType(android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION); setRoot(screen); setBoundsInScreen(android.graphics.Rect(0, 0, 1000, 1000)); setFocused(true) }
        for (n in listOf(screen, list, shelf, one, two)) android.view.accessibility.AccessibilityNodeInfo::class.java.getMethod("setSealed", Boolean::class.java).invoke(n, true)
        Shadows.shadowOf(svc).setWindowsOnDisplay(3, listOf(window))
        val sink = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.omarchehab.topcase.core.InputSink::class.java)) { _, m, args -> did += if (m.name == "scroll") "scroll ${args[4]}" else m.name; null } as com.omarchehab.topcase.core.InputSink
        var touches = 0
        val keys = MonitorKeys(svc, { sink }, { MonitorKeys.Desk(3, 1000f, 1f, com.omarchehab.topcase.core.Point(500f, 500f)) }, { null }, { touches++ }, {})
        val global = Shadows.shadowOf(svc).globalActionsPerformed
        fun press(act: com.omarchehab.topcase.core.KeyAct, repeat: Boolean = false): List<String> { did.clear(); keys.press(act, repeat); idle(30); return did.toList() }
        assertEquals(listOf("list ${down.id}"), press(com.omarchehab.topcase.core.KeyAct.PAGE_DOWN)) // not the sideways shelf
        assertEquals(emptyList<String>(), press(com.omarchehab.topcase.core.KeyAct.PAGE_UP)) // at the top already
        assertEquals(listOf("one ${android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS}"), press(com.omarchehab.topcase.core.KeyAct.NEXT))
        assertEquals(listOf("two ${android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS}"), press(com.omarchehab.topcase.core.KeyAct.PREVIOUS))
        press(com.omarchehab.topcase.core.KeyAct.BACK); assertEquals(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK, global.last())
        press(com.omarchehab.topcase.core.KeyAct.DOWN); assertEquals(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_DPAD_DOWN, global.last())
        did.clear(); idle(100); assertEquals(listOf("scroll -48.0"), did); assertEquals(listOf("scroll -48.0"), press(com.omarchehab.topcase.core.KeyAct.DOWN, repeat = true)); idle(200); assertEquals("scrollEnd", did.last())
        // the end is as many pages as it takes, until another key or touch
        press(com.omarchehab.topcase.core.KeyAct.BOTTOM); idle(400); assertTrue("$did", did.size in 3..5); keys.stop(); val n = did.size; idle(500); assertEquals(n, did.size)
        // while the phone has input focus, Back would leave Topcase: the monitor gets it first, or nothing happens
        Shadows.shadowOf(window).setFocused(false); val before = global.size
        assertEquals(listOf("catchScroll", "scrollEnd"), press(com.omarchehab.topcase.core.KeyAct.BACK)); assertEquals(1, touches); idle(400); assertEquals(before, global.size)
        repeat(2) { press(com.omarchehab.topcase.core.KeyAct.BACK) }; Shadows.shadowOf(window).setFocused(true); idle(400); assertEquals(before + 1, global.size)
    }
    /** Two fingers on the keys: nothing swaps or gets lost, and near misses count. */
    @Test fun typing() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val log = StringBuilder(); var carets = ""
        fun key(c: String) = KeyButton(a, onPreview = { _, _ -> }) { log.append(c) }.apply { text = c; setBackgroundColor(Look.KEY_BG); layoutParams = LinearLayout.LayoutParams(0, 100, 1f).apply { marginEnd = 10 } }
        val space = KeyButton(a) { log.append('_') }.apply { movesCaret = true; layoutParams = LinearLayout.LayoutParams(400, 100) }
        val keys = KeySurface(a, { null }) { carets += if (it) ">" else "<"; true }
        keys.addView(LinearLayout(a).apply { for (c in "abcd") addView(key(c.toString())) }, LinearLayout.LayoutParams(400, 100)); keys.addView(space)
        val root = LivingSurface(a).apply { addView(keys, 400, 200); this.keys = keys }
        val f = FrameLayout(a); a.setContentView(f); f.addView(root, 600, 300); idle(50)
        fun touch(action: Int, vararg p: Triple<Int, Float, Float>) {
            val props = Array(p.size) { i -> MotionEvent.PointerProperties().apply { id = p[i].first } }
            val at = Array(p.size) { i -> MotionEvent.PointerCoords().apply { x = p[i].second; y = p[i].third; pressure = 1f; size = 1f } }
            val t = android.os.SystemClock.uptimeMillis()
            MotionEvent.obtain(t, t, action, p.size, props, at, 0, 0, 1f, 1f, 0, 0, 0, 0).let { root.dispatchTouchEvent(it); it.recycle() }
        }
        fun typed(want: String) { idle(50); assertEquals(want, log.toString()); log.clear() }
        val one = Triple(0, 45f, 50f); val two = Triple(1, 145f, 50f); val three = Triple(0, 245f, 50f)
        // a down, b down, a up, c down, b up, c up
        touch(0, one); touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), one, two); touch(MotionEvent.ACTION_POINTER_UP, one, two)
        touch(MotionEvent.ACTION_POINTER_DOWN, three, two); touch(MotionEvent.ACTION_POINTER_UP or (1 shl 8), three, two); touch(1, three); typed("abc")
        // b lifted before a
        touch(0, one); touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), one, two); touch(MotionEvent.ACTION_POINTER_UP or (1 shl 8), one, two); touch(1, one); typed("ab")
        touch(0, Triple(0, 93f, 50f)); touch(1, Triple(0, 93f, 50f)); typed("a") // in the gap
        touch(0, one); touch(2, three); touch(1, three); typed("c") // slid to another
        touch(0, Triple(0, 100f, 160f)); touch(1, Triple(0, 100f, 160f)); typed("_")
        touch(0, Triple(0, 100f, 160f)); touch(2, Triple(0, 140f, 160f)); touch(2, Triple(0, 170f, 160f)); assertTrue(carets, carets.length >= 2 && carets.all { it == '>' })
        carets = ""; touch(2, Triple(0, 120f, 160f)); assertTrue(carets, carets.isNotEmpty() && carets.all { it == '<' }); touch(1, Triple(0, 120f, 160f)); typed("")
        touch(0, one); touch(3, one); typed("") // taken away by the system
    }
    /** The whole menu: its order, Applications from any panel, and the two links, with a monitor, without, and with no browser. */
    private fun menu(name: String) {
        UsageRecorder::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0); idle(50)
        fun one(d: String) = all(root).first { it.contentDescription == d && it.isShown }
        fun settle() = repeat(5) { Thread.sleep(50); idle(50) }
        fun open() { one("Menu").performClick(); settle() }
        fun scroll() = all(root).filterIsInstance<ScrollView>().first { it.isShown && all(it).any { v -> v is TextView && v.text.toString() == "Feedback" } }
        fun texts() = all(scroll()).filterIsInstance<TextView>().map { it.text.toString() }.filter { it.isNotEmpty() && it != "Off" }
        fun press(t: String) { (all(root).first { it is TextView && it.isShown && it.text.toString() == t }.parent as View).performClick(); settle() }
        val version = "Topcase ${BuildConfig.VERSION_NAME}"; val repo = "https://github.com/omarchehab98/topcase"
        open(); assertEquals(listOf("Reader", "Feedback", "Record trace", version), texts()); shot(root, "$name-menu-short")
        press("Reader"); open(); assertEquals("On", all((all(scroll()).first { it is TextView && it.text.toString() == "Reader" }.parent as View)).filterIsInstance<TextView>().last().text.toString()); press("Reader"); open()
        val foot = all(root).first { it is TextView && it.text.toString() == version }.parent as View
        assertEquals((48 * a.resources.displayMetrics.density).toInt(), foot.height)
        a.onBackPressed()
        // every panel leads to the same list, clear of the keys below it
        val heights = com.omarchehab.topcase.core.Panel.entries.map { from ->
            show(a, from); one("Applications").performClick(); settle(); one("Back")
            val keys = all(root).filterIsInstance<KeyboardPanel>().single(); assertTrue(keys.isShown)
            val list = all(root).filterIsInstance<AppList>().single().let { l -> all(l).filterIsInstance<ScrollView>().single() }
            assertTrue("$from ${list.paddingBottom} ${keys.height}", (keys.half > 0 || list.paddingBottom >= keys.height) && keys.height > 0)
            one("Back").performClick(); idle(50); list.paddingBottom
        }
        assertEquals(1, heights.distinct().size)
        val app = Shadows.shadowOf(RuntimeEnvironment.getApplication())
        fun went(t: String, to: String) { open(); press(t); val i = app.nextStartedActivity; assertEquals(android.content.Intent.ACTION_VIEW, i.action); assertEquals(to, i.dataString); assertNull(app.nextStartedActivity) }
        went("Feedback", "$repo/issues"); went(version, repo)
        val svc = Robolectric.buildService(TopcaseService::class.java).get()
        TopcaseService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc)
        TopcaseService::class.java.getDeclaredField("displayManager").apply { isAccessible = true }.set(svc, a.getSystemService(android.hardware.display.DisplayManager::class.java))
        monitor(svc, 3)
        open(); press("Feedback"); app.nextStartedActivityForResult.let { assertEquals("$repo/issues", it.intent.dataString); assertEquals(3, it.options.getInt("android.activity.launchDisplayId")) }
        app.checkActivities(true); open(); press("Feedback"); assertTrue(all(root).any { it is TextView && it.isShown && it.text.toString() == "Couldn't open" }); shot(root, "$name-told"); assertNull(org.robolectric.shadows.ShadowToast.getLatestToast()); app.checkActivities(false)
        // recording, with logs: the longest it gets, and all of it can be reached
        UsageRecorder.get(a).setEnabled(true); open(); shot(root, "$name-menu-long")
        val s = scroll(); assertTrue(s.bottom <= root.height); s.scrollTo(0, 99999); idle(50); shot(root, "$name-menu-end")
        val last = all(root).first { it is TextView && it.isShown && it.text.toString() == version }.parent as View
        assertTrue(Rect().let { last.getGlobalVisibleRect(it) && it.height() == last.height })
        UsageRecorder.get(a).setEnabled(false)
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-night-420dpi") fun menuPortrait() = menu("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-night-420dpi") fun menuLandscape() = menu("landscape")
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun menuDay() = menu("day")
    @Test fun holds() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val log = mutableListOf<String>()
        fun host(k: KeyButton) { val f = FrameLayout(a); a.setContentView(f); f.addView(KeySurface(a, { null }) { true }.apply { addView(k, 100, 100) }, 100, 100); idle(50) }
        val q = KeyButton(a, hint = "%", onHold = { log += "%" }) { log += "q" }; host(q)
        fun ev(k: View, act: Int, x: Float = 5f) { this@UiCheck.ev(k.parent as View, act, x) }
        ev(q, 0); idle(100); ev(q, 1); idle(50); assertEquals(listOf("q"), log); log.clear()
        ev(q, 0); idle(500); ev(q, 1); idle(50); assertEquals(listOf("%"), log); log.clear()
        ev(q, 0); ev(q, 2, 900f); idle(500); ev(q, 1, 900f); idle(50); assertEquals(emptyList<String>(), log)
        val d = KeyButton(a, repeats = true) { log += if (it) "r" else "p" }; host(d)
        ev(d, 0); ev(d, 1); idle(1000); assertEquals(listOf("p"), log); log.clear()
        ev(d, 0); idle(1000); ev(d, 1); val n = log.size; println("held 1s -> $n deletes"); assertTrue(n in 12..15)
        idle(1000); assertEquals(n, log.size)
    }
}
