package com.omarchehab.topcase.core

/**
 * The seam between pure logic and the monitor. `AccessibilityInputSink` acts on it; unit tests use a fake that
 * records calls.
 */
interface InputSink {
    fun movePointer(displayId: Int, x: Float, y: Float)
    fun button(displayId: Int, x: Float, y: Float, primary: Boolean, down: Boolean)
    fun scroll(displayId: Int, x: Float, y: Float, hScroll: Float, vScroll: Float)
    /** Take hold of content that is still coasting, which stops it. [scroll] or [scrollEnd] follows. */
    fun catchScroll(displayId: Int, x: Float, y: Float)
    /** The fingers left the pad without flicking: let go of what [scroll] is holding. */
    fun scrollEnd()
    fun flick(displayId: Int, x: Float, y: Float, speed: Float)
    fun key(displayId: Int, keyCode: Int, metaState: Int, down: Boolean)
}
