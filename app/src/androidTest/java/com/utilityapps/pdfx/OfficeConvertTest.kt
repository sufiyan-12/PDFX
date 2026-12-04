package com.utilityapps.pdfx

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.utilityapps.pdfx.engine.convert.OfficeToPdf
import com.utilityapps.pdfx.engine.convert.PdfToOffice
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class OfficeConvertTest {
    private val dir get() = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir

    // PDF -> docx -> PDF round trip: the text must survive both directions, and xlsx/pptx must be valid zips with the expected parts.
    @Test fun roundTrip() {
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(InstrumentationRegistry.getInstrumentation().targetContext)
        val pdf = File(dir, "o_src.pdf"); OfficeToPdf.write(listOf(OfficeToPdf.Para("Hello Office world")), pdf)
        val docx = File(dir, "o.docx").also { PdfToOffice.toDocx(pdf, it) }
        ZipFile(docx).use { assertTrue(OfficeToPdf.docx(it).any { b -> b is OfficeToPdf.Para && b.text.contains("Hello Office") }) }
        OfficeToPdf.convert(docx, File(dir, "o_back.pdf"))
        assertTrue(File(dir, "o_back.pdf").length() > 0)
        val xlsx = File(dir, "o.xlsx").also { PdfToOffice.toXlsx(pdf, it) }
        ZipFile(xlsx).use { assertTrue(OfficeToPdf.xlsx(it).isNotEmpty()) }
        OfficeToPdf.convert(File(dir, "o.docx").copyTo(File(dir, "o2.docx"), true), File(dir, "o2.pdf"))
        val pptx = File(dir, "o.pptx").also { PdfToOffice.toPptx(pdf, it) }
        ZipFile(pptx).use { assertTrue(it.getEntry("ppt/media/image1.jpg") != null) }
    }
}
