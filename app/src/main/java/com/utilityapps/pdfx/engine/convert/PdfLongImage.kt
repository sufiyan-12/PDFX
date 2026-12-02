package com.utilityapps.pdfx.engine.convert

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File

object PdfLongImage {
    /** Groups consecutive page heights so each group's sum <= [cap]; a page taller than the cap gets its own group. Returns page-index lists. */
    fun split(heights: List<Int>, cap: Int): List<List<Int>> {
        val out = ArrayList<MutableList<Int>>()
        var sum = 0
        heights.forEachIndexed { i, h ->
            if (out.isEmpty() || sum + h > cap) { out.add(mutableListOf()); sum = 0 }
            out.last() += i
            sum += h
        }
        return out
    }

    /** F5: stitches all pages vertically at [width] px; splits into several files when taller than [capPx]. Files: <base>_long_1.png ... */
    fun render(input: File, outDir: File, base: String, width: Int = 1080, capPx: Int = 16000, png: Boolean = true): List<File> {
        outDir.mkdirs()
        ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                require(r.pageCount > 0) { "This PDF has no pages." }
                val heights = (0 until r.pageCount).map { i -> r.openPage(i).use { (it.height.toLong() * width / it.width).toInt().coerceAtLeast(1) } }
                return split(heights, capPx).mapIndexed { n, group ->
                    val sheet = Bitmap.createBitmap(width, group.sumOf { heights[it] }, Bitmap.Config.ARGB_8888)
                    try {
                        val c = Canvas(sheet).apply { drawColor(-1) }
                        var y = 0
                        for (i in group) {
                            val pg = Bitmap.createBitmap(width, heights[i], Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
                            try {
                                r.openPage(i).use { it.render(pg, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                                c.drawBitmap(pg, 0f, y.toFloat(), null)
                            } finally { pg.recycle() }
                            y += heights[i]
                        }
                        File(outDir, "${base}_long_${n + 1}.${if (png) "png" else "jpg"}").also { ImageTools.save(sheet, it, if (png) ImgFormat.PNG else ImgFormat.JPG, 90) }
                    } finally { sheet.recycle() }
                }
            }
        }
    }
}
