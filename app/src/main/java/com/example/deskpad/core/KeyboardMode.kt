package com.example.deskpad.core

/** What the bottom of the phone offers while DeskPad is open: a keyboard, or apps and windows. One button steps through them in this order. */
enum class KeyboardMode(val label: String) {
    SYSTEM("System keyboard"),
    DOCK("Dock"),
    DESKPAD("DeskPad keyboard");

    fun next() = entries[(ordinal + 1) % entries.size]
}
