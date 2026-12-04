package com.utilityapps.pdfx.engine.edit

import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** G8 image/logo/watermark, G9 shapes, G10 stamps, G11 replace text. Pages are 1-based; originals are never modified. */
object EditEngine {
    enum class Shape { Rect, Ellipse, Line, Arrow }

    private fun edit(input: File, output: File, pages: List<Int>, draw: PDPageContentStream.(PageGeo, com.tom_roush.pdfbox.pdmodel.PDDocument) -> Unit) {
        loadDoc(input).use { doc ->
            require(pages.isNotEmpty()) { "Choose at least one page." }
            for (n in pages) {
                require(n in 1..doc.numberOfPages) { "Page must be between 1 and ${doc.numberOfPages}." }
                val page = doc.getPage(n - 1)
                val g = PageGeo.of(page)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs -> cs.inDisplay(g) { draw(g, doc) } }
            }
            doc.save(output)
        }
    }

    /** Places [image] (PNG alpha is kept) in [rect] on each page of [pages]. Use opacity < 1 for a watermark. */
    fun addImage(input: File, output: File, image: Bitmap, pages: List<Int>, rect: NRect, opacity: Float = 1f) =
        edit(input, output, pages) { g, doc ->
            alpha(opacity)
            val (x, y) = g.disp(rect.left, rect.bottom)
            drawImage(LosslessFactory.createFromImage(doc, image), x, y, (rect.right - rect.left) * g.dw, (rect.bottom - rect.top) * g.dh)
        }

    fun addShape(input: File, output: File, page: Int, shape: Shape, rect: NRect, argb: Int, strokeWidth: Float = 2f) =
        edit(input, output, listOf(page)) { g, _ ->
            strokeColor(argb); setLineWidth(strokeWidth)
            val (l, b) = g.disp(rect.left, rect.bottom)
            val (r, t) = g.disp(rect.right, rect.top)
            when (shape) {
                Shape.Rect -> { addRect(l, b, r - l, t - b); stroke() }
                Shape.Ellipse -> { ellipse(l, b, r - l, t - b); stroke() }
                Shape.Line, Shape.Arrow -> {
                    val (x1, y1) = g.disp(rect.x1, rect.y1)
                    val (x2, y2) = g.disp(rect.x2, rect.y2)
                    moveTo(x1, y1); lineTo(x2, y2); stroke()
                    if (shape == Shape.Arrow) {
                        val a = atan2(y2 - y1, x2 - x1)
                        val len = 6f * strokeWidth.coerceAtLeast(1.5f)
                        for (s in listOf(-1, 1)) { moveTo(x2, y2); lineTo(x2 - len * cos(a + s * 0.45f), y2 - len * sin(a + s * 0.45f)); stroke() }
                    }
                }
            }
        }

    /** Bordered label such as APPROVED, PAID, DRAFT, CONFIDENTIAL, a date or custom text, fitted into [rect]. */
    fun addStamp(input: File, output: File, page: Int, label: String, rect: NRect, argb: Int) {
        require(label.isNotBlank()) { "Type the stamp text." }
        edit(input, output, listOf(page)) { g, _ ->
            val (l, b) = g.disp(rect.left, rect.bottom)
            val (r, t) = g.disp(rect.right, rect.top)
            val w = r - l
            val h = t - b
            val size = min(h * 0.6f, (w * 0.9f) / measureText(label, 1f, true).coerceAtLeast(0.01f)).coerceAtLeast(4f)
            strokeColor(argb); setLineWidth(2f); addRect(l, b, w, h); stroke()
            val tw = measureText(label, size, true)
            fillText(label, l + (w - tw) / 2, b + (h - size * 0.7f) / 2, size, argb, bold = true)
        }
    }

    /** Covers [rect] with a white box and writes [newText] over it. The old text stays in the file underneath (use Redact to remove it). */
    fun replaceText(input: File, output: File, page: Int, rect: NRect, newText: String, argb: Int = 0xFF000000.toInt()) {
        require(newText.isNotBlank()) { "Type the new text." }
        // Read the words under the box before edit() opens the page's content stream (reading it while open fails).
        val hit = loadDoc(input).use { d -> if (page in 1..d.numberOfPages) glyphsIn(d, page, rect, PageGeo.of(d.getPage(page - 1))) else emptyList() }
        edit(input, output, listOf(page)) { g, _ ->
            if (hit.isNotEmpty()) {
                // Match the words under the box: cover exactly their glyphs and write at their baseline and size, so the edit blends in.
                val em = hit.maxOf { maxOf(it.fontSizeInPt, it.heightDir) }
                val base = g.dh - hit.maxOf { it.yDirAdj }
                val l = hit.minOf { it.xDirAdj }; val r = hit.maxOf { it.xDirAdj + it.widthDirAdj }
                fillColor(0xFFFFFFFF.toInt()); addRect(l - em * 0.05f, base - em * 0.3f, r - l + em * 0.1f, em * 1.3f); fill()
                fillText(newText, l, base, em, argb)
                return@edit
            }
            val (l, b) = g.disp(rect.left, rect.bottom)
            val (r, t) = g.disp(rect.right, rect.top)
            fillColor(0xFFFFFFFF.toInt()); addRect(l, b, r - l, t - b); fill()
            val h = t - b
            val size = min(h * 0.8f, (r - l) / measureText(newText, 1f).coerceAtLeast(0.01f)).coerceAtLeast(4f)
            fillText(newText, l + 1f, b + (h - size * 0.7f) / 2, size, argb)
        }
    }

    /** Glyphs on [page] whose centre lies inside [rect] (no text layer, e.g. a scan: empty). */
    private fun glyphsIn(doc: com.tom_roush.pdfbox.pdmodel.PDDocument, page: Int, rect: NRect, g: PageGeo): List<com.tom_roush.pdfbox.text.TextPosition> {
        val out = mutableListOf<com.tom_roush.pdfbox.text.TextPosition>()
        object : com.tom_roush.pdfbox.text.PDFTextStripper() {
            override fun writeString(text: String, ps: MutableList<com.tom_roush.pdfbox.text.TextPosition>) {
                val inBox = ps.map { p ->
                    val cx = (p.xDirAdj + p.widthDirAdj / 2) / g.dw; val cy = (p.yDirAdj - p.heightDir / 2) / g.dh
                    p.unicode.isNotBlank() && cx in rect.left..rect.right && cy in rect.top..rect.bottom
                }.toMutableList()
                // A finger box rarely starts on a word boundary: grow each hit to its whole word.
                for (i in ps.indices) if (inBox[i]) {
                    var j = i - 1; while (j >= 0 && ps[j].unicode.isNotBlank() && !inBox[j]) { inBox[j] = true; j-- }
                    j = i + 1; while (j < ps.size && ps[j].unicode.isNotBlank() && !inBox[j]) { inBox[j] = true; j++ }
                }
                ps.filterIndexedTo(out) { i, _ -> inBox[i] }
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
