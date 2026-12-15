package de.hko.kochbuch.domain

import kotlin.math.roundToInt

/**
 * Rechnet amerikanische/britische Einheiten (cups, oz, lb, °F, inch …) in metrische um.
 * Reine Textumwandlung – das gespeicherte Rezept bleibt unverändert.
 */
object UnitConverter {

    private const val CUP_ML = 240.0
    private const val OZ_G = 28.35
    private const val LB_G = 453.6
    private const val FLOZ_ML = 29.57

    private enum class Kind { CUP, OZ, LB, FLOZ, PINT, QUART, GALLON, STICK, INCH }

    private val tablespoons = setOf("tbsp", "tbsps", "tbs", "tablespoon", "tablespoons", "tbl")
    private val teaspoons = setOf("tsp", "tsps", "teaspoon", "teaspoons")

    /** Löffel in der üblichen Kurzform der App-Sprache: Deutsch EL/TL, sonst tbsp/tsp. */
    private fun spoon(table: Boolean, lang: String) = when {
        lang == "de" -> if (table) "EL" else "TL"
        else -> if (table) "tbsp" else "tsp"
    }

    // "(700 grams)" direkt hinter einer amerikanischen Angabe – dann diese nehmen
    private val metricInBrackets = Regex(
        "^\\(\\s*(\\d+(?:[.,]\\d+)?)\\s*(g|grams?|gramm|kg|kilograms?|ml|milliliters?|millilitres?|l|liters?|litres?)\\.?\\s*\\)\\s*",
        RegexOption.IGNORE_CASE,
    )

    private val unitKinds = mapOf(
        "cup" to Kind.CUP, "cups" to Kind.CUP,
        "oz" to Kind.OZ, "ounce" to Kind.OZ, "ounces" to Kind.OZ,
        "lb" to Kind.LB, "lbs" to Kind.LB, "pound" to Kind.LB, "pounds" to Kind.LB,
        "pint" to Kind.PINT, "pints" to Kind.PINT, "pt" to Kind.PINT,
        "quart" to Kind.QUART, "quarts" to Kind.QUART, "qt" to Kind.QUART,
        "gallon" to Kind.GALLON, "gallons" to Kind.GALLON, "gal" to Kind.GALLON,
        "stick" to Kind.STICK, "sticks" to Kind.STICK,
        "inch" to Kind.INCH, "inches" to Kind.INCH, "in" to Kind.INCH,
    )

    /** Gramm pro Cup für typische Zutaten – sonst werden Cups in ml umgerechnet. */
    private val gramsPerCup = listOf(
        listOf("powdered sugar", "icing sugar", "confectioner") to 120.0,
        listOf("brown sugar") to 220.0,
        listOf("almond flour", "almond meal", "ground almonds") to 96.0,
        listOf("whole wheat flour") to 120.0,
        listOf("bread flour") to 130.0,
        listOf("flour") to 125.0,
        listOf("sugar") to 200.0,
        listOf("butter") to 227.0,
        listOf("cocoa") to 85.0,
        listOf("oats", "oatmeal") to 90.0,
        listOf("chocolate chips", "chocolate chunks") to 170.0,
        listOf("walnuts", "pecans", "almonds", "hazelnuts", "nuts") to 120.0,
        listOf("shredded cheese", "grated cheese", "cheddar", "mozzarella") to 113.0,
        listOf("parmesan") to 100.0,
        listOf("rice") to 185.0,
        listOf("breadcrumbs", "bread crumbs", "panko") to 110.0,
        listOf("raisins") to 150.0,
        listOf("cornstarch", "corn starch") to 128.0,
    )

    // ---------- Zutaten ----------

