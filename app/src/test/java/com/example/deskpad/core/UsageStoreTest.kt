package com.example.deskpad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class UsageStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun names() = tmp.root.list()!!.sorted()

    @Test fun `every file starts with the header and nothing is lost at a split`() {
        val s = UsageStore(tmp.root, maxBytes = 10_000, fileBytes = 20) { "head" }
        repeat(6) { s.append("line-$it") }
        s.close()
        val files = tmp.root.listFiles()!!.sortedBy { it.name }.map { it.readLines() }
        assertTrue(files.size > 1)
        assertTrue(files.all { it.first() == "head" })
        assertEquals((0..5).map { "line-$it" }, files.flatMap { it.drop(1) })
    }

    @Test fun `the oldest files go once the limit is reached`() {
        val s = UsageStore(tmp.root, maxBytes = 100, fileBytes = 20) { "h" }
        repeat(200) { s.append("line-%03d".format(it)) }
        s.close()
        assertTrue("${s.bytes()}", s.bytes() <= 110)
        assertTrue(tmp.root.listFiles()!!.maxBy { it.name }.readText().contains("line-199"))
    }

    @Test fun `a restart adds a new file and keeps the old one`() {
        UsageStore(tmp.root) { "h" }.apply { append("a"); close() }
        UsageStore(tmp.root) { "h" }.apply { append("b"); close() }
        assertEquals(listOf("usage-000001.csv", "usage-000002.csv"), names())
    }

    @Test fun `delete clears everything and logging can go on`() {
        val s = UsageStore(tmp.root) { "h" }
        s.append("a"); s.delete()
        assertEquals(0L, s.bytes())
        s.append("b"); s.close()
        assertEquals("h\nb\n", tmp.root.listFiles()!!.single().readText())
    }

    @Test fun `zip holds every file including unflushed lines`() {
        val s = UsageStore(tmp.root, fileBytes = 5) { "h" }
        s.append("first"); s.append("second")
        val out = ByteArrayOutputStream(); s.zipTo(out)
        val text = ZipInputStream(out.toByteArray().inputStream()).use { z ->
            generateSequence { z.nextEntry }.map { z.readBytes().decodeToString() }.toList()
        }
        assertEquals(listOf("h\nfirst\n", "h\nsecond\n"), text)
    }

    @Test fun `keyboard button steps through all three modes`() {
        val seen = generateSequence(KeyboardMode.SYSTEM) { it.next() }.take(4).toList()
        assertEquals(listOf(KeyboardMode.SYSTEM, KeyboardMode.NONE, KeyboardMode.DESKPAD, KeyboardMode.SYSTEM), seen)
    }
}
