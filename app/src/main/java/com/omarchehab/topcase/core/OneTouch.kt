package com.omarchehab.topcase.core

/** Android carries out one touch at a time, and a new one ends the last. Here that is known at once, not when Android gets to say so. */
class OneTouch {
    private var turn = 0
    private var done: ((whole: Boolean) -> Unit)? = null

    val busy get() = done != null

    /** Ends the one before. What is returned is for Android to call; it says nothing once another has begun. */
    fun begin(then: (whole: Boolean) -> Unit): (Boolean) -> Unit {
        end()
        val mine = ++turn
        done = then
        return { whole -> if (mine == turn && done != null) { done = null; then(whole) } }
    }

    fun end() { val was = done; done = null; turn++; was?.invoke(false) }
}
