package com.omarchehab.topcase.core

/**
 * What lies beside the phone to type and point with, and what Topcase does by default then. This table is the only place
 * that says so: change a default here. Nothing asks whether there is a keyboard; it asks for the default it needs.
 * No row may take a way of working off the phone, since a scanner or a mouse can pass for a keyboard.
 */
enum class Gear(
    /** The panel that comes up with it. Null leaves the one that is there. */
    val panel: Panel?,
    /** Topcase's pointer stays in sight while the trackpad is left alone. */
    val pointerStays: Boolean,
    /** Somebody may click on the monitor without Topcase: a field there that gets the keys by itself was chosen. */
    val clicks: Boolean,
    /**
     * The system keyboard is kept away while Topcase is open. Not beside a real keyboard: its keys pass through the system
     * keyboard on their way to a field, and one that may not show itself keeps them. Android leaves it down then anyway.
     */
    val hidesSystemKeyboard: Boolean,
) {
    NONE(panel = null, pointerStays = true, clicks = false, hidesSystemKeyboard = true),
    KEYBOARD(panel = Panel.DOCK, pointerStays = true, clicks = false, hidesSystemKeyboard = false),
    MOUSE(panel = null, pointerStays = false, clicks = true, hidesSystemKeyboard = true),
    BOTH(panel = Panel.DOCK, pointerStays = false, clicks = true, hidesSystemKeyboard = false);

    /** An input device, as far as it matters here. */
    data class Device(val external: Boolean, val letters: Boolean, val points: Boolean)

    companion object {
        /** The phone's own buttons and screen don't count. */
        fun of(devices: List<Device>): Gear {
            val beside = devices.filter { it.external }
            val keyboard = beside.any { it.letters }
            val mouse = beside.any { it.points }
            return if (keyboard) { if (mouse) BOTH else KEYBOARD } else if (mouse) MOUSE else NONE
        }
    }
}
