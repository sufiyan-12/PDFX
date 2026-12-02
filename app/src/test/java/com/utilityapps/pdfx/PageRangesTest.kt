package com.utilityapps.pdfx

import com.utilityapps.pdfx.engine.parseRanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PageRangesTest {
    @Test fun parsesRangesAndSinglePages() = assertEquals(listOf(1..3, 5..5), parseRanges("1-3, 5", 10))

    @Test fun rejectsOutOfBounds() { assertThrows(IllegalArgumentException::class.java) { parseRanges("2-11", 10) } }

    @Test fun rejectsReversedAndGarbage() {
        assertThrows(IllegalArgumentException::class.java) { parseRanges("5-2", 10) }
        assertThrows(IllegalArgumentException::class.java) { parseRanges("a", 10) }
        assertThrows(IllegalArgumentException::class.java) { parseRanges("", 10) }
    }
}
