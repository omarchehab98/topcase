package com.omarchehab.topcase.core

/** A window on the monitor, front to back order. */
data class DeskWindow(val id: Int, val app: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Finds the windows the Dock can move or close: those with a title bar. */
object WindowPicker {
    const val SYSTEM_UI = "com.android.systemui"

    data class Titled(val window: DeskWindow, val titleBar: DeskWindow)

    fun front(windows: List<DeskWindow>): Titled? = titled(windows).firstOrNull()

    /**
     * The window a window button is for: the one in front, or with an app just [opened], that app's. Null while it has
     * yet to come to the front, so the press doesn't move what was there before it.
     */
    fun meant(windows: List<DeskWindow>, opened: String?): Titled? = front(windows)?.takeIf { opened == null || it.window.app == opened }

    /** Android draws a title bar as its own window, lying along the top edge of the app's. */
    fun titled(windows: List<DeskWindow>): List<Titled> {
        val found = ArrayList<Titled>()
        for (w in windows) {
            if (w.app == SYSTEM_UI) continue
            val bar = windows.firstOrNull {
                it.app == SYSTEM_UI && it.left == w.left && it.right == w.right && it.top == w.top &&
                    it.bottom - it.top < (w.bottom - w.top) / 2
            }
            if (bar != null) found += Titled(w, bar)
        }
        return found
    }
}
