package de.hko.kochbuch.domain

/**
 * Macht aus erkanntem Text (Blöcke mit Zeilen) einen Rezeptentwurf.
 * Das ist eine Heuristik – das Ergebnis wird im Editor kontrolliert.
 */
object OcrRecipeParser {

    data class Result(
        val title: String,
        val servings: Int?,
        val servingsLabel: String,
        val ingredients: List<String>,
        val steps: List<String>,
    )

    private val ingredientsHeader = Regex("^(zutaten|zutatenliste|ingredients|sie brauchen|man braucht|einkaufsliste)\\b.*", RegexOption.IGNORE_CASE)
    private val stepsHeader = Regex(
        "^(zubereitung|anleitung|so geht'?s|so wird'?s gemacht|arbeitsschritte|zubereitungsschritte|instructions|method|directions)\\b.*",
        RegexOption.IGNORE_CASE,
    )
    private val servingsRegex = Regex(
        "(?:für|fuer|ergibt|reicht für)?\\s*(\\d+)\\s*(personen|portionen|stück|stk\\.?|pers\\.?)",
        RegexOption.IGNORE_CASE,
    )
    private val stepNumber = Regex("^\\s*(\\d{1,2})[.)]\\s+")

    /** Sieht die Zeile aus wie "200 g Mehl" oder "1 Prise Salz"? */
    fun looksLikeIngredient(line: String): Boolean {
        val l = line.trim()
        if (l.length > 70) return false
        if (stepNumber.containsMatchIn(l) && l.length > 30) return false
        val parsed = IngredientParser.parse(l)
        if (parsed.amount != null) return true
        return Regex("^(etwas|prise|salz|pfeffer|öl zum|fett für|butter für)", RegexOption.IGNORE_CASE).containsMatchIn(l)
    }

    /** Nur Menge (+Einheit), ohne Zutat – kommt vor, wenn Mengen in eigener Spalte stehen. */
    private fun isAmountOnly(line: String): Boolean {
        val p = IngredientParser.parse(line)
        return p.amount != null && p.name.isEmpty()
    }

    fun parse(blocks: List<List<String>>): Result {
        val cleanBlocks = blocks.map { b -> b.map { it.trim() }.filter { it.isNotEmpty() } }.filter { it.isNotEmpty() }
        val lines = cleanBlocks.flatten()

        var servings: Int? = null
        var servingsLabel = "Portionen"
        lines.firstNotNullOfOrNull { servingsRegex.find(it) }?.let {
            servings = it.groupValues[1].toIntOrNull()
            servingsLabel = it.groupValues[2].replaceFirstChar { c -> c.uppercase() }.let { l ->
                if (l.startsWith("Pers", ignoreCase = true)) "Personen" else l
            }
        }

        // Position der Überschriften (als Index im Block)
        val ingIdx = cleanBlocks.indexOfFirst { b -> ingredientsHeader.matches(b.first()) }
        val stepIdx = cleanBlocks.indexOfFirst { b -> stepsHeader.matches(b.first()) }

        val title = lines.firstOrNull { l ->
            !ingredientsHeader.matches(l) && !stepsHeader.matches(l) && !looksLikeIngredient(l) &&
                !servingsRegex.containsMatchIn(l) && l.length in 3..80 && l.any { it.isLetter() }
        }.orEmpty()

        val ingredientLines = mutableListOf<String>()
        val stepBlocks = mutableListOf<List<String>>()

        if (ingIdx >= 0 || stepIdx >= 0) {
            cleanBlocks.forEachIndexed { i, block ->
                val body = if (i == ingIdx || i == stepIdx) block.drop(1) else block
                when {
                    stepIdx >= 0 && i >= stepIdx && (ingIdx < stepIdx || i < ingIdx) -> stepBlocks += body
                    ingIdx >= 0 && i >= ingIdx -> {
                        // Im Zutatenbereich: lange Fließtext-Blöcke sind vermutlich doch Schritte
                        if (stepIdx < 0 && body.none { looksLikeIngredient(it) } && body.joinToString(" ").length > 120) {
                            stepBlocks += body
                        } else {
                            ingredientLines += body
                        }
                    }
                    ingIdx < 0 && i < stepIdx -> {
                        // Keine "Zutaten"-Überschrift: Zutatenblöcke vor der Zubereitung erkennen
                        val ingCount = body.count { looksLikeIngredient(it) || isAmountOnly(it) }
                        if (ingCount * 2 >= body.size) ingredientLines += body
                    }
                    else -> Unit // Titel/Einleitung
                }
            }
        } else {
            // Keine Überschriften: nach Aussehen sortieren
            for (block in cleanBlocks) {
                val ingCount = block.count { looksLikeIngredient(it) || isAmountOnly(it) }
                if (ingCount * 2 >= block.size && block.all { it.length <= 70 }) ingredientLines += block
                else stepBlocks += block
            }
        }

        return Result(
            title = title,
            servings = servings,
            servingsLabel = servingsLabel,
            ingredients = mergeAmountColumns(ingredientLines).filter { it != title },
            steps = buildSteps(stepBlocks).filter { it != title },
        )
    }

    /**
     * Steht z. B. "200 g / 2 EL / 1" untereinander und danach "Mehl / Öl / Ei",
     * werden die Zeilen paarweise zusammengeführt.
     */
    private fun mergeAmountColumns(lines: List<String>): List<String> {
        val amounts = lines.filter { isAmountOnly(it) }
        if (amounts.size >= 2 && amounts.size * 2 >= lines.size - 1) {
            val names = lines.filter { !isAmountOnly(it) && !it.endsWith(":") }
            if (names.size == amounts.size) {
                return amounts.zip(names) { a, n -> "$a $n" }
            }
        }
        // Einzelne Menge in einer Zeile, Zutat in der nächsten
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            if (isAmountOnly(l) && i + 1 < lines.size && !looksLikeIngredient(lines[i + 1])) {
                out += "$l ${lines[i + 1]}"
                i += 2
            } else {
                out += l
                i++
            }
        }
        return out
    }

    /** Zeilen eines Blocks zu Sätzen zusammenfügen, nummerierte Schritte trennen. */
    private fun buildSteps(blocks: List<List<String>>): List<String> {
        val steps = mutableListOf<String>()
        for (block in blocks) {
            val sb = StringBuilder()
            fun flush() {
                val s = sb.toString().trim()
                if (s.isNotEmpty()) steps += s
                sb.clear()
            }
            for (line in block) {
                if (stepNumber.containsMatchIn(line)) {
                    flush()
                    sb.append(line.replaceFirst(stepNumber, ""))
                    continue
                }
                if (sb.isEmpty()) {
                    sb.append(line)
                } else if (sb.endsWith("-") && line.firstOrNull()?.isLowerCase() == true) {
                    // Silbentrennung: "Zwie-" + "beln"
                    sb.setLength(sb.length - 1)
                    sb.append(line)
                } else {
                    sb.append(' ').append(line)
                }
            }
            flush()
        }
        return steps
    }
}
