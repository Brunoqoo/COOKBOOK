package de.hko.kochbuch.domain

/** Findet ähnlich geschriebene Quellen ("Omas Backbuch" / "Oma's Back-Buch" / "omas backbuch"). */
object SourceGroups {

    /** Vergleichsschlüssel: klein, Umlaute ausgeschrieben, nur Buchstaben und Ziffern. */
    fun key(name: String): String = name.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .filter { it.isLetterOrDigit() }

    fun distance(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            cur.copyInto(prev)
        }
        return prev[b.length]
    }

    private fun similar(a: String, b: String): Boolean {
        val ka = key(a)
        val kb = key(b)
        if (ka.isEmpty() || kb.isEmpty()) return false
        if (ka == kb) return true
        val shorter = minOf(ka.length, kb.length)
        // Kleine Tippfehler: 1 Zeichen bei kurzen, bis 2 bei längeren Namen
        val allowed = if (shorter < 8) 1 else 2
        if (distance(ka, kb) <= allowed) return true
        // Eines ist Anfang des anderen ("Dr Oetker" / "Dr Oetker Backbuch") – nur bei längeren Namen
        return shorter >= 6 && (ka.startsWith(kb) || kb.startsWith(ka))
    }

    /** Gruppen mit mindestens zwei ähnlichen Namen, größte Gruppe zuerst. */
    fun groups(names: List<String>): List<List<String>> {
        val parent = IntArray(names.size) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            return r
        }
        for (i in names.indices) for (j in i + 1 until names.size) {
            if (similar(names[i], names[j])) parent[find(i)] = find(j)
        }
        return names.indices.groupBy { find(it) }.values
            .filter { it.size > 1 }
            .map { idx -> idx.map { names[it] } }
            .sortedByDescending { it.size }
    }
}
