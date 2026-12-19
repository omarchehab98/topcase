package com.omarchehab.topcase.core

/** What the bottom of the phone offers: one or the other. [saved] is how it is remembered; 0 was a panel that is gone. */
enum class Panel(val label: String, val saved: Int) {
    DOCK("Dock", 1),
    KEYBOARD("Keyboard", 2);

    val other get() = if (this == DOCK) KEYBOARD else DOCK

    companion object {
        fun of(saved: Int) = if (saved == KEYBOARD.saved) KEYBOARD else DOCK
    }
}
