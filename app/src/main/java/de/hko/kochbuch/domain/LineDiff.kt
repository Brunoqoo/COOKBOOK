package de.hko.kochbuch.domain

/** Zeilenweiser Vergleich zweier Listen (z. B. Zutaten alt/neu). */
object LineDiff {
    enum class Type { SAME, ADDED, REMOVED }

    data class Line(val text: String, val type: Type)

    fun diff(old: List<String>, new: List<String>): List<Line> {
        val a = old.map { it.trim() }
        val b = new.map { it.trim() }
        // Längste gemeinsame Teilfolge (LCS)
        val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) {
            for (j in b.indices.reversed()) {
                lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
        val out = mutableListOf<Line>()
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> { out += Line(b[j], Type.SAME); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { out += Line(a[i], Type.REMOVED); i++ }
                else -> { out += Line(b[j], Type.ADDED); j++ }
            }
        }
        while (i < a.size) out += Line(a[i++], Type.REMOVED)
        while (j < b.size) out += Line(b[j++], Type.ADDED)
        return out
    }

    fun hasChanges(lines: List<Line>) = lines.any { it.type != Type.SAME }
}
