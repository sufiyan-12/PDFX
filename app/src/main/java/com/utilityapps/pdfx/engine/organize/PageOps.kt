package com.utilityapps.pdfx.engine.organize

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.min

internal fun openPdf(f: File, password: String = ""): PDDocument =
    PDDocument.load(f, password, MemoryUsageSetting.setupTempFileOnly())

private fun newDoc() = PDDocument(MemoryUsageSetting.setupTempFileOnly())

/** Inserts all pages of [other] (or one blank page when null) before 0-based [at]; at == page count appends. Images: convert to a PDF first. */
fun insertPages(input: File, other: File?, at: Int, output: File) {
    openPdf(input).use { src ->
        require(at in 0..src.numberOfPages) { "Position must be between 1 and ${src.numberOfPages + 1}." }
        other?.let { openPdf(it) }.use { add ->
            newDoc().use { d ->
                for (i in 0 until at) d.importPage(src.getPage(i))
                if (add == null) {
                    val ref = if (src.numberOfPages == 0) null else src.getPage(maxOf(at - 1, 0)).mediaBox
                    d.addPage(PDPage(ref?.let { PDRectangle(it.width, it.height) } ?: PDRectangle.A4))
                } else for (p in add.pages) d.importPage(p)
                for (i in at until src.numberOfPages) d.importPage(src.getPage(i))
                d.save(output)
            }
        }
    }
}

/** Puts [copies] extra copies right after 0-based [page]. */
fun duplicatePage(input: File, output: File, page: Int, copies: Int = 1) {
    openPdf(input).use { src ->
        require(page in 0 until src.numberOfPages) { "Page must be between 1 and ${src.numberOfPages}." }
        require(copies in 1..50) { "Copies must be between 1 and 50." }
        newDoc().use { d ->
            for (i in 0 until src.numberOfPages) {
                d.importPage(src.getPage(i))
                if (i == page) repeat(copies) { d.importPage(src.getPage(i)) }
            }
            d.save(output)
        }
    }
}

data class Grid(val cols: Int, val rows: Int, val landscape: Boolean)

fun gridFor(perSheet: Int): Grid = when (perSheet) {
    2 -> Grid(2, 1, true)
    4 -> Grid(2, 2, false)
    6 -> Grid(3, 2, true)
    9 -> Grid(3, 3, false)
    else -> throw IllegalArgumentException("Choose 2, 4, 6 or 9 pages per sheet.")
}

/** Where a w x h page goes in cell [index] (row-major from top-left): (x, y, scale), PDF origin bottom-left. */
fun cellPlacement(g: Grid, index: Int, sheetW: Float, sheetH: Float, margin: Float, w: Float, h: Float): Triple<Float, Float, Float> {
    val cw = (sheetW - 2 * margin) / g.cols
    val ch = (sheetH - 2 * margin) / g.rows
    val s = min(cw / w, ch / h)
    val x = margin + (index % g.cols) * cw + (cw - w * s) / 2
    val y = sheetH - margin - (index / g.cols + 1) * ch + (ch - h * s) / 2
    return Triple(x, y, s)
}

/** Several pages per A4 sheet. shortcut: the source page's /Rotate is ignored (same as PdfEngine.resizePages). */
fun nUp(input: File, output: File, perSheet: Int) {
    val g = gridFor(perSheet)
    val sheet = if (g.landscape) PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width) else PDRectangle.A4
    openPdf(input).use { src ->
        newDoc().use { d ->
            val layer = LayerUtility(d)
            for (start in 0 until src.numberOfPages step perSheet) {
                val page = PDPage(sheet).also { d.addPage(it) }
                PDPageContentStream(d, page).use { cs ->
                    for (k in 0 until min(perSheet, src.numberOfPages - start)) {
                        val b = src.getPage(start + k).mediaBox
                        val (x, y, s) = cellPlacement(g, k, sheet.width, sheet.height, 18f, b.width, b.height)
                        cs.saveGraphicsState()
                        cs.transform(Matrix(s, 0f, 0f, s, x - b.lowerLeftX * s, y - b.lowerLeftY * s))
                        cs.drawForm(layer.importPageAsForm(src, start + k))
                        cs.restoreGraphicsState()
                    }
                }
            }
            d.save(output)
        }
    }
}
