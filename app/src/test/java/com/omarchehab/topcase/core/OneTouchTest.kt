package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OneTouchTest {
    /** Every order of beginning three touches, Android answering any of them, and an end. */
    @Test fun `each is told once, and only the last can be whole`() {
        fun go(steps: List<Int>) {
            val one = OneTouch(); val told = HashMap<Int, MutableList<Boolean>>(); val answers = HashMap<Int, (Boolean) -> Unit>(); var last = -1
            for (s in steps) when {
                s < 3 -> if (s !in answers) { told[s] = mutableListOf(); answers[s] = one.begin { told.getValue(s) += it }; last = s }
                s < 6 -> { val n = told[s - 3]?.size; answers[s - 3]?.invoke(true); if (n != null) assertEquals("$steps", if (s - 3 == last) 1 else n, told.getValue(s - 3).size) }
                else -> { one.end(); last = -1 }
            }
            one.end(); assertFalse(one.busy)
            for (t in told.values) assertEquals("$steps", 1, t.size)
            if (steps.size < 5) for (s in 0..6) go(steps + s)
        }
        go(emptyList())
    }
}
