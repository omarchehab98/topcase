package com.omarchehab.topcase.core

import java.text.Normalizer
import java.util.Locale

/**
 * What an app can be found by. [names] are its label first, then other names it goes by. [purposes] are the
 * [AppPurpose] keys Android vouches for. [says] is what else it says about itself, e.g. its shortcuts.
 */
class AppText(
    val id: String,
    val names: List<String>,
    val packageName: String,
    val purposes: Set<String> = emptySet(),
    val says: List<String> = emptyList(),
)

/** An app that fits a search, and the purposes it was found for. */
class Found(val id: String, val purposes: Set<String>)

/**
 * Finds apps by name, the way people shorten and misspell it, and by what they are for. The order is the one a
 * person would expect, best first:
 *
 *  1. the name itself, its beginning, the beginning of a word, the beginnings of several words ("pbe" for "PlayByEar"), letters
 *     left out ("msg");
 *  2. what the app is for, then the middle of a name;
 *  3. only if none of that fits: typing mistakes, the package name, what the app says about itself.
 *
 * Use moves an app up by about one step, or by more if it was opened for the same purpose before.
 */
class AppSearch(apps: List<AppText>) {

    /** A name, run together, and where its words start: "PlayByEar" is "playbyear" with 0, 4 and 6. */
    private class Name(text: String) {
        val parts = words(text)
        val all = parts.joinToString("")
        val starts = parts.runningFold(0) { at, w -> at + w.length }.dropLast(1)
        val acronym = text.trim().let { t -> t.length == 2 && t.all { it.isUpperCase() } }
    }

    private class Entry(val app: AppText) {
        val names = app.names.map(::Name).filter { it.all.isNotEmpty() }.distinctBy { it.all }
        val packageWords = packageWords(app.packageName)
        val says = app.says.flatMap(::words).toSet()
        /** How surely the app is for each purpose: about 1, or well below if it only mentions it. */
        val purposes = AppPurpose.all.mapNotNull { p -> surely(p).takeIf { it > 0f }?.let { p.key to it } }.toMap()

        private fun surely(p: AppPurpose): Float {
            val clues = p.words.map { words(it) }
            val named = names.any { n -> clues.any { c -> n.parts.windowed(c.size).any { part -> part.zip(c).all { (w, clue) -> tells(w, clue) } } } }
            if (p.key in app.purposes) return if (named) 1.05f else 1f
            // A brand is how the name begins. Further on it is just a word, e.g. "Sunday Chase".
            if (names.any { n -> n.starts.drop(1).plus(n.all.length).any { n.all.substring(0, it) in p.brands } }) return 1f
            if (named) return 0.95f
            val single = clues.filter { it.size == 1 }.map { it[0] }
            if (packageWords.any { w -> w in p.brands || single.any { tells(w, it) || it.length >= 5 && w.endsWith(it) || it.length >= 6 && it in w } }) return 0.85f
            if (says.any { w -> single.any { tells(w, it) } }) return 0.6f
            return 0f
        }

        private fun tells(word: String, clue: String) = stem(word) == stem(clue) || clue.length >= 4 && word.startsWith(clue)
    }

    private val entries = apps.map(::Entry)

    /** Best first. Nothing for an empty [query]; those that fit equally well stay in the order they came in. */
    fun find(query: String, use: AppUse = AppUse(), now: Long = 0): List<Found> {
        val typed = words(query, split = false).ifEmpty { return emptyList() }
        val asked = Asked(typed)
        var hits = entries.mapNotNull { e -> asked.fit(e, guess = false)?.let { e to it } }
        if (hits.none { it.second.score >= SURE }) hits = entries.mapNotNull { e -> asked.fit(e, guess = true)?.let { e to it } }
        // Better nothing than noise: what is sure, else the guesses, else the hunches.
        val best = hits.maxOfOrNull { it.second.score } ?: return emptyList()
        val least = if (best >= SURE) SURE else best - 5
        return hits.filter { it.second.score >= least }.map { (e, fit) ->
            val known = fit.purposes.maxOfOrNull { use.of(e.app.id, it, now) } ?: 0.0
            Found(e.app.id, fit.purposes) to fit.score + USED * share(use.of(e.app.id, now)) + USED_FOR * share(known)
        }.sortedByDescending { it.second }.map { it.first }
    }

