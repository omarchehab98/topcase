package com.example.deskpad.core

/**
 * The apps on the Dock. An app keeps its place, so it can be found without looking. Opening one that
 * isn't there adds it, in place of the one unused longest if the Dock is full.
 */
data class DockApps(val slots: List<String> = emptyList(), private val recent: List<String> = emptyList()) {

    fun opened(id: String): DockApps {
        val next = when {
            id in slots -> slots
            slots.size < SIZE -> slots + id
            else -> { val out = slots.minBy { recent.indexOf(it) }; slots.map { if (it == out) id else it } }
        }
        return DockApps(next, (recent - id + id).filter { it in next })
    }

    /** Without apps that were uninstalled. */
    fun only(installed: Set<String>) = DockApps(slots.filter { it in installed }, recent.filter { it in installed })

    fun save() = slots.joinToString("\n") + "\n\n" + recent.joinToString("\n")

    companion object {
        const val SIZE = 5

        fun load(saved: String): DockApps {
            val parts = saved.split("\n\n")
            fun ids(i: Int) = parts.getOrElse(i) { "" }.split("\n").filter { it.isNotBlank() }
            return DockApps(ids(0), ids(1))
        }
    }
}
