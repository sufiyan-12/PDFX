package com.utilityapps.pdfx.engine.edit

import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.File
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** G8 image/logo/watermark, G9 shapes, G10 stamps, G11 replace text (all occurrences). Pages are 1-based; originals are never modified. */
object EditEngine {
    enum class Shape { Rect, Ellipse, Line, Arrow }

    private fun edit(input: File, output: File, pages: List<Int>, draw: PDPageContentStream.(PageGeo, com.tom_roush.pdfbox.pdmodel.PDDocument, Int) -> Unit) {
        loadDoc(input).use { doc ->
            require(pages.isNotEmpty()) { "Choose at least one page." }
            for (n in pages) {
                require(n in 1..doc.numberOfPages) { "Page must be between 1 and ${doc.numberOfPages}." }
                val page = doc.getPage(n - 1)
                val g = PageGeo.of(page)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs -> cs.inDisplay(g) { draw(g, doc, n) } }
            }
            doc.save(output)
        }
    }

    /**
     * Moves the origin to the centre of [rect] and turns by [angle] degrees (clockwise on screen), then calls [block] with the box
     * width and height in points; the box spans -w/2..w/2, -h/2..h/2.
     */
    private fun PDPageContentStream.inBox(g: PageGeo, rect: NRect, angle: Float, block: PDPageContentStream.(Float, Float) -> Unit) {
        val (cx, cy) = g.disp((rect.left + rect.right) / 2, (rect.top + rect.bottom) / 2)
        saveGraphicsState()
        transform(com.tom_roush.pdfbox.util.Matrix.getRotateInstance(Math.toRadians(-angle.toDouble()), cx, cy)) // screen is Y-down, PDF Y-up
        block((rect.right - rect.left) * g.dw, (rect.bottom - rect.top) * g.dh)
        restoreGraphicsState()
    }

    /** Places [image] (PNG alpha is kept) in [rect] on each page of [pages]. Use opacity < 1 for a watermark. */
    fun addImage(input: File, output: File, image: Bitmap, pages: List<Int>, rect: NRect, opacity: Float = 1f, angle: Float = 0f) =
        edit(input, output, pages) { g, doc, _ ->
            alpha(opacity)
            inBox(g, rect, angle) { w, h -> drawImage(LosslessFactory.createFromImage(doc, image), -w / 2, -h / 2, w, h) }
        }

    /** Line and Arrow run left-to-right across the middle of the (rotated) box. */
    fun addShape(input: File, output: File, page: Int, shape: Shape, rect: NRect, argb: Int, strokeWidth: Float = 2f, angle: Float = 0f) =
        edit(input, output, listOf(page)) { g, _, _ ->
            strokeColor(argb); setLineWidth(strokeWidth)
            inBox(g, rect, angle) { w, h ->
                when (shape) {
                    Shape.Rect -> { addRect(-w / 2, -h / 2, w, h); stroke() }
                    Shape.Ellipse -> { ellipse(-w / 2, -h / 2, w, h); stroke() }
                    Shape.Line, Shape.Arrow -> {
                        moveTo(-w / 2, 0f); lineTo(w / 2, 0f); stroke()
                        if (shape == Shape.Arrow) {
                            val len = 6f * strokeWidth.coerceAtLeast(1.5f)
                            for (s in listOf(-1, 1)) { moveTo(w / 2, 0f); lineTo(w / 2 - len * cos(s * 0.45f), -len * sin(s * 0.45f)); stroke() }
                        }
                    }
                }
            }
        }

    /** Bordered label such as APPROVED, PAID, DRAFT, CONFIDENTIAL, a date or custom text, fitted into [rect]. */
    fun addStamp(input: File, output: File, page: Int, label: String, rect: NRect, argb: Int, angle: Float = 0f) {
        require(label.isNotBlank()) { "Type the stamp text." }
        edit(input, output, listOf(page)) { g, _, _ ->
            inBox(g, rect, angle) { w, h ->
                val size = min(h * 0.6f, (w * 0.9f) / measureText(label, 1f, true).coerceAtLeast(0.01f)).coerceAtLeast(4f)
                strokeColor(argb); setLineWidth(2f); addRect(-w / 2, -h / 2, w, h); stroke()
                val tw = measureText(label, size, true)
                fillText(label, -tw / 2, -size * 0.35f, size, argb, bold = true)
            }
        }
    }

    /**
     * Replaces every occurrence of [find] on every page: a white box covers the old glyphs and [replace] is drawn at their
     * baseline and size. Returns how many were replaced; the old text stays in the file underneath (use Redact to remove it).
     * shortcut: a match must sit on one text line, and a longer replacement can run past the old word's box.
     */
    fun replaceAll(input: File, output: File, find: String, replace: String, ignoreCase: Boolean = true): Int {
        require(find.isNotBlank()) { com.utilityapps.pdfx.engine.PdfEngine.str(com.utilityapps.pdfx.R.string.v2_err_find_empty) }
        val hits = loadDoc(input).use { d -> (1..d.numberOfPages).associateWith { matches(d, it, find, ignoreCase) }.filterValues { it.isNotEmpty() } }
        require(hits.isNotEmpty()) { com.utilityapps.pdfx.engine.PdfEngine.str(com.utilityapps.pdfx.R.string.v2_err_not_found, find) }
        edit(input, output, hits.keys.toList()) { g, _, n ->
            for (hit in hits.getValue(n)) {
                val em = hit.maxOf { maxOf(it.fontSizeInPt, it.heightDir) }
                val base = g.dh - hit.maxOf { it.yDirAdj }
                val l = hit.minOf { it.xDirAdj }; val r = hit.maxOf { it.xDirAdj + it.widthDirAdj }
                fillColor(0xFFFFFFFF.toInt()); addRect(l - em * 0.05f, base - em * 0.3f, r - l + em * 0.1f, em * 1.3f); fill()
                if (replace.isNotEmpty()) {
                    // Real text in Helvetica keeps the file small and searchable; outlines are only for scripts it can't encode.
                    val latin = runCatching { com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA.encode(replace) }.isSuccess
                    if (latin) { fillColor(0xFF000000.toInt()); beginText(); setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, em); newLineAtOffset(l, base); showText(replace); endText() }
                    else fillText(replace, l, base, em, 0xFF000000.toInt())
                }
            }
        }
        return hits.values.sumOf { it.size }
    }

    /** Glyph runs on [page] spelling [find]. */
    private fun matches(doc: com.tom_roush.pdfbox.pdmodel.PDDocument, page: Int, find: String, ignoreCase: Boolean): List<List<com.tom_roush.pdfbox.text.TextPosition>> {
        val out = mutableListOf<List<com.tom_roush.pdfbox.text.TextPosition>>()
        object : com.tom_roush.pdfbox.text.PDFTextStripper() {
            override fun writeString(text: String, ps: MutableList<com.tom_roush.pdfbox.text.TextPosition>) {
                // One char of the joined text may come from a ligature glyph: remember which glyph each char belongs to.
                val sb = StringBuilder(); val owner = ArrayList<Int>()
                ps.forEachIndexed { i, p -> p.unicode.forEach { c -> sb.append(c); owner += i } }
                val joined = sb.toString()
                var at = joined.indexOf(find, 0, ignoreCase)
                while (at >= 0) {
                    out += ps.subList(owner[at], owner[at + find.length - 1] + 1).toList()
                    at = joined.indexOf(find, at + find.length, ignoreCase)
                }
            }
        }.apply { startPage = page; endPage = page }.getText(doc)
        return out
    }

    private fun PDPageContentStream.ellipse(x: Float, y: Float, w: Float, h: Float) {
        val k = 0.5523f
        val rx = w / 2
        val ry = h / 2
        val cx = x + rx
        val cy = y + ry
        moveTo(cx + rx, cy)
        curveTo(cx + rx, cy + k * ry, cx + k * rx, cy + ry, cx, cy + ry)
        curveTo(cx - k * rx, cy + ry, cx - rx, cy + k * ry, cx - rx, cy)
        curveTo(cx - rx, cy - k * ry, cx - k * rx, cy - ry, cx, cy - ry)
        curveTo(cx + k * rx, cy - ry, cx + rx, cy - k * ry, cx + rx, cy)
        closePath()
    }
}
