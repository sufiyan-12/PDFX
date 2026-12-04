package com.utilityapps.pdfx

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.utilityapps.pdfx.engine.PdfEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Watermark, page numbers, crop and sign on a 2-page PDF; checks the output with PdfBox. */
@RunWith(AndroidJUnit4::class)
class EditToolsTest {
    private lateinit var dir: File
    private lateinit var src: File

    @Before fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PdfEngine.init(ctx)
        dir = File(ctx.cacheDir, "edit").apply { deleteRecursively(); mkdirs() }
        src = File(dir, "src.pdf")
        PDDocument().use { doc ->
            repeat(2) {
                val page = PDPage(PDRectangle.A4).also { doc.addPage(it) }
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f); cs.newLineAtOffset(100f, 700f); cs.showText("BODY"); cs.endText()
                }
            }
            doc.save(src)
        }
    }

    private fun text(f: File) = PDDocument.load(f).use { PDFTextStripper().getText(it) }

    @Test fun watermarkAddsText() {
        val out = File(dir, "wm.pdf").also { PdfEngine.watermark(src, it, "CONFIDENTIAL") }
        assertTrue(text(out).filterNot { it.isWhitespace() }.contains("CONFIDENTIAL")) // 45-degree text comes out one glyph per line
    }

    @Test fun pageNumbersAreAdded() {
        val t = text(File(dir, "num.pdf").also { PdfEngine.pageNumbers(src, it) })
        assertTrue(t, t.contains("1 / 2") && t.contains("2 / 2"))
    }

    @Test fun cropShrinksPage() {
        val out = File(dir, "crop.pdf").also { PdfEngine.crop(src, it, 0.1f, 0.1f, 0.1f, 0.1f) }
        PDDocument.load(out).use {
            val b = it.getPage(0).mediaBox
            assertEquals(PDRectangle.A4.width * 0.8f, b.width, 0.5f)
            assertEquals(PDRectangle.A4.height * 0.8f, b.height, 0.5f)
        }
    }

    @Test fun signStampsAnImage() {
        val sig = Bitmap.createBitmap(300, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val out = File(dir, "sig.pdf").also { PdfEngine.sign(src, it, sig, 2, 0) }
        PDDocument.load(out).use {
            assertEquals(0, it.getPage(0).resources.xObjectNames.count())
            assertEquals(1, it.getPage(1).resources.xObjectNames.count())
        }
    }
}
