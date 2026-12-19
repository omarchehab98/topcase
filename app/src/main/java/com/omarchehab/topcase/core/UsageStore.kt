package com.omarchehab.topcase.core

import java.io.BufferedWriter
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Append-only text log, split into files in [dir]. Past [maxBytes] in total the oldest file goes, so
 * it can stay on for weeks. Each file starts with [header], so it can be read on its own.
 * Use from one thread.
 */
class UsageStore(
    private val dir: File,
    private val maxBytes: Long = 200_000_000,
    private val fileBytes: Long = 10_000_000,
    private val header: () -> String,
) {
    private var writer: BufferedWriter? = null
    private var written = 0L

    private fun files() = dir.listFiles { f -> f.name.endsWith(".csv") }.orEmpty().sortedBy { it.name }

    fun bytes(): Long = files().sumOf { it.length() }

    fun append(line: String) {
        if (writer != null && written >= fileBytes) close()
        val w = writer ?: open().also { writer = it }
        w.write(line); w.write("\n")
        written += line.length + 1
    }

    private fun open(): BufferedWriter {
        dir.mkdirs()
        val old = files().toMutableList()
        var total = old.sumOf { it.length() }
        while (old.isNotEmpty() && total + fileBytes > maxBytes) total -= old.removeAt(0).run { length().also { delete() } }
        val next = (old.lastOrNull()?.name?.filter(Char::isDigit)?.toInt() ?: 0) + 1
        val head = header()
        written = head.length + 1L
        return File(dir, "usage-%06d.csv".format(next)).bufferedWriter().apply { write(head); write("\n") }
    }

    fun flush() { writer?.flush() }

    /** Ends the current file; the next line starts a new one. */
    fun close() { writer?.close(); writer = null }

    fun delete() { close(); files().forEach { it.delete() } }

    fun zipTo(out: OutputStream) {
        flush()
        ZipOutputStream(out).use { zip ->
            for (f in files()) {
                zip.putNextEntry(ZipEntry(f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}