    private class Fit(val score: Float, val purposes: Set<String> = emptySet())

    private class Asked(val typed: List<String>) {
        val all = typed.joinToString("")
        val words = typed.filter { it !in SMALL }.ifEmpty { typed }
        val phrase = typed.joinToString(" ")
        val purposes = purposesOf(phrase)
        val wordPurposes = words.map(::purposesOf)

        fun fit(e: Entry, guess: Boolean): Fit? {
            val whole = listOfNotNull(
                e.names.mapIndexedNotNull { i, n -> name(n, all)?.let { if (i == 0) it else minOf(it, PREFIX) - 2 } }.maxOrNull(),
                if (typed.size > 1) e.names.maxOfOrNull { shortFor(it) } else null,
                if (guess) guess(e, all, purposes) else null,
            ).maxOrNull()
            val (meant, why) = meaning(e, purposes)
            var best = Fit(maxOf(whole ?: 0f, meant), why)
            if (words.size > 1 || words.size < typed.size) words.mapIndexed { i, w ->
                val (m, y) = meaning(e, wordPurposes[i])
                Fit(maxOf(minOf(e.names.maxOfOrNull { name(it, w) ?: 0f } ?: 0f, PREFIX), m, if (guess) guess(e, w, wordPurposes[i]) ?: 0f else 0f), y)
            }.let { fits ->
                val met = fits.count { it.score > 0 }
                // A word that leads nowhere makes it a guess.
                val score = fits.map { it.score }.average().toFloat() * if (met < fits.size) 0.5f else if (words.size == 1) 0.85f else 0.95f
                if (score > best.score && met * 2 >= fits.size && (guess || met == fits.size)) best = Fit(score, fits.flatMap { it.purposes }.toSet() + why)
            }
            return best.takeIf { it.score > 0 }
        }

        /** The label is short for what was typed, e.g. "NRB" for "north river bakery". */
        private fun shortFor(n: Name): Float {
            fun short(name: String) = name.length in 2..6 && spells(name, typed) { typed[it] in SMALL }
            return if (short(n.all)) PREFIX - 5 else if (n.parts.size > 1 && short(n.parts[0])) WORD - 5 else 0f
        }
    }

    private companion object {
        // Steps of fit. USED is a little more than one step.
        const val EXACT = 140f
        const val PREFIX = 90f
        const val WORD = 80f
        const val SPELLED = 70f
        const val SKIPPED = 65f
        const val MEANT = 50f
        const val INSIDE = 44f
        const val SURE = 40f
        const val TYPO = 36f
        const val HUNCH = 5f
        const val USED = 12f
        const val USED_FOR = 60f

        val SMALL = setOf("a", "an", "and", "app", "apps", "at", "for", "i", "in", "me", "my", "of", "on", "the", "to", "with")
        val PACKAGE_NOISE = setOf("com", "org", "net", "io", "app", "apps", "android", "mobile", "client", "main", "co", "us", "www", "release", "prod")

        /** Half of the way for the first opening, then half of the rest. */
        fun share(n: Double) = 1 - Math.pow(0.5, n).toFloat()

        fun stem(w: String) = if (w.length > 3) w.removeSuffix("s") else w

        /** Lower case without accents. */
        fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKD).filter { it.category != CharCategory.NON_SPACING_MARK }

        /** The words of a text, as they are compared. With [split], also at capitals inside a word: "PlayByEar", "TVGuide". */
        fun words(s: String, split: Boolean = true): List<String> {
            val out = ArrayList<String>(); val word = StringBuilder()
            fun end() { if (word.isNotEmpty()) out += word.toString().lowercase(Locale.ROOT); word.clear() }
            val t = fold(s)
            for ((i, c) in t.withIndex()) {
                if (!c.isLetterOrDigit() && c.category != CharCategory.COMBINING_SPACING_MARK) { if (c != '\'' && c != '’') end(); continue }
                if (split && c.isUpperCase() && word.isNotEmpty() && (!word.last().isUpperCase() || t.getOrNull(i + 1)?.isLowerCase() == true)) end()
                word.append(c)
            }
            end()
            return out
        }

