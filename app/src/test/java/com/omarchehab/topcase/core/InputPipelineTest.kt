package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputPipelineTest {

    /** Records InputSink calls — the injection interface mocked in tests. */
    private class FakeInputSink : InputSink {
        data class Call(val name: String, val args: List<Any?>)
        val calls = mutableListOf<Call>()
        override fun movePointer(displayId: Int, x: Float, y: Float) {
            calls += Call("movePointer", listOf(displayId, x, y))
        }
        override fun click(displayId: Int, x: Float, y: Float, primary: Boolean) { calls += Call("click", listOf(displayId, x, y, primary)) }
        override fun grab(displayId: Int, x: Float, y: Float) { calls += Call("grab", listOf(displayId, x, y)) }
        override fun drop(x: Float, y: Float) { calls += Call("drop", listOf(x, y)) }
        override fun catchScroll(displayId: Int, x: Float, y: Float) { calls += Call("catch", emptyList()) }
        override fun scrollEnd() { calls += Call("scrollEnd", emptyList()) }
        override fun flick(displayId: Int, x: Float, y: Float, speed: Float) {
            calls += Call("flick", listOf(displayId, x, y, speed))
        }
        override fun scroll(displayId: Int, x: Float, y: Float, hScroll: Float, vScroll: Float) {
            calls += Call("scroll", listOf(displayId, x, y, hScroll, vScroll))
        }
    }

    private fun build(): Pair<InputPipeline, FakeInputSink> {
        val sink = FakeInputSink()
        val pointer = PointerController().apply { setBounds(2, Bounds(1000f, 1000f)) }
        return InputPipeline(sink, pointer) to sink
    }

    @Test fun moveForwardsToCursor() {
        val (pipeline, sink) = build()
        pipeline.dispatch(2, GestureAction.Move(10f, 0f), 0)
        assertEquals(1, sink.calls.count { it.name == "movePointer" })
    }

    @Test fun `a tap is one click, and a drag is held from its start to its end`() {
        val (pipeline, sink) = build()
        pipeline.dispatch(2, GestureAction.LeftClick, 0)
        for (a in listOf(GestureAction.DragStart, GestureAction.DragMove(5f, 0f), GestureAction.DragEnd)) pipeline.dispatch(2, a, 10)
        assertEquals(listOf("click", "grab", "movePointer", "drop"), sink.calls.map { it.name })
    }

    @Test fun flingForwards() {
        val (pipeline, sink) = build()
        pipeline.dispatch(2, GestureAction.Flick(-3000f, 1000f, 0), 0)
        assertEquals(-3600f, sink.calls.single { it.name == "flick" }.args.last() as Float, 1f)
    }

    @Test fun `two fingers stop a coasting scroll instead of right clicking`() {
        val (pipeline, sink) = build()
        pipeline.density = 1.5875f
        pipeline.dispatch(2, GestureAction.Flick(-4900f, 488f, 1000), 1000)
        pipeline.dispatch(2, GestureAction.Move(5f, 5f), 1400) // aiming meanwhile doesn't stop it
        pipeline.dispatch(2, GestureAction.Catch, 1800)
        pipeline.dispatch(2, GestureAction.RightClick, 1900)
        assertEquals(1, sink.calls.count { it.name == "catch" })
        assertEquals(0, sink.calls.count { it.name == "click" })
        // At rest, the same tap is a right click.
        pipeline.dispatch(2, GestureAction.Catch, 2500)
        pipeline.dispatch(2, GestureAction.RightClick, 2600)
        assertEquals(1, sink.calls.count { it.name == "catch" })
        assertEquals(1, sink.calls.count { it.name == "click" })
    }

    @Test fun `after a click or a drag, or in another app, nothing coasts and two fingers click`() {
        val ends = listOf<InputPipeline.() -> Unit>({ dispatch(2, GestureAction.LeftClick, 50) }, { dispatch(2, GestureAction.DragStart, 50); dispatch(2, GestureAction.DragEnd, 60) }, { settled() })
        for (end in ends) {
            val (pipeline, sink) = build()
            pipeline.dispatch(2, GestureAction.Flick(5000f, 300f, 0), 0)
            pipeline.end()
            pipeline.dispatch(2, GestureAction.Catch, 100)
            pipeline.dispatch(2, GestureAction.RightClick, 110)
            assertEquals(1, sink.calls.count { it.name == "click" && it.args[3] == false })
        }
    }

    @Test fun `in reader mode a tap stops a coasting scroll instead of clicking`() {
        val (pipeline, sink) = build()
        pipeline.dispatch(2, GestureAction.Flick(-4900f, 488f, 1000), 1000)
        pipeline.dispatch(2, GestureAction.Catch, 1500)
        assertTrue(pipeline.caught)
        pipeline.dispatch(2, GestureAction.LeftClick, 1560)
        assertEquals(0, sink.calls.count { it.name == "click" }); assertEquals("scrollEnd", sink.calls.last().name)
        pipeline.dispatch(2, GestureAction.Catch, 2000)
        pipeline.dispatch(2, GestureAction.LeftClick, 2060)
        assertEquals(1, sink.calls.count { it.name == "click" })
    }

    @Test fun `scrolls where it is told to, and clicks at the pointer`() {
        val (pipeline, sink) = build()
        pipeline.scrollFrom = { Point(it.x + 100f, 7f) }
        pipeline.dispatch(2, GestureAction.Catch, 0)
        pipeline.dispatch(2, GestureAction.Scroll(0f, 20f), 10)
        pipeline.dispatch(2, GestureAction.Flick(-3000f, 1000f, 20), 20)
        pipeline.dispatch(2, GestureAction.LeftClick, 900)
        assertEquals(listOf(listOf(600f, 7f), listOf(600f, 7f), listOf(500f, 500f)), sink.calls.filter { it.name in listOf("scroll", "flick") }.map { it.args.subList(1, 3) } + listOf(sink.calls.last().args.subList(1, 3)))
    }

    @Test fun scrollForwards() {
        val (pipeline, sink) = build()
        pipeline.dispatch(2, GestureAction.Scroll(0f, 20f), 0)
        assertEquals(1, sink.calls.count { it.name == "scroll" })
    }

}
