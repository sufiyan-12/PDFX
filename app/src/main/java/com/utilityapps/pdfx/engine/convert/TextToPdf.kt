package com.utilityapps.pdfx.engine.convert

import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

data class TextPdfOptions(val pageWidthPt: Int = 595, val pageHeightPt: Int = 842, val marginPt: Int = 40, val fontSizePt: Float = 12f)

object TextToPdf {
    /** Splits lines into pages. [bottoms] = cumulative bottom of each line; returns line index ranges per page. Always >= 1 page. */
    fun paginate(bottoms: IntArray, pageH: Int): List<IntRange> {
        if (bottoms.isEmpty()) return listOf(IntRange.EMPTY)
        val pages = ArrayList<IntRange>()
        var start = 0
        while (start < bottoms.size) {
            val top = if (start == 0) 0 else bottoms[start - 1]
            var end = start
            while (end + 1 < bottoms.size && bottoms[end + 1] - top <= pageH) end++ // first line always fits (taller lines get their own page)
            pages += start..end
            start = end + 1
        }
        return pages
    }

    /** UTF-8 .txt -> PDF. StaticLayout shapes Devanagari correctly (PdfBox cannot). */
    fun convert(input: File, output: File, o: TextPdfOptions = TextPdfOptions()) {
        val text = input.readText(Charsets.UTF_8).removePrefix("﻿").replace("\r\n", "\n")
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = o.fontSizePt }
        val w = o.pageWidthPt - 2 * o.marginPt
        val h = o.pageHeightPt - 2 * o.marginPt
        require(w > 50 && h > 50) { "Margins are too large for this page." }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, w).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        val pages = paginate(IntArray(layout.lineCount) { layout.getLineBottom(it) }, h)
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { i, r ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(o.pageWidthPt, o.pageHeightPt, i + 1).create())
                if (!r.isEmpty()) {
                    val c = page.canvas
                    val top = layout.getLineTop(r.first)
                    c.translate(o.marginPt.toFloat(), o.marginPt.toFloat() - top)
                    c.clipRect(0f, top.toFloat(), w.toFloat(), (top + h).toFloat())
                    layout.draw(c)
                }
                pdf.finishPage(page)
            }
            output.outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
    }
}
