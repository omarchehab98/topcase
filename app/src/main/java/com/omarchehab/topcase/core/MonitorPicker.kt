package com.omarchehab.topcase.core

/** Framework-free description of a display, produced from `DisplayManager` in the Android layer. */
data class DisplayInfo(val id: Int, val width: Int, val height: Int, val isDefault: Boolean)

/** Finds the monitor: the display that isn't the phone's own. */
class MonitorPicker {
    /** Null if none is connected. */
    fun pick(displays: List<DisplayInfo>): DisplayInfo? =
        displays.firstOrNull { !it.isDefault }
}
