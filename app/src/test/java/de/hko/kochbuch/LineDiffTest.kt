package de.hko.kochbuch

import de.hko.kochbuch.domain.LineDiff
import de.hko.kochbuch.domain.LineDiff.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LineDiffTest {
    @Test
    fun changedIngredient() {
        val d = LineDiff.diff(
            listOf("200 g Mehl", "2 Eier", "Salz"),
            listOf("250 g Mehl", "2 Eier", "Salz", "1 Prise Zucker"),
        )
        assertEquals(
            listOf(
                LineDiff.Line("200 g Mehl", Type.REMOVED),
                LineDiff.Line("250 g Mehl", Type.ADDED),
                LineDiff.Line("2 Eier", Type.SAME),
                LineDiff.Line("Salz", Type.SAME),
                LineDiff.Line("1 Prise Zucker", Type.ADDED),
            ),
            d,
        )
    }

    @Test
    fun identical() {
        assertFalse(LineDiff.hasChanges(LineDiff.diff(listOf("a", "b"), listOf("a ", "b"))))
    }
}
