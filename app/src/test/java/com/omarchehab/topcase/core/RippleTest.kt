package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RippleTest {
    private val places = (0..10).map { Point(it * 100f, 0f) }
    private fun opened() = Ripple(places, 0f).apply { send(1f, 1000f, 0f, 0) }

    @Test fun nearestTurnsFirst() {
        val r = opened()
        r.moveTo(60)
        assertTrue(r[10] > 0.3f)
        assertEquals(0f, r[0], 0f)
        for (i in 1..10) assertTrue(r[i] >= r[i - 1])
    }

    @Test fun overInAThirdOfASecond() {
        val r = opened()
        r.moveTo(350)
        for (i in places.indices) assertEquals(1f, r[i], 0.02f)
        r.moveTo(520)
        assertTrue(r.resting)
    }

    @Test fun passesItsGoalByOnlyALittle() {
        val r = opened()
        val most = (0L..600).maxOf { r.moveTo(it); r[10] }
        assertTrue("$most", most in 1.005f..1.03f)
    }

    @Test fun sameAtAnyFrameRate() {
        val often = opened(); val seldom = opened()
        for (t in 0L..200 step 4) often.moveTo(t)
        seldom.moveTo(90); seldom.moveTo(200)
        for (i in places.indices) assertEquals(often[i], seldom[i], 1e-4f)
    }

    /** Pressed again halfway, nothing jumps and nothing stops dead. */
    @Test fun turnsRoundFromWhereItIs() {
        val r = opened()
        var last = FloatArray(11); var lastStep = FloatArray(11)
        for (t in 0L..700) {
            if (t == 80L) r.send(0f, 1000f, 0f, t)
            r.moveTo(t)
            for (i in places.indices) {
                val step = r[i] - last[i]
                assertTrue("$t $i", abs(step) < 0.02f)
                assertTrue("$t $i", abs(step - lastStep[i]) < 0.002f)
                last[i] = r[i]; lastStep[i] = step
            }
        }
        assertTrue(r.resting)
        for (i in places.indices) assertEquals(0f, r[i], 0.002f)
    }

    @Test fun manyPresses() {
        val r = opened()
        for (n in 1..9) { r.moveTo(n * 40L); r.send(if (n % 2 == 0) 1f else 0f, 500f, 0f, n * 40L) }
        r.moveTo(1000)
        assertTrue(r.resting)
        for (i in places.indices) { assertEquals(0f, r[i], 0.002f); assertEquals(0f, r.speed(i), 0.01f) }
    }
}
