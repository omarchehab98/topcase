package com.omarchehab.topcase.core

/**
 * What lies beside the phone to type and point with, and what Topcase offers then. This table is the only place that says
 * so: change it here. Nothing asks whether there is a keyboard; it asks for what it needs. What a real one does better
 * leaves the phone while it is there, so the phone keeps only what it alone does: a keyboard takes Topcase's, a mouse the
 * trackpad. Unplugged, they come back.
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
    /** Topcase's keyboard can come up. Without it the Dock stays, and a list searches with the real keys. */
    val keys: Boolean,
    /** The trackpad is on the phone, with pointer and reader mode. In its place, the window buttons. */
    val pad: Boolean,
) {
    NONE(panel = null, pointerStays = true, clicks = false, hidesSystemKeyboard = true, keys = true, pad = true),
    KEYBOARD(panel = Panel.DOCK, pointerStays = true, clicks = false, hidesSystemKeyboard = false, keys = false, pad = true),
    MOUSE(panel = null, pointerStays = false, clicks = true, hidesSystemKeyboard = true, keys = true, pad = false),
    BOTH(panel = Panel.DOCK, pointerStays = false, clicks = true, hidesSystemKeyboard = false, keys = false, pad = false);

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
