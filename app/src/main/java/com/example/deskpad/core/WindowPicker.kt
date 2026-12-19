package com.example.deskpad.core

/** A window on the monitor, front to back order. */
data class DeskWindow(val id: Int, val app: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

enum class Place { LEFT, RIGHT, FULL }

/** Finds the window the Dock moves: the frontmost one with a title bar. */
object WindowPicker {
    const val SYSTEM_UI = "com.android.systemui"

    data class Titled(val window: DeskWindow, val titleBar: DeskWindow)

    /** Android draws a title bar as its own window, lying along the top edge of the app's. */
    fun front(windows: List<DeskWindow>): Titled? {
        for (w in windows) {
            if (w.app == SYSTEM_UI) continue
            val bar = windows.firstOrNull {
                it.app == SYSTEM_UI && it.left == w.left && it.right == w.right && it.top == w.top &&
                    it.bottom - it.top < (w.bottom - w.top) / 2
            }
            if (bar != null) return Titled(w, bar)
        }
        return null
    }
}