        /** Who hosts the code isn't what the app is. */
        fun packageWords(name: String): Set<String> {
            val parts = name.split('.')
            val hosted = parts.size > 3 && parts[1] in setOf("github", "gitlab")
            return parts.drop(if (hosted) 2 else 0).flatMap { words(it, split = false) + words(it) }.filter { it.length > 1 && it !in PACKAGE_NOISE }.toSet()
        }

        fun name(n: Name, q: String): Float? {
            val covered = 5f * q.length / n.all.length
            if (n.all == q) return EXACT
            if (n.all.startsWith(q)) return PREFIX + covered
            if (n.starts.any { n.all.startsWith(q, it) }) return WORD + covered
            if (q.length >= 2 && n.parts.size > 1) {
                if (spells(q, n.parts) { false } || (2 until n.parts.size).any { spells(q, n.parts.take(it)) { false } }) return SPELLED + covered
                if (spells(q, n.parts) { true }) return SKIPPED + covered
            }
            if (q.length >= 3 && q.drop(1).none { it in "aeiou" } && (n.parts + n.all).any { leavesOut(q, it) }) return SKIPPED + covered
            if ((q.length >= 3 || q.any { it.code >= 0x300 }) && q in n.all) return INSIDE + covered
            return null
        }

        /** Whether [short] is made of the beginnings of [words], in order, using up every one that isn't [optional]. */
        fun spells(short: String, words: List<String>, optional: (Int) -> Boolean): Boolean {
            fun from(at: Int, word: Int): Boolean {
                if (at == short.length) return (word until words.size).all(optional)
                if (word == words.size) return false
                var same = 0
                while (at + same < short.length && same < words[word].length && short[at + same] == words[word][same]) same++
                return (same downTo 1).any { from(at + it, word + 1) } || word > 0 && optional(word) && from(at, word + 1)
            }
            return from(0, 0)
        }

        /** "msg" for "messages". */
        fun leavesOut(short: String, word: String): Boolean {
            if (short[0] != word[0]) return false
            var at = 0
            for (c in word) if (at < short.length && short[at] == c) at++
            return at == short.length
        }

        /** The purposes a word or phrase asks for, and how exactly. */
        fun purposesOf(text: String): Map<String, Float> {
            val word = stem(text)
            val exact = AppPurpose.all.mapNotNull { p ->
                val at = p.asked.indexOfFirst { stem(it) == word }
                if (at < 0) null else p.key to if (at < p.words.size) 1f else 0.98f
            }
            if (exact.isNotEmpty() || text.length < 3) return exact.toMap()
            return AppPurpose.all.filter { p -> p.asked.any { it.startsWith(text) } }.associate { it.key to 0.95f }
        }

        fun meaning(e: Entry, asked: Map<String, Float>): Pair<Float, Set<String>> {
            val both = asked.filterKeys { it in e.purposes }
            return (both.maxOfOrNull { (p, fit) -> MEANT * fit * e.purposes.getValue(p) } ?: 0f) to both.keys
        }

        fun guess(e: Entry, q: String, purposes: Map<String, Float>): Float? {
            if (q.length < 3) return null
            var best = 0f
            if (e.packageWords.any { it.startsWith(q) } || e.says.any { it.startsWith(q) }) best = TYPO - 1
            for (n in e.names) for (w in n.parts + n.all) Typo.cost(q, w)?.let { best = maxOf(best, TYPO - 8 * it + 2f * q.length / maxOf(q.length, w.length)) }
            if (purposes.isEmpty() && q.length >= 5) for (p in AppPurpose.all) e.purposes[p.key]?.let { sure ->
                for (w in p.words) Typo.cost(q, w)?.let { best = maxOf(best, (TYPO - 4 - 8 * it) * sure) }
            }
            // Two letters say little, so their first is all there is to go by.
            if (best == 0f && q.length >= 4 && e.names[0].acronym && e.names[0].all[0] == q[0]) best = HUNCH
            return best.takeIf { it > 0 }
        }
    }
}
