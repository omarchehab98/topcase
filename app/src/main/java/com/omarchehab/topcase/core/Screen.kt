package com.omarchehab.topcase.core

/** The lists that cover the screen while something is picked from them. */
enum class Find { CLIPS, APPS }

/**
 * What the phone shows, in full: one value, changed only by [on]. Three things that know nothing of each other: which
 * [panel] is at the bottom, whether one finger scrolls ([reader]), and the list that is [open] over it, if any. What lies
 * beside the phone ([gear]) has a say in the panel as it comes, and the hand has the last word, except where the gear takes
 * Topcase's keyboard away. A list leads back to what was there, and reader mode ends only when the person ends it.
 */
data class Screen(
    val panel: Panel = Panel.DOCK,
    val reader: Boolean = false,
    val open: Find? = null,
    /** The keys are up to search in the [open] list, not put away to look at it. */
    val searching: Boolean = false,
    val gear: Gear = Gear.NONE,
) {
    sealed interface Event {
        /** The switch. Over a list it puts the keys away or back, and the list stays. */
        data class Show(val panel: Panel) : Event
        data class Read(val on: Boolean) : Event
        /** A list opened, in place of another if need be, or put its keys away or back. */
        data class Opened(val list: Find, val searching: Boolean) : Event
        data class Closed(val list: Find) : Event
        /** Something to type or point with came or went. */
        data class Beside(val gear: Gear) : Event
    }

    fun on(event: Event): Screen = when (event) {
        is Event.Show -> when {
            event.panel == Panel.KEYBOARD && !gear.keys -> this
            open == null -> copy(panel = event.panel)
            event.panel == Panel.DOCK -> copy(panel = Panel.DOCK, searching = false)
            else -> copy(searching = true) // only for the search, so the list still leads back to the Dock
        }
        is Event.Read -> copy(reader = event.on)
        is Event.Opened -> copy(open = event.list, searching = event.searching)
        is Event.Closed -> if (open == event.list) copy(open = null, searching = false) else this // another has taken its place
        is Event.Beside -> copy(gear = event.gear, panel = if (!event.gear.keys) Panel.DOCK else event.gear.panel?.takeIf { it != gear.panel } ?: panel)
    }

    /** Whether the keyboard is up, as the panel or for a list. Never beside a real one, which a list searches with. */
    val keys get() = gear.keys && if (open != null) searching else panel == Panel.KEYBOARD

    /** The list that gets what is typed and said. Without one, that is for the monitor or the draft. */
    val into get() = open?.takeIf { searching }

    /** Whether the panels change places in a wave on [event]. Not under an icon picked up from a list, or where the keyboard was anyway. */
    fun waves(event: Event) = on(event).let { next ->
        next.keys != keys && (event is Event.Show || event is Event.Beside || (open == null) != (next.open == null) && next.panel == Panel.DOCK)
    }

    /** The row of three, the same in every view. Each button shows what pressing it does now. */
    fun row(listening: Boolean, next: Panel = panel.other) = listOf(
        Button.CLIPBOARD,
        if (next == Panel.DOCK) Button.DOCK else Button.KEYBOARD,
        if (listening) Button.STOP else Button.DICTATE,
    )

    /** Whether the switch shows. Without Topcase's keyboard it has nowhere to go, and its place stays free. */
    val switches get() = gear.keys

    enum class Button(val label: String) {
        CLIPBOARD("Clipboard"), DOCK("Dock"), KEYBOARD("Keyboard"),
        DICTATE("Dictate"), STOP("Stop dictation"),
    }
}
