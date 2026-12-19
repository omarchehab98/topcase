package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchTest {
    private fun app(label: String, pkg: String = "org.example." + label.filter { it.isLetterOrDigit() }, vararg purposes: String, says: List<String> = emptyList(), also: List<String> = emptyList()) =
        AppText(label, listOf(label) + also, pkg, purposes.toSet(), says)

    private val search = AppSearch(listOf(
        app("Applewood"), app("BlueMeadow Notes"), app("Canary Mail", "org.canary.client", AppPurpose.MAIL), app("Heron"), app("Heron Extra"),
        app("Letterbox", "org.example.box", AppPurpose.MAIL), app("Marble"), app("Marble Run", "org.example.run", AppPurpose.GAME), app("Night-Owl"), app("NRB", "org.example.n"),
        app("Orchid", "org.orchid.mobilebanking"), app("QT", "org.example.qq"), app("SongTrunk", "org.example.s", AppPurpose.MUSIC), app("The Marble"), app("Tulip", says = listOf("Scan a leaf")),
        app("Émile Zöe"), app("Камера", "org.example.cam", also = listOf("Kamera")), app("天気"),
    ))

    private fun find(q: String) = search.find(q).map { it.id }

    @Test fun `names come first, the closest before the rest`() {
        assertEquals(listOf("Marble", "Marble Run", "The Marble"), find("marble"))
        assertEquals(listOf("Marble", "Marble Run"), find("mar").take(2))
        assertEquals(listOf("Heron", "Heron Extra"), find("heron"))
        assertEquals("Heron Extra", find("heron e").single())
    }

    @Test fun `names can be shortened`() {
        assertEquals("BlueMeadow Notes", find("bmn").first())
        assertEquals("BlueMeadow Notes", find("meadow").first())
        assertEquals("SongTrunk", find("st").first())
        assertEquals("Letterbox", find("ltrbx").first())
        assertEquals("Night-Owl", find("nightowl").first())
        assertEquals("Night-Owl", find("night owl").first())
    }

    @Test fun `a label can be short for what is typed`() {
        assertEquals("NRB", find("north river bakery").first())
        assertEquals("NRB", find("north river of bakery").first())
        assertEquals(listOf("QT"), find("quartz"))
    }

    @Test fun `a slip is forgiven, but only if nothing fits as typed`() {
        assertEquals("Applewood", find("aplewood").first())
        assertEquals("Applewood", find("appkewood").first())
        assertEquals("Heron", find("hreon").first())
        assertEquals("Heron", find("jeron").first())
        assertEquals(listOf("Marble", "Marble Run", "The Marble"), find("marble"))
        assertTrue(find("xyzzy").isEmpty())
    }

    @Test fun `neighboring keys count less`() {
        assertTrue(Typo.neighbors('g', 'h')); assertTrue(Typo.neighbors('g', 't')); assertTrue(!Typo.neighbors('g', 'p'))
        assertTrue(Typo.cost("heron", "heton")!! < Typo.cost("heron", "hepon")!!)
        assertEquals(0f, Typo.cost("her", "heron")!!, 0f)
        assertEquals(null, Typo.cost("he", "ha"))
    }

    @Test fun `apps are found by what they are for`() {
        assertEquals(listOf("Canary Mail", "Letterbox"), find("mail"))
        assertEquals(listOf("Canary Mail", "Letterbox"), find("inbox"))
        assertEquals(listOf("Orchid"), find("bank"))
        assertEquals(listOf("SongTrunk"), find("songs"))
        assertEquals(listOf("SongTrunk"), find("musci"))
        assertEquals(setOf(AppPurpose.MAIL), search.find("email")[0].purposes)
        assertEquals(listOf("Tulip"), find("scan"))
    }

    @Test fun `accents and other scripts`() {
        assertEquals("Émile Zöe", find("emile").first())
        assertEquals("Émile Zöe", find("ZOE").first())
        assertEquals("Камера", find("каме").first())
        assertEquals("Камера", find("kamera").first())
        assertEquals("天気", find("気").first())
    }

    @Test fun `nothing for nothing`() {
        assertTrue(find("").isEmpty()); assertTrue(find(" -").isEmpty())
        assertTrue(AppSearch(emptyList()).find("a").isEmpty())
    }

    @Test fun `what was opened comes first next time`() {
        fun first(q: String, use: AppUse) = search.find(q, use, 0)[0].id
        assertEquals("Canary Mail", first("mail", AppUse()))
        val once = AppUse().opened("Letterbox", setOf(AppPurpose.MAIL), 0)
        assertEquals("Letterbox", first("mail", once)); assertEquals("Letterbox", first("emai", once))
        assertEquals("Marble Run", first("mar", AppUse().opened("Marble Run", emptySet(), 0)))
        // a name typed out is what it says, however often others are opened
        val often = (1..50).fold(AppUse()) { u, _ -> u.opened("Marble Run", setOf(AppPurpose.GAME), 0) }
        assertEquals("Marble", first("marble", often))
    }

    @Test fun `purposes are written as they are typed`() {
        for (p in AppPurpose.all) for (w in p.asked + p.brands) assertTrue(w, w.isNotEmpty() && w.all { it in 'a'..'z' || it in '0'..'9' || it == ' ' })
        assertEquals(AppPurpose.all.size, AppPurpose.all.map { it.key }.toSet().size)
    }
}
