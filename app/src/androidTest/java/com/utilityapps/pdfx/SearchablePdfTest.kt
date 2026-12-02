package com.utilityapps.pdfx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.utilityapps.pdfx.engine.PdfEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Capture-to-PDF smoke test without a camera: a rendered "photo" goes through OCR into a searchable PDF. */
@RunWith(AndroidJUnit4::class)
class SearchablePdfTest {
    @Test fun ocrTextIsExtractableFromOutput() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PdfEngine.init(ctx)
        val dir = File(ctx.cacheDir, "test").apply { deleteRecursively(); mkdirs() }
        val photo = File(dir, "page.jpg")
        Bitmap.createBitmap(1600, 2200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            Canvas(this).drawText("HELLO SEARCHABLE WORLD", 100f, 300f, Paint().apply { textSize = 90f; isAntiAlias = true })
        }.compress(Bitmap.CompressFormat.JPEG, 95, photo.outputStream())

        val out = File(dir, "out.pdf")
        val ocr = PdfEngine.imagesToPdf(listOf(photo, photo), out, searchable = true, perPage = 2)

        assertTrue(ocr, ocr.contains("SEARCHABLE"))
        PDDocument.load(out).use { doc ->
            assertEquals(1, doc.numberOfPages) // two images, ID-card layout
            assertTrue(PDFTextStripper().getText(doc).contains("SEARCHABLE"))
        }
    }
}
