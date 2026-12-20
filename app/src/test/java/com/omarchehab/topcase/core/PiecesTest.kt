package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PiecesTest {
    private fun row(y: Float, count: Int, width: Float = 1000f, high: Float = 40f) =
        List(count) { Box(it * width / count, y, (it + 1) * width / count - 4, y + high) }
    private val keys = listOf(7, 7, 10, 10, 9, 9, 5).flatMapIndexed { i, n -> row(i * 50f, n) }

    /** Put back together, the pieces of a tile are the tile. */
    private fun check(tiles: List<Box>) {
        val pieces = Pieces.cut(tiles, keys)
        assertEquals(keys.size, pieces.size)
        for (t in tiles.indices) {
            val own = pieces.filter { it.tile == t }.map { it.part }
            assertTrue("$t of ${tiles.size}", own.isNotEmpty())
            assertEquals(1f, own.map { (it.right - it.left) * (it.bottom - it.top) }.sum(), 1e-3f)
            for (p in own) assertTrue(p.left >= 0 && p.top >= 0 && p.right <= 1.001f && p.bottom <= 1.001f)
        }
    }

    @Test fun nothingIsLeftOut() {
        for (icons in 3..9) { check(row(0f, icons) + row(60f, 3)); check(row(0f, icons + 3)) }
    }

    @Test fun fromTheSameSide() {
        val tiles = row(0f, 4) + row(60f, 3)
        val pieces = Pieces.cut(tiles, keys)
        assertEquals(0, pieces[0].tile)      // top left key, first icon
        assertEquals(3, pieces[6].tile)      // top right key, last icon
        assertEquals(4, pieces[keys.size - 5].tile) // bottom left key, left button
        assertEquals(6, pieces.last().tile)
    }

    @Test fun noDockNoPieces() = assertTrue(Pieces.cut(emptyList(), keys).isEmpty())

    @Test fun halfway() = assertEquals(Box(5f, 10f, 20f, 30f), Box(0f, 0f, 10f, 10f).toward(Box(10f, 20f, 30f, 50f), 0.5f))
}
