package com.example.deskpad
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
    private fun all(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())
    private fun ev(v: View, a: Int, x: Float = 5f) = MotionEvent.obtain(0, 0, a, x, 5f, 0).let { v.dispatchTouchEvent(it) }
    private fun idle(ms: Long) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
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
        idle(50); assertFalse(shown("q")); assertFalse(shown("ESC")); assertFalse(shown("Copy"))
        all(root).first{it.contentDescription=="System keyboard"}.performClick(); idle(50); assertFalse(shown("q")); shot(root, "$name-none")
        all(root).first{it.contentDescription=="No keyboard"}.performClick(); idle(50)
        assertTrue(shown("q")); assertTrue(shown("ESC")); assertTrue(shown("Copy"))
        btn("CTRL").performClick(); idle(50); shot(root, name)
        println("$name root=${root.width}x${root.height} qwerty=${btn("q").height} panelTop=${(btn("Copy").parent.parent as View).top}")
        val svc = Robolectric.buildService(DeskPadA11yService::class.java).get()
        DeskPadA11yService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, svc)
        val h0 = (btn("Copy").parent.parent as View).height
        listOf("a longer clip that was copied", "https://example.com/a/page", "See you at 7").forEach(svc.clips::add)
        fun byDesc(d: String) = all(root).filter { it.contentDescription == d }
        fun says(t: String) = all(root).any { it is TextView && it.isShown && it.text.toString().contains(t) }
        assertFalse(says("field ready")); assertFalse(says("enable DeskPad accessibility"))
        idle(1600) // activity picks up the service
        val u = UsageRecorder.get(a)
        val lock = MainActivity::class.java.getDeclaredField("lockOverlay").apply { isAccessible = true }.get(a) as View
        lock.visibility = View.VISIBLE; idle(50)
        val hold = byDesc("Hold to unlock").single(); val label = all(root).first { it is TextView && it.text.toString() == "Hold to unlock" } as TextView
        assertEquals(1, label.lineCount); assertTrue(label.width >= label.paint.measureText("Hold to unlock").toInt())
        shot(root, "$name-lock"); ev(hold, 0, 50f); idle(400); shot(root, "$name-lockheld"); ev(hold, 1, 50f); lock.visibility = View.GONE; idle(50)
        fun settle() { repeat(4) { Thread.sleep(60); idle(60) } }
        fun openMenu() { byDesc("Menu").single().performClick(); settle() }
        fun row(t: String) = all(root).first { it is TextView && it.isShown && it.text.toString() == t }
        fun press(t: String) { (row(t).parent as View).performClick(); settle() }
        openMenu(); assertTrue(says("Lock trackpad")); assertTrue(says("Off")); assertFalse(says("Share logs")); assertFalse(says("Delete logs"))
        press("Record usage"); assertTrue(u.enabled); assertFalse(says("Lock trackpad")) // a choice closes the menu
        openMenu(); assertTrue(says("On")); assertTrue(says("DeskPad ${BuildConfig.VERSION_NAME.substringBefore('-')}"))
        val dots = all(root).filterIsInstance<StatusDot>().filter { it.isShown }; assertEquals(2, dots.size); assertTrue(dots.all { it.blinking })
        val seen = (0..20).map { idle(70); dots.map { it.alpha } }; for (i in 0..1) { assertTrue("$seen", seen.minOf { it[i] } < 0.4f); assertTrue(seen.maxOf { it[i] } > 0.8f) }
        fun status(ext: Boolean) { val d = if (ext) com.example.deskpad.core.DisplayInfo(3, 2560, 1440, false) else null; MainActivity::class.java.declaredMethods.first { it.name == "renderState" }.apply { isAccessible = true }.invoke(a, DeskPadA11yService.State(d, false)); idle(20) }
        status(true); assertTrue(says("Recording")); shot(root, "$name-rec"); status(false); assertTrue(says("Connect a display")); assertTrue(u.enabled); all(root).first { it is FrameLayout && it.isShown && it.hasOnClickListeners() && it.width == root.width }.performClick(); idle(50)
        assertFalse(says("Lock trackpad"))
        val pad = all(root).filterIsInstance<TouchpadView>().single()
        ev(pad, 0); ev(pad, 2, 40f); ev(pad, 1, 40f); settle()
        openMenu(); shot(root, "$name-menu"); assertTrue(says("Share logs"))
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

        openMenu(); press("Delete logs"); assertFalse(says("Lock trackpad"))
        fun dialog() = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        dialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick(); settle(); openMenu(); assertTrue(says("Share logs"))
        press("Delete logs"); dialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle()
        openMenu(); assertFalse(says("Share logs")); press("Record usage"); assertFalse(u.enabled); assertFalse(says("Lock trackpad")); assertFalse(all(root).filterIsInstance<StatusDot>().any { it.blinking }); status(true); assertTrue(says("Ready")); assertFalse(says("Recording")); status(false)
        svc.dictate("remind me to", false); svc.dictate("Remind me to call", true); svc.dictate("Sam tonight", false); idle(50)
        assertEquals("Remind me to call Sam tonight", svc.pendingDictation)
        assertTrue(says("Remind me to call Sam tonight")); assertTrue(says("Click a text field")); assertEquals(2, byDesc("Clear dictation").size)
        shot(root, "$name-pending")
        byDesc("Clear dictation")[0].performClick(); idle(50)
        assertEquals("", svc.pendingDictation); assertFalse(says("Click a text field")); assertEquals(2, byDesc("Dictate").size)
        all(root).first{it.contentDescription=="Clipboard"}.performClick(); idle(50); shot(root, "$name-clip")
        for (c in svc.clips.items) assertTrue(c, all(root).first{it is TextView && it.text.toString()==c}.height > 50)
        all(root).first{it is ImageButton && it.contentDescription=="Menu"}.let { assertTrue(it.left < 60) }
        assertFalse(shown("q")); assertTrue(all(root).any{it is TextView && it.text.toString()=="See you at 7" && it.isShown})
        assertEquals(h0, (btn("Copy").parent.parent as View).height)
        all(root).first{it is TextView && it.text.toString()=="See you at 7"}.performLongClick(); idle(50); assertEquals(2, svc.clips.items.size)
        all(root).first{it.contentDescription=="Back to keyboard"}.performClick(); idle(50); assertTrue(shown("q"))
        DeskPadA11yService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        val h = (btn("Copy").parent.parent as View).height
        btn("?123").performClick(); idle(50); shot(root, "$name-sym"); assertEquals(h, (btn("Copy").parent.parent as View).height)
        btn("=\\<").performClick(); idle(50); assertEquals(h, (btn("Copy").parent.parent as View).height)
        all(root).first{it.contentDescription=="DeskPad keyboard"}.performClick(); idle(50); assertFalse(shown("ESC")); assertFalse(shown("Copy"))
    }
    @Test @Config(qualifiers = "w411dp-h923dp-port-420dpi") fun portrait() = run("portrait")
    @Test @Config(qualifiers = "w923dp-h411dp-land-420dpi") fun landscape() = run("landscape")
    @Test fun lockHold() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); var n = 0
        val h = HoldToUnlock(a, 1, 1, 1) { n++ }; val f = FrameLayout(a); a.setContentView(f); f.addView(h, 100, 100); idle(50)
        ev(h, 0); idle(400); ev(h, 1); idle(900); assertEquals(0, n)
        ev(h, 0); ev(h, 2, 900f); idle(900); ev(h, 1); assertEquals(0, n)
        ev(h, 0); idle(700); assertEquals(1, n); idle(900); ev(h, 1); assertEquals(1, n)
    }
    @Test fun holds() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val log = mutableListOf<String>()
        fun host(k: KeyButton) { val f = FrameLayout(a); a.setContentView(f); f.addView(k, 100, 100); idle(50) }
        val q = KeyButton(a, hint = "%", onHold = { log += "%" }) { log += "q" }; host(q)
        ev(q, 0); idle(100); ev(q, 1); idle(50); assertEquals(listOf("q"), log); log.clear()
        ev(q, 0); idle(500); ev(q, 1); idle(50); assertEquals(listOf("%"), log); log.clear()
        ev(q, 0); ev(q, 2, 900f); idle(500); ev(q, 1, 900f); idle(50); assertEquals(emptyList<String>(), log)
        val d = KeyButton(a, repeats = true) { log += if (it) "r" else "p" }; host(d)
        ev(d, 0); ev(d, 1); idle(1000); assertEquals(listOf("p"), log); log.clear()
        ev(d, 0); idle(1000); ev(d, 1); val n = log.size; println("held 1s -> $n deletes"); assertTrue(n in 12..15)
        idle(1000); assertEquals(n, log.size)
    }
}
