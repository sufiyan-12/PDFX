package com.utilityapps.pdfx

import com.utilityapps.pdfx.engine.pixelBoxToPdf
import com.utilityapps.pdfx.engine.suggestName
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TextLayerTest {
    @Test fun flipsYAndScales() {
        // 1000px-tall image drawn at (10, 20) at 0.5 pt/px; box spans x 100..300, y 800..900 px.
        assertArrayEquals(floatArrayOf(60f, 70f, 100f, 50f), pixelBoxToPdf(100, 800, 300, 900, 1000, 10f, 20f, 0.5f), 1e-4f)
    }

    @Test fun boxAtTopOfImageLandsAtTopOfDrawing() {
        val (_, y, _, h) = pixelBoxToPdf(0, 0, 10, 100, 1000, 0f, 0f, 1f).toList()
        assertEquals(1000f, y + h, 1e-4f)
    }

    @Test fun namesFromFirstWordyLine() {
        assertEquals("Invoice_No_42", suggestName("  12/05\nInvoice No. 42!\nTotal", "scan"))
        assertEquals("आधार_कार्ड", suggestName("आधार कार्ड", "scan"))
        assertEquals("scan", suggestName("12 34\n\n", "scan"))
    }
}
