package de.hko.kochbuch.domain

/**
 * Findet vermutlich doppelte Rezepte:
 * - gleicher Weblink (ohne www/Tracking-Parameter), oder
 * - gleicher bzw. sehr ähnlicher Titel und überwiegend gleiche Zutaten.
 */
object DuplicateFinder {

    data class Item(val id: String, val title: String, val source: String?, val ingredients: List<String>)

    enum class Reason { SAME_LINK, SAME_TITLE, SIMILAR }

    data class Pair(val a: String, val b: String, val reason: Reason, val ingredientOverlap: Int) {
        /** Eindeutiger Schlüssel unabhängig von der Reihenfolge */
        val key: String get() = pairKey(a, b)
    }

    fun pairKey(a: String, b: String) = if (a < b) "$a|$b" else "$b|$a"

    private class Prepared(
        val id: String,
        val titleKey: String,
        val titleTokens: Set<String>,
        val link: String?,
        val ingredients: Set<String>,
    )

    private val stopWords = setOf("mit", "und", "vom", "von", "der", "die", "das", "den", "dem", "aus", "auf", "nach", "art", "a", "la", "al", "a")

    fun normalizeTitle(title: String): String = title.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    fun normalizeLink(source: String?): String? {
        val s = source?.trim()?.lowercase() ?: return null
        if (!s.startsWith("http") && !s.contains('.')) return null // kein Weblink (z. B. Kochbuch-Name)
        if (s.contains(' ')) return null
        return s.removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("m.")
            .substringBefore('#').substringBefore('?').trimEnd('/')
            .ifEmpty { null }
    }

    private fun prepare(item: Item): Prepared {
        val key = normalizeTitle(item.title)
        val tokens = key.split(' ').filter { it.length > 1 && it !in stopWords }.toSet()
        val ingredients = item.ingredients.mapNotNull { line ->
            val ing = IngredientParser.parse(line)
            if (ing.isHeader) null else ShoppingList.nameKey(if (ing.amount != null) ing.name else ing.raw)
                .takeIf { it.length > 1 }
        }.toSet()
        return Prepared(item.id, key, tokens, normalizeLink(item.source), ingredients)
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.count { it in b }
        return inter.toDouble() / (a.size + b.size - inter)
    }

    /** Wörter gelten als gleich bei Tippfehlern oder Endungen ("oma"/"omas", "bratlinge"/"bratlinge"). */
    private fun tokenMatch(x: String, y: String): Boolean = x == y ||
        (minOf(x.length, y.length) >= 3 && (x.startsWith(y) || y.startsWith(x)) && kotlin.math.abs(x.length - y.length) <= 2) ||
        (minOf(x.length, y.length) >= 5 && SourceGroups.distance(x, y) <= 1)

    private fun fuzzyJaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.count { x -> b.any { y -> tokenMatch(x, y) } }
        return inter.toDouble() / (a.size + b.size - inter).coerceAtLeast(1)
    }

    private fun titleSimilar(a: Prepared, b: Prepared): Boolean {
        if (a.titleKey.isEmpty() || b.titleKey.isEmpty()) return false
        if (fuzzyJaccard(a.titleTokens, b.titleTokens) >= 0.6) return true
        val longer = maxOf(a.titleKey.length, b.titleKey.length)
        return longer >= 6 && SourceGroups.distance(a.titleKey, b.titleKey) <= longer / 6
    }

    fun find(items: List<Item>, ignored: Set<String> = emptySet()): List<Pair> {
        val prepared = items.map { prepare(it) }
        val out = mutableListOf<Pair>()
        for (i in prepared.indices) {
            val a = prepared[i]
            for (j in i + 1 until prepared.size) {
                val b = prepared[j]
                if (pairKey(a.id, b.id) in ignored) continue
                val overlap = (jaccard(a.ingredients, b.ingredients) * 100).toInt()
                val reason = when {
                    a.link != null && a.link == b.link -> Reason.SAME_LINK
                    a.titleKey.isNotEmpty() && a.titleKey == b.titleKey &&
                        (a.ingredients.isEmpty() || b.ingredients.isEmpty() || overlap >= 30) -> Reason.SAME_TITLE
                    titleSimilar(a, b) && a.ingredients.size >= 3 && b.ingredients.size >= 3 && overlap >= 60 -> Reason.SIMILAR
                    else -> null
                }
                if (reason != null) out += Pair(a.id, b.id, reason, overlap)
            }
        }
        return out
    }
}
