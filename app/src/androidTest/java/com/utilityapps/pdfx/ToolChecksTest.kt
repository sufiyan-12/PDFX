package com.utilityapps.pdfx

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.optimize.compressDeep
import com.utilityapps.pdfx.engine.security.SanitizeOptions
import com.utilityapps.pdfx.engine.security.sanitize
import com.utilityapps.pdfx.engine.security.setPermissions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Engine checks on real fixtures pushed into the app's files/fx (see device-testing notes); skipped when a fixture is missing. */
@RunWith(AndroidJUnit4::class)
class ToolChecksTest {
    private lateinit var fx: File
    private lateinit var out: File

    @Before fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PdfEngine.init(ctx)
        fx = File(ctx.filesDir, "fx")
        out = File(ctx.cacheDir, "checks").apply { deleteRecursively(); mkdirs() }
    }

    private fun fixture(name: String) = File(fx, name).also { assumeTrue("missing $name", it.exists()) }

    @Test fun compressShrinksPhotoPdf() {
        val src = fixture("photos.pdf")
        for (l in PdfEngine.Level.entries) {
            val o = File(out, "c_$l.pdf").also { compressDeep(src, it, l, null) }
            Log.i("ToolChecks", "compress $l: ${src.length()} -> ${o.length()}")
            assertTrue("$l did not shrink", o.length() < src.length() * 0.7)
        }
    }

    @Test fun compressNeverGrowsTextPdf() {
        val src = fixture("report_8p.pdf")
        val o = File(out, "c_text.pdf").also { compressDeep(src, it, PdfEngine.Level.Medium, null) }
        Log.i("ToolChecks", "compress text: ${src.length()} -> ${o.length()}")
        assertTrue(o.length() <= src.length())
    }

    @Test fun repairReadsDamagedPdf() {
        val o = File(out, "r.pdf").also { PdfEngine.repair(fixture("damaged.pdf"), it) }
        val t = PDDocument.load(o).use { assertEquals(3, it.numberOfPages); PDFTextStripper().getText(it) }
        assertTrue(t, t.contains("Damaged test page 3"))
    }

    @Test fun metadataKeepsBlankFields() {
        val o = File(out, "m.pdf").also { PdfEngine.setMetadata(fixture("meta_test.pdf"), it, "New Title", "") }
        PDDocument.load(o).use {
            assertEquals("New Title", it.documentInformation.title)
            assertEquals("Old Author", it.documentInformation.author)
        }
    }

    @Test fun sanitizeRemovesEverythingSelected() {
        val o = File(out, "s.pdf").also { sanitize(fixture("sanitize_me.pdf"), it, SanitizeOptions(javaScript = true, attachments = true, links = true, annotations = true, formFields = true)) }
        PDDocument.load(o).use { d ->
            assertFalse(d.documentCatalog.cosObject.containsKey(COSName.OPEN_ACTION))
            assertTrue(d.documentCatalog.names?.embeddedFiles == null)
            assertTrue(d.getPage(0).annotations.isEmpty())
            assertTrue(d.documentInformation.title == null && d.documentCatalog.metadata == null)
        }
    }

    @Test fun replaceAllFindsEveryMatch() {
        val o = File(out, "rt.pdf")
        val n = com.utilityapps.pdfx.engine.edit.EditEngine.replaceAll(fixture("report_8p.pdf"), o, "revenue", "Income")
        assertTrue("replaced $n", n >= 8)
        PDDocument.load(o).use { assertEquals(8, it.numberOfPages) }
    }

    @Test fun permissionsAreWritten() {
        val o = File(out, "p.pdf").also { setPermissions(fixture("report_8p.pdf"), it, "owner1", allowPrint = true, allowCopy = false, allowEdit = false) }
        PDDocument.load(o).use { d ->
            val ap = d.currentAccessPermission
            assertTrue(d.isEncrypted); assertTrue(ap.canPrint()); assertFalse(ap.canExtractContent()); assertFalse(ap.canModify())
        }
    }
}
