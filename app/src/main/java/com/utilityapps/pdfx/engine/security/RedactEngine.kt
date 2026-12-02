package com.utilityapps.pdfx.engine.security

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.utilityapps.pdfx.engine.organize.openPdf
import java.io.File

/**
 * Raster-safe redaction. Each page that has boxes is rendered, painted black and replaced by the picture, so the text
 * under the boxes is really gone (no text layer, annotations or metadata survive on those pages). Other pages are copied as is.
 * Document metadata is not carried over. The input must not be encrypted.
 */
object RedactEngine {
    /** [boxes]: 0-based page index to rectangles, each coordinate a fraction 0..1 of the page width/height, origin top-left (as the page is displayed). */
    fun redact(input: File, output: File, boxes: Map<Int, List<RectF>>, dpi: Int = 200) {
        require(boxes.values.any { it.isNotEmpty() }) { "Mark at least one area to remove." }
        val black = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
        openPdf(input).use { src ->
            ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { r ->
                    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { dest ->
                        for (i in 0 until src.numberOfPages) {
                            val rects = boxes[i].orEmpty()
                            if (rects.isEmpty()) { dest.importPage(src.getPage(i)); continue }
                            r.openPage(i).use { p ->
                                val bmp = Bitmap.createBitmap(p.width * dpi / 72, p.height * dpi / 72, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val c = Canvas(bmp)
                                rects.forEach { c.drawRect(it.left * bmp.width, it.top * bmp.height, it.right * bmp.width, it.bottom * bmp.height, black) }
                                val page = PDPage(PDRectangle(p.width.toFloat(), p.height.toFloat())).also { dest.addPage(it) }
                                PDPageContentStream(dest, page).use { it.drawImage(JPEGFactory.createFromImage(dest, bmp, 0.9f), 0f, 0f, p.width.toFloat(), p.height.toFloat()) }
                                bmp.recycle()
                            }
                        }
                        dest.save(output)
                    }
                }
            }
        }
    }
}
