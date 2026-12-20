package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WordOddsTest {
    private val lines = File("src/main/assets/words.txt").readLines()
    private val odds = WordOdds(lines)

    @Test fun `the whole word counts, not just its last letter`() {
        // After o alone, n is likelier than m. After "tomo" only r goes on.
        assertTrue(odds.after("tomo", 'r') > odds.after("tomo", 't') + 3)
        assertTrue(odds.after("keybo", 'a') > odds.after("keybo", 's') + 3)
        assertTrue(odds.after("wh", 'a') > odds.after("wh", 's')); assertEquals(odds.after("th", 'e'), odds.after("Th", 'E'))
    }

    @Test fun `an unknown word leans on its last letter`() {
        for (begun in listOf("ljublj", "${WordOdds.UNKNOWN}t")) for (c in 'a'..'z') {
            assertEquals("$begun$c", LetterOdds.after(begun.last(), c).toFloat(), odds.after(begun, c), 0.01f)
        }
        assertEquals(0f, odds.after("${WordOdds.UNKNOWN}", 'a'), 0.01f)
    }

    @Test fun `the list is in order, which the search relies on`() {
        val words = lines.map { it.substringBefore(' ') }
        assertEquals(words.sorted(), words); assertTrue(lines.all { it.matches(Regex("[a-z]+ [1-9][0-9]*")) })
    }
}
