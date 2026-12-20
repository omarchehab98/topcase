package com.omarchehab.topcase.core

/** The fingers on the trackpad. From the first one down to the last one up, a touch belongs to what was there as it landed. */
sealed interface Fingers {
    /** [picks]: every window was in sight, to pick one. */
    data class Down(val monitor: Int, val picks: Boolean) : Fingers
    data class Up(val sinceMs: Long) : Fingers

    /** Whose the touch is that a frame is part of. */
    fun touch(monitor: Int, picks: Boolean) = this as? Down ?: Down(monitor, picks)
}
