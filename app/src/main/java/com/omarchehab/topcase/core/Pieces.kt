package com.omarchehab.topcase.core

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val middle get() = Point((left + right) / 2, (top + bottom) / 2)

    /** On the way to [to]. */
    fun toward(to: Box, t: Float) = Box(
        left + (to.left - left) * t, top + (to.top - top) * t, right + (to.right - right) * t, bottom + (to.bottom - bottom) * t,
    )
}

/**
 * How the Dock comes apart into the keyboard: every key is cut from a tile of the Dock, an icon or a button, and
 * together they are the whole of it. Pure.
 */
object Pieces {
    /** The part of tile number [tile] that becomes a key, in fractions of it. */
    data class Piece(val tile: Int, val part: Box)

    /** One for each of [keys], in their order. Rows come from rows, and what is on the left from the left. */
    fun cut(tiles: List<Box>, keys: List<Box>): List<Piece> {
        if (tiles.isEmpty()) return emptyList()
        val tileRows = rows(tiles); val keyRows = rows(keys)
        val from = IntArray(keys.size)
        for ((r, row) in keyRows.withIndex()) {
            val source = tileRows[r * tileRows.size / keyRows.size]
            for ((i, key) in row.withIndex()) from[key] = source[((i + 0.5f) * source.size / row.size).toInt()]
        }
        // None is left out: one without a key takes one from the tile that has most.
        for (t in tiles.indices) if (t !in from) {
            val rich = from.groupBy { it }.maxBy { it.value.size }
            if (rich.value.size > 1) from[from.indices.filter { from[it] == rich.key }.minBy { Math.abs(keys[it].middle.x - tiles[t].middle.x) }] = t
        }
        val pieces = arrayOfNulls<Piece>(keys.size)
        for (t in tiles.indices) {
            val own = keyRows.map { row -> row.filter { from[it] == t } }.filter { it.isNotEmpty() }
            for ((r, row) in own.withIndex()) for ((c, key) in row.withIndex()) {
                pieces[key] = Piece(t, Box(c / row.size.toFloat(), r / own.size.toFloat(), (c + 1) / row.size.toFloat(), (r + 1) / own.size.toFloat()))
            }
        }
        return pieces.map { it!! }
    }

    /** Numbers of the boxes, in rows from the top and each from the left. */
    private fun rows(boxes: List<Box>): List<List<Int>> {
        val rows = ArrayList<MutableList<Int>>()
        for (i in boxes.indices.sortedBy { boxes[it].middle.y }) {
            val row = rows.lastOrNull()?.takeIf { boxes[i].middle.y < boxes[it[0]].bottom }
            if (row != null) row += i else rows += mutableListOf(i)
        }
        return rows.map { row -> row.sortedBy { boxes[it].left } }
    }
}
