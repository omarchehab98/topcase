package com.example.deskpad.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DockAppsTest {
    private fun dock(vararg ids: String) = ids.fold(DockApps()) { d, id -> d.opened(id) }

    @Test fun `apps stay where they are`() =
        assertEquals(listOf("a", "b", "c"), dock("a", "b", "c", "a", "b").slots)

    @Test fun `a full dock replaces the app unused longest, in its place`() =
        assertEquals(listOf("a", "f", "c", "d", "e"), dock("a", "b", "c", "d", "e", "a", "f").slots)

    @Test fun `apps that were never opened go first`() =
        assertEquals(listOf("x", "new", "y", "z", "w"), DockApps(listOf("x", "s", "y", "z", "w"))
            .opened("x").opened("y").opened("z").opened("w").opened("new").slots)

    @Test fun `survives saving`() {
        val d = dock("a", "b", "c", "d", "e", "a")
        assertEquals(d, DockApps.load(d.save()))
        assertEquals(DockApps(), DockApps.load(DockApps().save())); assertEquals(DockApps(), DockApps.load(""))
        assertEquals(DockApps(listOf("a", "b")), DockApps.load(DockApps(listOf("a", "b")).save()))
    }

    @Test fun `forgets uninstalled apps`() = assertEquals(listOf("a", "c"), dock("a", "b", "c").only(setOf("a", "c")).slots)
}
