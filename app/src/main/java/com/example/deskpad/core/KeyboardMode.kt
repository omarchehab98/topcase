package com.example.deskpad.core

/** Which keyboard is on offer while DeskPad is open. One button steps through them in this order. */
enum class KeyboardMode(val label: String) {
    SYSTEM("System keyboard"),
    NONE("No keyboard"),
    DESKPAD("DeskPad keyboard");

    fun next() = entries[(ordinal + 1) % entries.size]
}
