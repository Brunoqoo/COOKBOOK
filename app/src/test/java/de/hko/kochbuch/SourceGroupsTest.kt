package de.hko.kochbuch

import de.hko.kochbuch.domain.SourceGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceGroupsTest {
    @Test
    fun findsSimilarSpellings() {
        val groups = SourceGroups.groups(
            listOf("Omas Backbuch", "Oma's Back-Buch", "omas backbuch", "Omas Bakbuch", "Dr. Oetker", "Jamie Oliver 5 Zutaten", "Kochen mit Kindern"),
        )
        assertEquals(1, groups.size)
        assertEquals(setOf("Omas Backbuch", "Oma's Back-Buch", "omas backbuch", "Omas Bakbuch"), groups[0].toSet())
    }

    @Test
    fun prefixAndUmlauts() {
        val groups = SourceGroups.groups(listOf("Dr. Oetker Backen", "Dr Oetker Backen macht Freude", "Süße Sünden", "Suesse Suenden"))
        assertEquals(2, groups.size)
        assertTrue(groups.any { it.toSet() == setOf("Süße Sünden", "Suesse Suenden") })
    }

    @Test
    fun keepsDifferentBooksApart() {
        assertTrue(SourceGroups.groups(listOf("Salate", "Suppen", "Kuchen", "Brot")).isEmpty())
    }
}
