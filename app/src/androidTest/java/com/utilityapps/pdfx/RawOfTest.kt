package com.utilityapps.pdfx

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.utilityapps.pdfx.engine.ml.rawOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RawOfTest {
    @Test fun editedCopiesShareTheirPagesOriginal() = assertEquals("photo_1_raw.jpg", rawOf(File("/x/photo_1_e99.jpg")).name)

    // Only a trailing _e<digits> is an edit marker, so unrelated names never collide.
    @Test fun otherNamesKeepTheirOwnOriginal() {
        assertEquals("scan_exam1_raw.jpg", rawOf(File("/x/scan_exam1.jpg")).name)
        assertEquals("scan_exam2_raw.jpg", rawOf(File("/x/scan_exam2.jpg")).name)
    }
}
