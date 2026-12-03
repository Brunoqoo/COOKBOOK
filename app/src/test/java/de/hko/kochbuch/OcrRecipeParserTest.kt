package de.hko.kochbuch

import de.hko.kochbuch.domain.OcrRecipeParser
import org.junit.Assert.assertEquals
import org.junit.Test

class OcrRecipeParserTest {

    @Test
    fun withHeaders() {
        val blocks = listOf(
            listOf("Omas Apfelkuchen"),
            listOf("Für 12 Stück"),
            listOf("Zutaten", "250 g Mehl", "125 g Butter", "1 Ei"),
            listOf("Zubereitung"),
            listOf("1. Mehl, Butter und Ei zu einem", "Teig verkneten."),
            listOf("2. Äpfel schälen und in Spalten schnei-", "den."),
        )
        val r = OcrRecipeParser.parse(blocks)
        assertEquals("Omas Apfelkuchen", r.title)
        assertEquals(12, r.servings)
        assertEquals("Stück", r.servingsLabel)
        assertEquals(listOf("250 g Mehl", "125 g Butter", "1 Ei"), r.ingredients)
        assertEquals(
            listOf("Mehl, Butter und Ei zu einem Teig verkneten.", "Äpfel schälen und in Spalten schneiden."),
            r.steps,
        )
    }

    @Test
    fun amountColumn() {
        val blocks = listOf(
            listOf("Tomatensoße"),
            listOf("Zutaten"),
            listOf("800 g", "2", "2 EL"),
            listOf("Tomaten", "Zwiebeln", "Olivenöl"),
            listOf("Zubereitung"),
            listOf("Zwiebeln anschwitzen, Tomaten dazu und einkochen lassen."),
        )
        val r = OcrRecipeParser.parse(blocks)
        assertEquals(listOf("800 g Tomaten", "2 Zwiebeln", "2 EL Olivenöl"), r.ingredients)
        assertEquals(1, r.steps.size)
    }

    @Test
    fun withoutHeaders() {
        val blocks = listOf(
            listOf("Gurkensalat"),
            listOf("1 Gurke", "100 g Joghurt", "1 TL Dill"),
            listOf("Gurke hobeln, mit Joghurt und Dill mischen und abschmecken."),
        )
        val r = OcrRecipeParser.parse(blocks)
        assertEquals("Gurkensalat", r.title)
        assertEquals(3, r.ingredients.size)
        assertEquals(1, r.steps.size)
    }
}