    fun convertIngredient(input: String, lang: String = "en"): String {
        val line = SchemaParens.collapse(input)
        val ing = IngredientParser.parse(line)
        if (ing.isHeader) return line
        val amount = ing.amount ?: return convertText(line, lang)
        var name = ing.name
        val unitKey = ing.unit.lowercase().removeSuffix(".")
        if (unitKey in tablespoons || unitKey in teaspoons) {
            val sb = StringBuilder()
            if (ing.prefix.isNotEmpty()) sb.append(ing.prefix).append(' ')
            sb.append(formatAmount(amount))
            ing.amountMax?.let { sb.append('–').append(formatAmount(it)) }
            sb.append(' ').append(spoon(unitKey in tablespoons, lang))
            val rest = convertText(name.replace(Regex("^of\\s+", RegexOption.IGNORE_CASE), ""), lang)
            if (rest.isNotBlank()) sb.append(' ').append(rest.trim())
            return sb.toString()
        }
        var kind = unitKinds[unitKey]
        if (kind == null && ing.unit.isEmpty()) {
            // "fl oz" / "fl. oz." besteht aus zwei Wörtern
            val fl = Regex("^fl\\.?\\s*oz\\.?\\s*", RegexOption.IGNORE_CASE).find(name)
            if (fl != null) {
                kind = Kind.FLOZ
                name = name.substring(fl.value.length)
            }
        }
        if (kind == null) return convertText(line, lang)
        name = name.replace(Regex("^of\\s+", RegexOption.IGNORE_CASE), "")
        // Steht die metrische Menge schon dabei ("1 ½ lbs (700 grams) chicken"), die nehmen
        metricInBrackets.find(name)?.let { m ->
            val value = m.groupValues[1].replace(',', '.').toDoubleOrNull()
            if (value != null) {
                val u = m.groupValues[2].lowercase()
                val unit = when {
                    u.startsWith("kg") || u.startsWith("kilo") -> "kg"
                    u.startsWith("g") -> "g"
                    u.startsWith("ml") || u.startsWith("milli") -> "ml"
                    else -> "l"
                }
                val rest = convertText(name.substring(m.value.length), lang)
                val factor = if (unit == "kg" || unit == "l") 1000.0 else 1.0
                val base = if (unit == "kg") "g" else if (unit == "l") "ml" else unit
                return buildLine(ing.prefix, value * factor, null, base, rest)
            }
        }
        name = convertText(name, lang)

        val (perUnit, unit) = when (kind) {
            Kind.CUP -> gramsPerCup(name)?.let { it to "g" } ?: (CUP_ML to "ml")
            Kind.OZ -> OZ_G to "g"
            Kind.LB -> LB_G to "g"
            Kind.FLOZ -> FLOZ_ML to "ml"
            Kind.PINT -> 473.0 to "ml"
            Kind.QUART -> 946.0 to "ml"
            Kind.GALLON -> 3785.0 to "ml"
            Kind.STICK -> 113.0 to "g"
            Kind.INCH -> 2.54 to "cm"
        }
        return buildLine(ing.prefix, amount * perUnit, ing.amountMax?.let { it * perUnit }, unit, name)
    }

    private fun gramsPerCup(name: String): Double? {
        val n = name.lowercase()
        if (Regex("\\b(milk|water|broth|stock|cream|juice|oil|wine|syrup|honey)\\b").containsMatchIn(n) &&
            !n.contains("butter")) return null
        return gramsPerCup.firstOrNull { (keys, _) -> keys.any { n.contains(it) } }?.second
    }

    private fun buildLine(prefix: String, value: Double, max: Double?, unit: String, name: String): String {
        var u = unit
        var v = value
        var m = max
        val big = (m ?: v) >= 1000
        if (big && u == "g") { u = "kg"; v /= 1000; m = m?.div(1000) }
        if (big && u == "ml") { u = "l"; v /= 1000; m = m?.div(1000) }
        val sb = StringBuilder()
        if (prefix.isNotEmpty()) sb.append(prefix).append(' ')
        sb.append(number(v, u))
        if (m != null) sb.append('–').append(number(m, u))
        sb.append(' ').append(u)
        if (name.isNotBlank()) sb.append(' ').append(name.trim())
        return sb.toString()
    }

    private fun number(v: Double, unit: String): String = when (unit) {
        "cm" -> cmText(v)
        else -> formatAmount(v, unit)
    }

    // ---------- Fließtext (Schritte, Notizen, Klammern in Zutaten) ----------

    private const val NUM = "(\\d+(?:[.,]\\d+)?(?:\\s*/\\s*\\d+)?|\\d*\\s?[½¼¾⅓⅔])"

    private val tempRange = Regex("(\\d{3})\\s*(?:-|–|to)\\s*(\\d{3})\\s*(?:°\\s*|º\\s*|degrees\\s+)?(?:F\\b|Fahrenheit)", RegexOption.IGNORE_CASE)
    private val temp = Regex("(\\d{3})\\s*(?:°\\s*|º\\s*|degrees\\s+)?(?:F\\b|Fahrenheit)", RegexOption.IGNORE_CASE)
    private val dims = Regex("(\\d+(?:[.,]\\d+)?)\\s*[x×]\\s*(\\d+(?:[.,]\\d+)?)(?:\\s*[x×]\\s*(\\d+(?:[.,]\\d+)?))?\\s*-?\\s*(?:inches|inch|in\\.|\")", RegexOption.IGNORE_CASE)
    private val inch = Regex("$NUM\\s*-?\\s*(?:inches|inch|\"(?=\\s|$|[,.)]))", RegexOption.IGNORE_CASE)
    private val flOz = Regex("$NUM\\s*-?\\s*(?:fl\\.?\\s*oz\\.?|fluid\\s+ounces?)", RegexOption.IGNORE_CASE)
    private val oz = Regex("$NUM\\s*-?\\s*(?:oz\\.?|ounces?)(?![a-z])", RegexOption.IGNORE_CASE)
    private val lb = Regex("$NUM\\s*-?\\s*(?:lbs?\\.?|pounds?)(?![a-z])", RegexOption.IGNORE_CASE)
    private val cups = Regex("$NUM\\s*(?:cups?)(?![a-z])", RegexOption.IGNORE_CASE)
    private val quarts = Regex("$NUM\\s*(?:quarts?|qt\\.?)(?![a-z])", RegexOption.IGNORE_CASE)

