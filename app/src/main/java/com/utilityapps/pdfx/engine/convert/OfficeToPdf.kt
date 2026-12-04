package com.utilityapps.pdfx.engine.convert

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Xml
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.PdfEngine
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * On-device .docx / .xlsx / .pptx -> PDF with no library: reads the OOXML zip and re-lays out the TEXT.
 * Fidelity is basic by design: paragraphs, headings (bold), simple tables, sheet cells, slide text.
 * NOT kept: images, charts, fonts, colours, page layout, formulas (cached values only), dates (raw serials), merged cells.
 * shortcut: legacy binary .doc/.xls/.ppt are rejected, not parsed; upgrade = Apache POI (adds several MB, heavy on Android).
 */
object OfficeToPdf {
    sealed interface Block
    class Para(val text: String, val size: Float = 11f, val bold: Boolean = false) : Block
    class Table(val rows: List<List<String>>) : Block
    data object Break : Block

    fun convert(input: File, output: File) {
        val ext = input.extension.lowercase()
        require(ext in setOf("docx", "xlsx", "pptx", "doc", "xls", "ppt")) { PdfEngine.str(R.string.cv_err_office) }
        val head = input.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
        // D0 CF 11 E0 = OLE2 container = legacy binary Office.
        require(!(ext.length == 3 || head.contentEquals(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())))) { PdfEngine.str(R.string.cv_err_legacy) }
        val blocks = try {
            ZipFile(input).use { z ->
                when (ext) { "docx" -> docx(z); "xlsx" -> xlsx(z); else -> pptx(z) }
            }
        } catch (e: ZipException) { throw IllegalArgumentException(PdfEngine.str(R.string.cv_err_office)) }
        write(blocks, output, landscape = ext != "docx")
    }

    // ---- parsing -------------------------------------------------------------------------------------------------

    private fun parser(z: ZipFile, name: String): XmlPullParser? = z.getEntry(name)?.let { e ->
        Xml.newPullParser().apply { setInput(z.getInputStream(e), null) }
    }

    private fun XmlPullParser.local() = name.substringAfter(':')
    private fun XmlPullParser.attr(n: String) = getAttributeValue(null, n) ?: getAttributeValue(null, "w:$n")

    private inline fun XmlPullParser.each(on: (start: Boolean) -> Unit) {
        var ev = eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) on(true) else if (ev == XmlPullParser.END_TAG) on(false)
            ev = next()
        }
    }

    fun docx(z: ZipFile): List<Block> {
        val out = ArrayList<Block>()
        val x = parser(z, "word/document.xml") ?: throw IllegalArgumentException(PdfEngine.str(R.string.cv_err_office))
        var depth = 0
        var rows = ArrayList<List<String>>(); var row = ArrayList<String>()
        val cell = StringBuilder(); val p = StringBuilder()
        var head = false; var pageBreak = false
        x.each { start ->
            if (start) when (x.local()) {
                "p" -> { p.setLength(0); head = false; pageBreak = false }
                "pStyle" -> head = x.attr("val")?.let { it.startsWith("Heading") || it == "Title" } == true
                "t" -> p.append(x.nextText())
                "tab" -> p.append('\t')
                "br" -> if (x.attr("type") == "page") pageBreak = true else p.append('\n')
                "tbl" -> if (++depth == 1) rows = ArrayList()
                "tr" -> if (depth == 1) row = ArrayList()
                "tc" -> if (depth == 1) cell.setLength(0)
            } else when (x.local()) {
                "p" -> if (depth > 0) { if (cell.isNotEmpty()) cell.append('\n'); cell.append(p) } else {
                    out += Para(p.toString(), if (head) 16f else 11f, head)
                    if (pageBreak) out += Break
                }
                "tc" -> if (depth == 1) row.add(cell.toString())
                "tr" -> if (depth == 1) rows.add(row)
                "tbl" -> if (--depth == 0 && rows.isNotEmpty()) out += Table(rows)
            }
        }
        return out
    }

    private fun colIndex(ref: String): Int = ref.takeWhile { it.isLetter() }.fold(0) { a, c -> a * 26 + (c.uppercaseChar() - 'A' + 1) } - 1

    private const val MAX_ROWS = 20000 // shortcut: huge sheets are truncated to keep memory bounded.
    private const val COLS_PER_TABLE = 10 // wider sheets are split into stacked column groups so text stays readable.

    fun xlsx(z: ZipFile): List<Block> {
        val shared = ArrayList<String>()
        parser(z, "xl/sharedStrings.xml")?.let { x ->
            val sb = StringBuilder(); var phonetic = false
            x.each { start ->
                when (x.local()) {
                    "si" -> if (start) sb.setLength(0) else shared += sb.toString()
                    "rPh" -> phonetic = start
                    "t" -> if (start && !phonetic) sb.append(x.nextText())
                }
            }
        }
        val names = ArrayList<String>()
        parser(z, "xl/workbook.xml")?.let { x -> x.each { start -> if (start && x.local() == "sheet") names += x.attr("name") ?: "" } }
        // shortcut: assumes sheetN.xml numbering follows tab order (true for files Excel writes).
        val sheets = z.entries().asSequence().map { it.name }.filter { Regex("xl/worksheets/sheet\\d+\\.xml").matches(it) }
            .sortedBy { it.filter(Char::isDigit).toInt() }.toList()
        val out = ArrayList<Block>()
        sheets.forEachIndexed { si, path ->
            val x = parser(z, path) ?: return@forEachIndexed
            val rows = ArrayList<List<String>>()
            var row = ArrayList<String>(); var col = 0; var type = ""; var v = ""; val inl = StringBuilder()
            x.each { start ->
                if (start) when (x.local()) {
                    "row" -> row = ArrayList()
                    "c" -> { col = colIndex(x.getAttributeValue(null, "r") ?: ""); type = x.getAttributeValue(null, "t") ?: ""; v = ""; inl.setLength(0) }
                    "v" -> v = x.nextText()
                    "t" -> inl.append(x.nextText())
                } else when (x.local()) {
                    "c" -> if (col >= 0) {
                        while (row.size <= col) row.add("")
                        row[col] = when (type) { "s" -> shared.getOrElse(v.toIntOrNull() ?: -1) { "" }; "inlineStr" -> inl.toString(); else -> v }
                    }
                    "row" -> if (rows.size < MAX_ROWS) rows.add(row)
                }
            }
            val width = rows.maxOfOrNull { r -> r.indexOfLast { it.isNotEmpty() } + 1 } ?: 0
            if (width == 0) return@forEachIndexed
            if (out.isNotEmpty()) out += Break
            out += Para(names.getOrElse(si) { "Sheet ${si + 1}" }, 14f, true)
            for (c0 in 0 until width step COLS_PER_TABLE) {
                out += Table(rows.map { r -> List(minOf(COLS_PER_TABLE, width - c0)) { r.getOrElse(c0 + it) { "" } } })
            }
        }
        return out
    }

    fun pptx(z: ZipFile): List<Block> {
        val slides = z.entries().asSequence().map { it.name }.filter { Regex("ppt/slides/slide\\d+\\.xml").matches(it) }
            .sortedBy { it.filter(Char::isDigit).toInt() }.toList()
        val out = ArrayList<Block>()
        slides.forEachIndexed { i, path ->
            val x = parser(z, path) ?: return@forEachIndexed
            if (i > 0) out += Break
            val p = StringBuilder(); var first = true
            x.each { start ->
                if (start) when (x.local()) { "p" -> p.setLength(0); "t" -> p.append(x.nextText()); "br" -> p.append('\n') }
                else if (x.local() == "p" && p.isNotBlank()) { out += Para(p.toString(), if (first) 20f else 12f, first); first = false } // first text = title (heuristic)
            }
        }
        return out
    }

    // ---- layout --------------------------------------------------------------------------------------------------

    // shortcut: a table row taller than one page is clipped, not split; fine for typical documents.
    fun write(blocks: List<Block>, out: File, landscape: Boolean = false) {
        val pw = if (landscape) 842 else 595
        val ph = if (landscape) 595 else 842
        val m = 40
        val w = pw - 2 * m; val h = ph - 2 * m
        val pdf = PdfDocument()
        var n = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pw, ph, n).create())
        var y = 0
        fun newPage() { pdf.finishPage(page); page = pdf.startPage(PdfDocument.PageInfo.Builder(pw, ph, ++n).create()); y = 0 }
        fun paint(size: Float, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = size; if (bold) typeface = Typeface.DEFAULT_BOLD }
        fun layout(t: String, p: TextPaint, width: Int) = StaticLayout.Builder.obtain(t, 0, t.length, p, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        try {
            for (b in blocks) when (b) {
                Break -> if (y > 0) newPage()
                is Para -> {
                    val l = layout(b.text, paint(b.size, b.bold), w)
                    for (i in 0 until l.lineCount) {
                        val t = l.getLineTop(i); val bt = l.getLineBottom(i)
                        if (y > 0 && y + bt - t > h) newPage()
                        page.canvas.apply { save(); translate(m.toFloat(), (m + y - t).toFloat()); clipRect(0, t, w, bt); l.draw(this); restore() }
                        y += bt - t
                    }
                    y += 4
                }
                is Table -> {
                    val cols = b.rows.maxOf { it.size }.coerceAtLeast(1)
                    val cw = w / cols
                    val tp = paint(10f, false)
                    val line = Paint().apply { style = Paint.Style.STROKE; color = Color.GRAY; strokeWidth = 0.5f }
                    for (r in b.rows) {
                        val ls = r.map { layout(it, tp, (cw - 6).coerceAtLeast(10)) }
                        val rh = (ls.maxOfOrNull { it.height } ?: 0) + 6
                        if (y > 0 && y + rh > h) newPage()
                        val c = page.canvas
                        ls.forEachIndexed { ci, l ->
                            c.save(); c.translate((m + ci * cw + 3).toFloat(), (m + y + 3).toFloat()); c.clipRect(0, 0, cw - 6, rh - 6); l.draw(c); c.restore()
                        }
                        for (ci in 0 until cols) c.drawRect((m + ci * cw).toFloat(), (m + y).toFloat(), (m + (ci + 1) * cw).toFloat(), (m + y + rh).toFloat(), line)
                        y += rh
                    }
                    y += 6
                }
            }
            pdf.finishPage(page)
            out.outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
    }
}
