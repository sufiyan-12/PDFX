package com.utilityapps.pdfx

import com.utilityapps.pdfx.engine.ml.findGutter
import com.utilityapps.pdfx.engine.ml.scanFileName
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Point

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

    @Test fun squarishAcceptsTiltedPageRejectsSkew() {
        assertTrue(com.utilityapps.pdfx.engine.ml.DocDetect.squarish(arrayOf(Point(10.0, 12.0), Point(200.0, 0.0), Point(215.0, 280.0), Point(20.0, 290.0))))
        assertFalse(com.utilityapps.pdfx.engine.ml.DocDetect.squarish(arrayOf(Point(0.0, 0.0), Point(300.0, 0.0), Point(320.0, 60.0), Point(0.0, 300.0))))
    }
}

class ReadableNameTest {
    private val t = java.time.LocalDateTime.of(2026, 12, 5, 1, 13, 9)
    @Test fun pickerIdGetsDatedName() = assertEquals("IMG_20261205_011309_130290.jpg", com.utilityapps.pdfx.files.readableName("130290.jpg", t))
    @Test fun realNameKept() = assertEquals("photo_a.jpg", com.utilityapps.pdfx.files.readableName("photo_a.jpg", t))
}

class FormLabelTest {
    @Test fun humanizesFieldIds() {
        assertEquals("Full name", com.utilityapps.pdfx.engine.edit.FormEngine.humanize("full_name"))
        assertEquals("Full name", com.utilityapps.pdfx.engine.edit.FormEngine.humanize("fullName"))
        assertEquals("Line1", com.utilityapps.pdfx.engine.edit.FormEngine.humanize("Address.Line1"))
    }
}
