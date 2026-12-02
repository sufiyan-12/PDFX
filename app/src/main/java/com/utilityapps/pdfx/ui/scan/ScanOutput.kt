package com.utilityapps.pdfx.ui.scan

import android.graphics.Bitmap
import com.utilityapps.pdfx.engine.Ocr
import com.utilityapps.pdfx.engine.PdfEngine
import java.io.File

enum class CaptureType { Document, Whiteboard, Book, IdCard, BusinessCard }

enum class ScanOutput { Pdf, Jpg, Txt }

/** A9: turns captured page images into the chosen output(s) in [outDir]. Blocking: call on Dispatchers.IO. */
fun writeScanOutput(pages: List<File>, kind: ScanOutput, baseName: String, outDir: File, type: CaptureType = CaptureType.Document): List<File> {
    outDir.mkdirs()
    return when (kind) {
        ScanOutput.Pdf -> listOf(File(outDir, "$baseName.pdf").also {
            // ID cards: front and back share one page.
            PdfEngine.imagesToPdf(pages, it, searchable = true, perPage = if (type == CaptureType.IdCard) 2 else 1)
        })
        ScanOutput.Jpg -> pages.mapIndexed { i, f ->
            File(outDir, if (pages.size == 1) "$baseName.jpg" else "${baseName}_${i + 1}.jpg").also {
                PdfEngine.convertImage(f, it, null, Bitmap.CompressFormat.JPEG, 90)
            }
        }
        ScanOutput.Txt -> listOf(File(outDir, "$baseName.txt").also { out ->
            out.writeText(pages.joinToString("\n\n") { Ocr.extractText(it) })
        })
    }
}
