package com.omarchehab.topcase.core

import kotlin.math.pow

/**
 * Which apps are opened most, so a search can put them first. Every opening counts one, and half as much a month
 * later. What an app was searched for is kept only as one of [AppPurpose]'s own words, never as it was typed.
 */
class AppUse private constructor(private val counts: Map<String, Count>) {

    private class Count(val n: Double, val day: Double)

    constructor() : this(emptyMap())

    fun opened(id: String, purposes: Set<String>, now: Long): AppUse {
        val day = now / DAY_MS
        return AppUse(counts + (listOf(id) + purposes.map { key(id, it) }).map { it to Count(count(it, day) + 1, day) })
    }

    fun of(id: String, now: Long) = count(id, now / DAY_MS)
    fun of(id: String, purpose: String, now: Long) = count(key(id, purpose), now / DAY_MS)

    /** Without apps that were uninstalled. */
    fun only(installed: Set<String>) = AppUse(counts.filterKeys { it.substringBefore('\t') in installed })

    fun save() = counts.entries.joinToString("\n") { (key, c) -> "%.3f %.3f %s".format(java.util.Locale.ROOT, c.n, c.day, key) }

    private fun count(key: String, day: Double) = counts[key]?.let { it.n * 0.5.pow((day - it.day).coerceAtLeast(0.0) / HALF_DAYS) } ?: 0.0

    companion object {
        private const val DAY_MS = 86_400_000.0
        private const val HALF_DAYS = 30

        private fun key(id: String, purpose: String) = "$id\t$purpose"

        fun load(saved: String) = AppUse(saved.lines().mapNotNull { line ->
            val (n, day, key) = line.split(" ", limit = 3).takeIf { it.size == 3 } ?: return@mapNotNull null
            key to Count(n.toDoubleOrNull() ?: return@mapNotNull null, day.toDoubleOrNull() ?: return@mapNotNull null)
        }.toMap())
    }
}
