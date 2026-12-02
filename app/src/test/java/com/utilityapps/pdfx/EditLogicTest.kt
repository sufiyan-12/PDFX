package com.utilityapps.pdfx

import com.utilityapps.pdfx.engine.edit.PageGeo
import com.utilityapps.pdfx.engine.edit.Pattern
import com.utilityapps.pdfx.engine.edit.RedactFinder
import org.junit.Assert.assertEquals
import org.junit.Test

class EditLogicTest {
    private fun found(s: String, p: Pattern) = RedactFinder.match(s, setOf(p)).map { s.substring(it) }

    @Test fun aadhaar() {
        assertEquals(listOf("2345 6789 0123"), found("No 2345 6789 0123.", Pattern.Aadhaar))
        assertEquals(emptyList<String>(), found("1234 5678 9012", Pattern.Aadhaar)) // cannot start with 0/1
    }

    @Test fun pan() {
        assertEquals(listOf("ABCDE1234F"), found("PAN: ABCDE1234F", Pattern.Pan))
        assertEquals(emptyList<String>(), found("XABCDE1234FX", Pattern.Pan))
    }

    @Test fun phoneAndEmail() {
        assertEquals(listOf("+91 98765 43210"), found("call +91 98765 43210 now", Pattern.Phone))
        assertEquals(listOf("a.b@x.co.in"), found("mail a.b@x.co.in!", Pattern.Email))
    }

    // Displayed (X right, Y up) -> PDF space for each /Rotate on a 200x100 page at origin.
    @Test fun rotationMapping() {
        assertEquals(Pair(10f, 20f), PageGeo(200f, 100f, 0f, 0f, 0).toPdf(10f, 20f))
        // 90 cw: displayed is 100 wide x 200 tall; its bottom-left (0,0) is the unrotated bottom-right (200,0).
        assertEquals(Pair(200f, 0f), PageGeo(200f, 100f, 0f, 0f, 90).toPdf(0f, 0f))
        assertEquals(Pair(200f, 100f), PageGeo(200f, 100f, 0f, 0f, 180).toPdf(0f, 0f))
        assertEquals(Pair(0f, 100f), PageGeo(200f, 100f, 0f, 0f, 270).toPdf(0f, 0f))
        assertEquals(100f, PageGeo(200f, 100f, 0f, 0f, 90).dw)
    }
}
