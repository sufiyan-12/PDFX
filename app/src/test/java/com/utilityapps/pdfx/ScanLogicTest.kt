package com.utilityapps.pdfx

import com.utilityapps.pdfx.engine.ml.findGutter
import com.utilityapps.pdfx.engine.ml.scanFileName
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ScanLogicTest {
    private val t = LocalDateTime.of(2026, 12, 2, 9, 5)

    @Test fun pattern() {
        assertEquals("Scan_2026-12-02_0905", scanFileName("Scan_{yyyy-MM-dd}_{HHmm}", t))
        assertEquals("a_b", scanFileName("a/b", t))
        assertEquals("Scan_2026-12-02_0905", scanFileName("{qqqqqqqq}", t)) // invalid -> default
    }

    @Test fun gutterFoundOffCentre() {
        val d = DoubleArray(100) { 0.1 }; d[45] = 0.8
        assertEquals(45, findGutter(d))
    }

    @Test fun gutterDefaultsToCentre() = assertEquals(50, findGutter(DoubleArray(100) { 0.2 }))
}
