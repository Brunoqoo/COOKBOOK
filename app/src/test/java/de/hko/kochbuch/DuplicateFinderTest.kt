package de.hko.kochbuch

import de.hko.kochbuch.domain.DuplicateFinder
import de.hko.kochbuch.domain.DuplicateFinder.Item
import de.hko.kochbuch.domain.DuplicateFinder.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateFinderTest {
    private val cake = listOf("250 g Mehl", "125 g Butter", "100 g Zucker", "2 Eier", "1 Pck. Backpulver")

    @Test
    fun sameLink() {
        val r = DuplicateFinder.find(
            listOf(
                Item("1", "Rahmfladen", "https://www.chefkoch.de/rezepte/1/Rahmfladen.html?utm_source=app", emptyList()),
                Item("2", "Mittelalterliche Rahmfladen", "https://chefkoch.de/rezepte/1/Rahmfladen.html", emptyList()),
            ),
        )
        assertEquals(1, r.size)
        assertEquals(Reason.SAME_LINK, r[0].reason)
    }

    @Test
    fun similarTitleAndIngredients() {
        val r = DuplicateFinder.find(
            listOf(
                Item("1", "Omas Rührkuchen", "Omas Backbuch", cake),
                Item("2", "Rührkuchen von Oma", null, cake.dropLast(1) + "Salz"),
                Item("3", "Linsensuppe", null, listOf("250 g Linsen", "1 Zwiebel", "1 l Brühe")),
            ),
        )
        assertEquals(1, r.size)
        assertEquals(Reason.SIMILAR, r[0].reason)
    }

    @Test
    fun differentRecipesWithSameIngredientsAreNotDuplicates() {
        val r = DuplicateFinder.find(
            listOf(
                Item("1", "Marmorkuchen", null, cake),
                Item("2", "Zitronenkuchen", null, cake),
            ),
        )
        assertTrue(r.isEmpty())
    }

    @Test
    fun ignoredPairs() {
        val items = listOf(Item("a", "Shakshuka", null, emptyList()), Item("b", "Shakshuka", null, emptyList()))
        assertEquals(1, DuplicateFinder.find(items).size)
        assertTrue(DuplicateFinder.find(items, setOf(DuplicateFinder.pairKey("b", "a"))).isEmpty())
    }
}
