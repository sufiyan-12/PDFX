package com.utilityapps.pdfx.engine.organize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrganizeMathTest {
    @Test fun everyN() = assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), everyN(5, 2))

    @Test fun oddEven() = assertEquals(listOf(listOf(0, 2), listOf(1)), oddEven(3))

    @Test fun bySizeStartsNewFileWhenFull() =
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3)), bySize(listOf(4L, 5L, 9L, 20L), 10))

    @Test fun fromStartsKeepsFrontMatterAndIgnoresBadStarts() =
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), fromStarts(listOf(4, 2, 2, 99), 5))

    @Test fun nUpGridsCoverAllCounts() {
        listOf(2, 4, 6, 9).forEach { assertEquals(it, gridFor(it).cols * gridFor(it).rows) }
        assertTrue(runCatching { gridFor(5) }.isFailure)
    }

    @Test fun placementFitsInsideCell() {
        val g = gridFor(4)
        // A4 portrait page into cell 0 and 3 of a 2x2 A4 sheet, 18pt margin.
        val (x0, y0, s) = cellPlacement(g, 0, 595f, 842f, 18f, 595f, 842f)
        assertEquals(18f, x0, 0.01f)
        assertTrue(y0 + 842f * s <= 842f - 18f + 0.01f)
        val (x3, y3, _) = cellPlacement(g, 3, 595f, 842f, 18f, 595f, 842f)
        assertTrue(x3 > x0 && y3 < y0)
        assertTrue(x3 + 595f * s <= 595f - 18f + 0.01f)
    }
}
