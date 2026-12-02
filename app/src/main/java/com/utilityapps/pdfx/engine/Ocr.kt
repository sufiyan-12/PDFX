package com.utilityapps.pdfx.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.io.File

/** On-device ML Kit OCR. Blocking: call on Dispatchers.IO. */
object Ocr {
    // The Devanagari model also reads Latin, so one bundled model covers English + Hindi.
    private val recognizer by lazy { TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()) }

    fun recognize(bmp: Bitmap): Text = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)))

    /** Text of an image, or of every page of a PDF (pages separated by a blank line). */
    fun extractText(file: File): String {
        if (!isPdf(file)) return PdfEngine.loadImage(file, MAX_SIDE).let { bmp -> recognize(bmp).text.also { bmp.recycle() } }
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                return (0 until r.pageCount).joinToString("\n\n") { i ->
                    val bmp = r.openPage(i).use { p ->
                        val scale = MAX_SIDE.toFloat() / maxOf(p.width, p.height)
                        Bitmap.createBitmap((p.width * scale).toInt(), (p.height * scale).toInt(), Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.WHITE)
                            p.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        }
                    }
                    recognize(bmp).text.also { bmp.recycle() }
                }
            }
        }
    }

    /** [extractText] then hands the result to the library's search index (K3). Call on Dispatchers.IO. */
    suspend fun extractAndIndex(file: File): String = extractText(file).also { com.utilityapps.pdfx.engine.ml.ScanIndex.indexer.index(file.path, it) }

    private fun isPdf(file: File) = file.inputStream().use { s -> ByteArray(4).also { s.read(it) }.decodeToString() == "%PDF" }

    private const val MAX_SIDE = 2000
}
