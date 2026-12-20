package com.omarchehab.topcase.core

/** Something asked for on Topcase's keyboard. */
sealed interface Key {
    /** Characters typed, or a clip. */
    data class Text(val text: String) : Key
    data class Press(val code: Int, val modifiers: Set<Modifier> = emptySet(), val repeat: Boolean = false) : Key
    /** A character with Control or Alt. */
    data class Shortcut(val char: Char, val modifiers: Set<Modifier>) : Key {
        val edit get() = if (modifiers != setOf(Modifier.CTRL)) null else when (char.lowercaseChar()) {
            'a' -> Edit.SELECT_ALL
            'c' -> Edit.COPY
            'x' -> Edit.CUT
            'v' -> Edit.PASTE
            else -> null
        }

        /** Termux keeps Control+V for programs and pastes with Alt as well. Here Control+V pastes, as everywhere, so the two trade places. */
        val inTermux get() = if (char.lowercaseChar() != 'v' || Modifier.CTRL !in modifiers || Modifier.SHIFT in modifiers) this
            else copy(modifiers = if (Modifier.ALT in modifiers) modifiers - Modifier.ALT else modifiers + Modifier.ALT)
    }
    /** Sliding along the space bar. */
    data class Caret(val right: Boolean) : Key
}

/** What Control does with C, X, V and A. */
enum class Edit { COPY, CUT, PASTE, SELECT_ALL }

/** What would take a typed letter now. A terminal is a field that handles every key itself. */
enum class KeysGoTo { FIELD, TERMINAL, DRAFT, NOTHING }

enum class KeyAct {
    FIELD, DRAFT, LEAVE_DRAFT,
    // On the monitor, without a field:
    BACK, PAGE_UP, PAGE_DOWN, TOP, BOTTOM, UP, DOWN, LEFT, RIGHT, NEXT, PREVIOUS,
    /** Click what is focused. */
    PRESS,
    /** The same, or else a page down. */
    SPACE,
    COPY,
    NOTHING,
}

/**
 * What each key does, as a hardware keyboard on a desktop would have it. Letters always land somewhere: in the
 * field, or else in the draft.
 */
object KeyRoute {
    /** [draftWaits]: there is a draft, in use or not. */
    fun of(key: Key, to: KeysGoTo, draftWaits: Boolean): KeyAct = when (to) {
        KeysGoTo.TERMINAL -> KeyAct.FIELD
        // As on a Mac, these move the page and leave the caret alone.
        KeysGoTo.FIELD -> if (key is Key.Press && key.modifiers.isEmpty()) page(key.code) ?: KeyAct.FIELD else KeyAct.FIELD
        KeysGoTo.DRAFT -> inDraft(key)
        KeysGoTo.NOTHING -> if (draftWaits && resumesDraft(key)) KeyAct.DRAFT else onMonitor(key)
    }

    private fun page(code: Int) = when (code) {
        AndroidKey.PAGE_UP -> KeyAct.PAGE_UP
        AndroidKey.PAGE_DOWN -> KeyAct.PAGE_DOWN
        else -> null
    }

    private fun inDraft(key: Key) = when (key) {
        is Key.Text, is Key.Caret -> KeyAct.DRAFT
        is Key.Shortcut -> if (key.isEditing("acvxz")) KeyAct.DRAFT else KeyAct.NOTHING
        is Key.Press -> when (key.code) {
            AndroidKey.ESCAPE -> KeyAct.LEAVE_DRAFT
            AndroidKey.TAB -> onMonitor(key)
            else -> page(key.code) ?: KeyAct.DRAFT
        }
    }

    /** Only what nothing on the monitor could want. */
    private fun resumesDraft(key: Key) = when (key) {
        is Key.Text, is Key.Caret -> true
        is Key.Shortcut -> key.isEditing("avz")
        is Key.Press -> key.code == AndroidKey.DEL
    }

    private fun onMonitor(key: Key): KeyAct = when (key) {
        is Key.Text -> if (key.text == " ") KeyAct.SPACE else KeyAct.DRAFT
        is Key.Caret -> KeyAct.NOTHING
        is Key.Shortcut -> if (key.isEditing("v")) KeyAct.DRAFT else if (key.isEditing("c")) KeyAct.COPY else KeyAct.NOTHING
        is Key.Press -> press(key.code, key.modifiers)
    }

    private fun press(code: Int, modifiers: Set<Modifier>): KeyAct {
        if (modifiers == setOf(Modifier.ALT) && code == AndroidKey.DPAD_LEFT) return KeyAct.BACK
        if (Modifier.ALT in modifiers) return KeyAct.NOTHING
        val plain = Modifier.CTRL !in modifiers
        return when (code) {
            AndroidKey.MOVE_HOME -> KeyAct.TOP
            AndroidKey.MOVE_END -> KeyAct.BOTTOM
            else -> if (!plain) KeyAct.NOTHING else when (code) {
                AndroidKey.ESCAPE -> KeyAct.BACK
                AndroidKey.DPAD_UP -> KeyAct.UP
                AndroidKey.DPAD_DOWN -> KeyAct.DOWN
                AndroidKey.DPAD_LEFT -> KeyAct.LEFT
                AndroidKey.DPAD_RIGHT -> KeyAct.RIGHT
                AndroidKey.TAB -> if (Modifier.SHIFT in modifiers) KeyAct.PREVIOUS else KeyAct.NEXT
                AndroidKey.ENTER -> KeyAct.PRESS
                else -> page(code) ?: KeyAct.NOTHING // Backspace has nothing to delete
            }
        }
    }

    private fun Key.Shortcut.isEditing(letters: String) =
        modifiers - Modifier.SHIFT == setOf(Modifier.CTRL) && char.lowercaseChar() in letters
}
