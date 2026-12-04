package com.utilityapps.pdfx.engine.convert

import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * On-device PDF -> .docx / .xlsx / .pptx using minimal hand-written OOXML (no library; pdfbox is already a dependency).
 * Fidelity is basic by design:
 *  - Word: extracted TEXT only, one paragraph per visual line, page breaks kept. No images, fonts, columns or real table structure.
 *  - Excel: one sheet per page; a line is split into cells where there is a wide horizontal gap. A heuristic, so only
 *    table-like pages come out tidy; prose lands in odd cells.
 *  - PowerPoint: one slide per page holding the page IMAGE (looks right, is not editable). Real text reflow is out of scope.
 * Scanned PDFs have no text layer, so Word/Excel come out empty (run OCR first).
 */
object PdfToOffice {
    class Word(val text: String, val x: Float, val end: Float, val size: Float)

    /** Text of one page as lines of words, in reading order. */
    fun lines(doc: PDDocument, page: Int): List<List<Word>> {
        val lines = ArrayList<MutableList<Word>>()
        var lineY = Float.NaN
        val s = object : PDFTextStripper() {
            override fun writeString(text: String, tp: MutableList<TextPosition>) {
                if (tp.isEmpty() || text.isBlank()) return
                val f = tp.first(); val l = tp.last()
                if (lineY.isNaN() || Math.abs(f.yDirAdj - lineY) > f.fontSizeInPt / 2) { lines.add(ArrayList()); lineY = f.yDirAdj }
                lines.last().add(Word(text, f.xDirAdj, l.xDirAdj + l.widthDirAdj, f.fontSizeInPt))
            }
        }
        s.sortByPosition = true; s.startPage = page; s.endPage = page
        s.getText(doc)
        return lines
    }

