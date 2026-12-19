package com.omarchehab.topcase.core

/** What the bottom of the phone offers. One button steps through them in this order. */
enum class Panel(val label: String) {
    /** Nothing of Topcase's: Gboard, or whichever keyboard the phone uses. */
    SYSTEM_KEYBOARD("System keyboard"),
    DOCK("Dock"),
    KEYBOARD("Keyboard");

    fun next() = entries[(ordinal + 1) % entries.size]
}
