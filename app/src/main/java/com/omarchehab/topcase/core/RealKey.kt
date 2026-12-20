package com.omarchehab.topcase.core

/** A key of a real keyboard, as the same key on Topcase's would be. */
object RealKey {
    private val SPECIAL = setOf(
        AndroidKey.ESCAPE, AndroidKey.ENTER, AndroidKey.TAB, AndroidKey.DEL, AndroidKey.FORWARD_DEL,
        AndroidKey.DPAD_UP, AndroidKey.DPAD_DOWN, AndroidKey.DPAD_LEFT, AndroidKey.DPAD_RIGHT,
        AndroidKey.MOVE_HOME, AndroidKey.MOVE_END, AndroidKey.PAGE_UP, AndroidKey.PAGE_DOWN,
    )

    /**
     * [char] is what it types with everything held, also what AltGr makes of it, and [plain] what it types alone: 0 or less for
     * nothing, or for an accent that waits for its letter. Null for keys that are Android's, such as volume.
     */
    fun of(code: Int, char: Int, plain: Int, modifiers: Set<Modifier>, repeat: Boolean): Key? = when {
        code in SPECIAL -> Key.Press(code, modifiers, repeat)
        char >= ' '.code && Modifier.CTRL !in modifiers -> Key.Text(String(Character.toChars(char)))
        plain >= ' '.code && modifiers.any { it != Modifier.SHIFT } -> Key.Shortcut(plain.toChar(), modifiers)
        else -> null
    }
}