    private fun esc(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;")
            c >= ' ' || c == '\t' -> append(c) // other control chars are illegal in XML
        }
    }

    private fun zip(out: File, build: ZipOutputStream.(put: (String, String) -> Unit) -> Unit) = ZipOutputStream(out.outputStream().buffered()).use { z ->
        z.build { name, body -> z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray()); z.closeEntry() }
    }

    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val CT = "http://schemas.openxmlformats.org/package/2006/content-types"
    private fun rels(vararg r: Triple<String, String, String>) =
        XML + "<Relationships xmlns=\"$PKG_REL\">" + r.joinToString("") { "<Relationship Id=\"${it.first}\" Type=\"$REL/${it.second}\" Target=\"${it.third}\"/>" } + "</Relationships>"

    private fun <T> withDoc(input: File, f: (PDDocument) -> T): T = PDDocument.load(input).use(f)

    fun toDocx(input: File, output: File) = withDoc(input) { doc ->
        val body = StringBuilder()
        for (p in 1..doc.numberOfPages) {
            if (p > 1) body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            for (l in lines(doc, p)) body.append("<w:p><w:r><w:t xml:space=\"preserve\">${esc(l.joinToString(" ") { it.text })}</w:t></w:r></w:p>")
        }
        zip(output) { put ->
            put("[Content_Types].xml", "$XML<Types xmlns=\"$CT\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>")
            put("_rels/.rels", rels(Triple("rId1", "officeDocument", "word/document.xml")))
            put("word/document.xml", "$XML<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>$body<w:sectPr/></w:body></w:document>")
        }
    }

    private val NUM = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?")

    /** Splits a line into cells at gaps wider than ~1.5 characters. */
    fun cells(line: List<Word>): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder(); var prev: Word? = null
        for (w in line) {
            if (prev != null && w.x - prev.end > prev.size * 1.5f) { out += cur.toString(); cur.setLength(0) }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(w.text); prev = w
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    fun toXlsx(input: File, output: File) = withDoc(input) { doc ->
        val n = doc.numberOfPages
        zip(output) { put ->
            put("[Content_Types].xml", "$XML<Types xmlns=\"$CT\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                (1..n).joinToString("") { "<Override PartName=\"/xl/worksheets/sheet$it.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } + "</Types>")
            put("_rels/.rels", rels(Triple("rId1", "officeDocument", "xl/workbook.xml")))
            put("xl/workbook.xml", "$XML<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"$REL\"><sheets>" +
                (1..n).joinToString("") { "<sheet name=\"Page $it\" sheetId=\"$it\" r:id=\"rId$it\"/>" } + "</sheets></workbook>")
            put("xl/_rels/workbook.xml.rels", rels(*Array(n) { Triple("rId${it + 1}", "worksheet", "worksheets/sheet${it + 1}.xml") }))
            for (p in 1..n) {
                val rows = StringBuilder()
                lines(doc, p).forEachIndexed { r, l ->
                    rows.append("<row r=\"${r + 1}\">")
                    cells(l).forEachIndexed { c, t ->
                        val ref = "${('A' + c % 26)}${r + 1}".let { if (c >= 26) "${('A' + c / 26 - 1)}$it" else it } // shortcut: up to 702 columns, far beyond any PDF line
                        rows.append(if (NUM.matches(t)) "<c r=\"$ref\"><v>$t</v></c>" else "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(t)}</t></is></c>")
                    }
                    rows.append("</row>")
                }
                put("xl/worksheets/sheet$p.xml", "$XML<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>$rows</sheetData></worksheet>")
            }
        }
    }

    private const val A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val TREE = "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>"
    private fun theme(): String {
        fun fills() = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>".repeat(3)
        val clr = listOf("dk1" to "000000", "lt1" to "FFFFFF", "dk2" to "1F2937", "lt2" to "F3F4F6", "accent1" to "2563EB", "accent2" to "DC2626", "accent3" to "16A34A",
            "accent4" to "CA8A04", "accent5" to "9333EA", "accent6" to "0891B2", "hlink" to "2563EB", "folHlink" to "7C3AED")
        val font = "<a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/>"
        return "$XML<a:theme xmlns:a=\"$A\" name=\"PDFX\"><a:themeElements><a:clrScheme name=\"c\">" + clr.joinToString("") { "<a:${it.first}><a:srgbClr val=\"${it.second}\"/></a:${it.first}>" } +
            "</a:clrScheme><a:fontScheme name=\"f\"><a:majorFont>$font</a:majorFont><a:minorFont>$font</a:minorFont></a:fontScheme><a:fmtScheme name=\"x\"><a:fillStyleLst>${fills()}</a:fillStyleLst>" +
            "<a:lnStyleLst>${"<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>".repeat(3)}</a:lnStyleLst>" +
            "<a:effectStyleLst>${"<a:effectStyle><a:effectLst/></a:effectStyle>".repeat(3)}</a:effectStyleLst><a:bgFillStyleLst>${fills()}</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
    }

    // Written without access to PowerPoint: structure follows the minimal valid package (master + one blank layout + theme). Verify on device.
    fun toPptx(input: File, output: File) {
        ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { pages ->
            val n = pages.pageCount
            require(n > 0) { "This PDF has no pages." }
            val cx = 9144000L
            val cy = pages.openPage(0).use { cx * it.height / it.width } // slide size follows page 1; other pages are stretched to it (shortcut: mixed page sizes distort slightly)
            zip(output) { put ->
                put("[Content_Types].xml", "$XML<Types xmlns=\"$CT\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
                    "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>" +
                    "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>" +
                    "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>" +
                    "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" +
                    (1..n).joinToString("") { "<Override PartName=\"/ppt/slides/slide$it.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>" } + "</Types>")
                put("_rels/.rels", rels(Triple("rId1", "officeDocument", "ppt/presentation.xml")))
                put("ppt/presentation.xml", "$XML<p:presentation xmlns:a=\"$A\" xmlns:r=\"$REL\" xmlns:p=\"$P\"><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>" +
                    (1..n).joinToString("") { "<p:sldId id=\"${255 + it}\" r:id=\"rId${it + 2}\"/>" } + "</p:sldIdLst><p:sldSz cx=\"$cx\" cy=\"$cy\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>")
                put("ppt/_rels/presentation.xml.rels", rels(Triple("rId1", "slideMaster", "slideMasters/slideMaster1.xml"), Triple("rId2", "theme", "theme/theme1.xml"),
                    *Array(n) { Triple("rId${it + 3}", "slide", "slides/slide${it + 1}.xml") }))
                put("ppt/theme/theme1.xml", theme())
                put("ppt/slideMasters/slideMaster1.xml", "$XML<p:sldMaster xmlns:a=\"$A\" xmlns:r=\"$REL\" xmlns:p=\"$P\"><p:cSld><p:spTree>$TREE</p:spTree></p:cSld>" +
                    "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
                    "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>")
                put("ppt/slideMasters/_rels/slideMaster1.xml.rels", rels(Triple("rId1", "slideLayout", "../slideLayouts/slideLayout1.xml"), Triple("rId2", "theme", "../theme/theme1.xml")))
                put("ppt/slideLayouts/slideLayout1.xml", "$XML<p:sldLayout xmlns:a=\"$A\" xmlns:r=\"$REL\" xmlns:p=\"$P\" type=\"blank\"><p:cSld name=\"Blank\"><p:spTree>$TREE</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>")
                put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", rels(Triple("rId1", "slideMaster", "../slideMasters/slideMaster1.xml")))
                for (i in 1..n) {
                    put("ppt/slides/slide$i.xml", "$XML<p:sld xmlns:a=\"$A\" xmlns:r=\"$REL\" xmlns:p=\"$P\"><p:cSld><p:spTree>$TREE<p:pic><p:nvPicPr><p:cNvPr id=\"2\" name=\"Page $i\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>" +
                        "<p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>")
                    put("ppt/slides/_rels/slide$i.xml.rels", rels(Triple("rId1", "slideLayout", "../slideLayouts/slideLayout1.xml"), Triple("rId2", "image", "../media/image$i.jpg")))
                }
                for (i in 1..n) pages.openPage(i - 1).use { pg -> // 1280px JPEG keeps slides small
                    val bmp = Bitmap.createBitmap(1280, 1280 * pg.height / pg.width, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
                    try {
                        com.utilityapps.pdfx.engine.render.renderPage(pg, bmp)
                        putNextEntry(ZipEntry("ppt/media/image$i.jpg")); bmp.compress(Bitmap.CompressFormat.JPEG, 85, this); closeEntry()
                    } finally { bmp.recycle() }
                }
            }
        } }
    }
}
