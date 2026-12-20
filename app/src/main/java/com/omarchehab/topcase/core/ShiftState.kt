package com.omarchehab.topcase.core

/** Shift as phone keyboards do it: once for one letter, twice quickly for caps lock, by itself for a new sentence. */
class ShiftState {
    var on = false
        private set
    var locked = false
        private set
    private var automatic = false
    /** Asked for by hand: only then is it part of a shortcut, or selects with the arrows. */
    val chosen get() = on && !automatic
    /** Pressed since the last key, to whatever end: Enter then starts a line, also where a capital was already on. */
    var touched = false
        private set
    private var tappedMs = Long.MIN_VALUE / 2

    fun tap(now: Long) {
        val double = now - tappedMs <= DOUBLE_MS
        tappedMs = now
        touched = true
        automatic = false
        when {
            locked -> { locked = false; on = false }
            double -> { locked = true; on = true }
            else -> on = !on
        }
    }

    /** A key was typed. */
    fun used() { touched = false; if (!locked) on = false }

    /** The field says whether the next letter starts a sentence. The hand has the last word. */
    fun auto(capital: Boolean) { if (!locked && !touched) { on = capital; automatic = capital } }

    fun reset() { on = false; locked = false; touched = false }

    private companion object { const val DOUBLE_MS = 350L }
}
