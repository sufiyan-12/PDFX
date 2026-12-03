package com.utilityapps.pdfx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.utilityapps.pdfx.engine.Ocr
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OcrUprightTest {
    private fun page(): Bitmap = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it); c.drawColor(Color.WHITE)
        val p = Paint().apply { color = Color.BLACK; textSize = 44f; isAntiAlias = true }
        listOf("The quick brown fox jumps over the lazy dog", "Scan the page and read every single line", "Invoice number 4821 is due on the first of May",
            "Please keep this copy for your own records", "Thank you for your business and your patience").forEachIndexed { i, t -> c.drawText(t, 40f, 120f + i * 90f, p) }
    }

    private fun turned(b: Bitmap, deg: Int) = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)

    @Test fun uprightTextNeedsNoRotation() = assertEquals(0, Ocr.uprightRotation(page()))

    // An image turned 90 degrees clockwise is fixed by turning it another 270.
    @Test fun sidewaysTextIsTurnedBack() {
        assertEquals(270, Ocr.uprightRotation(turned(page(), 90)))
        assertEquals(90, Ocr.uprightRotation(turned(page(), 270)))
    }

    @Test fun upsideDownTextIsTurnedBack() = assertEquals(180, Ocr.uprightRotation(turned(page(), 180)))

    @Test fun noTextMeansNoRotation() =
        assertEquals(0, Ocr.uprightRotation(Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(Color.GRAY) }))
}