    private val tbspText = Regex("(?<=\\d|\\d |[½¼¾⅓⅔] )(?:tablespoons?|tbsps?|tbs)\\.?(?![a-zA-Z])", RegexOption.IGNORE_CASE)
    private val tspText = Regex("(?<=\\d|\\d |[½¼¾⅓⅔] )(?:teaspoons?|tsps?)\\.?(?![a-zA-Z])", RegexOption.IGNORE_CASE)

    fun convertText(text: String, lang: String = "en"): String {
        if (text.isBlank()) return text
        var s = SchemaParens.collapse(text)
        s = tbspText.replace(s) { spoon(true, lang) }
        s = tspText.replace(s) { spoon(false, lang) }
        s = tempRange.replace(s) { "${celsius(it.groupValues[1])}–${celsius(it.groupValues[2])} °C" }
        s = temp.replace(s) { "${celsius(it.groupValues[1])} °C" }
        s = dims.replace(s) { m ->
            listOfNotNull(m.groupValues[1], m.groupValues[2], m.groupValues[3].ifEmpty { null })
                .joinToString(" × ") { cm(parse(it) ?: 0.0) } + " cm"
        }
        s = inch.replace(s) { m -> parse(m.groupValues[1])?.let { "${cm(it)} cm" } ?: m.value }
        s = flOz.replace(s) { m -> parse(m.groupValues[1])?.let { amount(it * FLOZ_ML, "ml") } ?: m.value }
        s = oz.replace(s) { m -> parse(m.groupValues[1])?.let { amount(it * OZ_G, "g") } ?: m.value }
        s = lb.replace(s) { m -> parse(m.groupValues[1])?.let { amount(it * LB_G, "g") } ?: m.value }
        s = quarts.replace(s) { m -> parse(m.groupValues[1])?.let { amount(it * 946, "ml") } ?: m.value }
        s = cups.replace(s) { m -> parse(m.groupValues[1])?.let { amount(it * CUP_ML, "ml") } ?: m.value }
        return s
    }

    private fun amount(v: Double, unit: String): String = when {
        v >= 1000 && unit == "g" -> "${formatAmount(v / 1000, "kg")} kg"
        v >= 1000 && unit == "ml" -> "${formatAmount(v / 1000, "l")} l"
        else -> "${formatAmount(v, unit)} $unit"
    }

    private fun parse(text: String): Double? = IngredientParser.parseNumber(text.trim(), 0)?.first

    private fun celsius(f: String): Int {
        val c = (f.toInt() - 32) * 5.0 / 9.0
        return ((c / 10).roundToInt() * 10) // 350 °F -> 180 °C wie in deutschen Rezepten
    }

    private fun cm(inches: Double): String = cmText(inches * 2.54)

    private fun cmText(v: Double): String {
        if (v >= 5) return v.roundToInt().toString()
        val r = (v * 2).roundToInt() / 2.0
        return (if (r == r.toInt().toDouble()) r.toInt().toString() else r.toString()).replace('.', ',')
    }

    // ---------- Ganzes Rezept ----------

    data class Fields(
        val ingredients: List<String>,
        val steps: List<String>,
        val notes: String,
        val description: String,
    )

    fun convert(f: Fields, lang: String = "en") = Fields(
        ingredients = f.ingredients.map { convertIngredient(it, lang) },
        steps = f.steps.map { convertText(it, lang) },
        notes = convertText(f.notes, lang),
        description = convertText(f.description, lang),
    )
}

/** Doppelte Klammern "((…))" zu einfachen – manche Webseiten liefern sie so. */
object SchemaParens {
    private val double = Regex("\\(\\(([^()]*)\\)\\)")
    fun collapse(s: String): String = double.replace(s, "($1)")
}
