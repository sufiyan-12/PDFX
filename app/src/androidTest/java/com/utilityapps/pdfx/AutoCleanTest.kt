package com.utilityapps.pdfx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.utilityapps.pdfx.engine.ml.autoClean
import com.utilityapps.pdfx.engine.ml.rawOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AutoCleanTest {
    private fun photo(name: String, page: Boolean): File {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "autoclean").apply { mkdirs() }
        val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.rgb(40, 40, 40))
        if (page) c.drawPath(Path().apply { moveTo(120f, 100f); lineTo(520f, 140f); lineTo(500f, 700f); lineTo(100f, 660f); close() }, Paint().apply { color = Color.rgb(230, 230, 230) })
        return File(dir, name).also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) } }
    }

    @Test fun undetectedPhotoIsLeftAsShot() {
        val f = photo("blank_${System.nanoTime()}.jpg", page = false)
        val before = f.readBytes()
        autoClean(f)
        assertArrayEquals(before, f.readBytes())
        assertFalse(rawOf(f).exists())
    }

    @Test fun cleanedPageKeepsItsOriginal() {
        val f = photo("page_${System.nanoTime()}.jpg", page = true)
        val before = f.readBytes()
        autoClean(f)
        assertTrue(rawOf(f).exists())
        assertArrayEquals(before, rawOf(f).readBytes())
        assertFalse(before.contentEquals(f.readBytes()))
    }

    @Test fun rawOfMapsEditedCopiesBackToTheOriginal() =
        assertEquals("photo_1_raw.jpg", rawOf(File("/x/photo_1_e99.jpg")).name)
}
