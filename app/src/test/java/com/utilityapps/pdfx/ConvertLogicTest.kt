package com.utilityapps.pdfx

import com.utilityapps.pdfx.engine.convert.ImageTools
import com.utilityapps.pdfx.engine.convert.PdfLongImage
import com.utilityapps.pdfx.engine.convert.TextToPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvertLogicTest {
    @Test fun fitToSizePicksHighestQualityThatFits() {
        val (q, s) = ImageTools.fitToSize(500) { qu, sc -> (qu * sc * sc * 10).toLong() }
        assertEquals(1f, s); assertEquals(50, q)
    }

    @Test fun fitToSizeDownscalesWhenQualityAloneFails() {
        val (q, s) = ImageTools.fitToSize(50) { qu, sc -> (qu * sc * sc * 10).toLong() }
        assertTrue(s < 1f); assertTrue(q * s * s * 10 <= 50)
    }

    @Test fun fitToSizeFallsBackToSmallest() {
        assertEquals(10 to .2f, ImageTools.fitToSize(1) { _, _ -> 1000 })
    }

    @Test fun splitGroupsPagesUnderCap() {
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3)), PdfLongImage.split(listOf(400, 500, 600, 2000), 1000))
    }

    @Test fun paginateBreaksLines() {
        assertEquals(listOf(0..2, 3..5, 6..6), TextToPdf.paginate(IntArray(7) { (it + 1) * 10 }, 30))
        assertEquals(listOf(0..0, 1..1), TextToPdf.paginate(intArrayOf(100, 200), 50))
        assertEquals(1, TextToPdf.paginate(IntArray(0), 50).size)
    }
}
