package com.utilityapps.pdfx.engine.edit

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.PDAppearanceContentStream
import com.tom_roush.pdfbox.util.Matrix
import java.io.File

/** User marks, positions normalised 0..1 on the DISPLAYED page (origin top-left). [page] is 1-based. */
sealed interface Mark {
    val page: Int

    enum class Kind { Highlight, Underline, Strikeout }
    data class Text(override val page: Int, val kind: Kind, val rect: NRect, val argb: Int) : Mark
    /** [widthPt] is the stroke width in PDF points; [highlighter] draws translucent. */
    data class Ink(override val page: Int, val points: List<Pair<Float, Float>>, val argb: Int, val widthPt: Float, val highlighter: Boolean) : Mark
    data class Note(override val page: Int, val x: Float, val y: Float, val text: String) : Mark
}

/** H1-H3 write real PDF annotations (with appearance streams so every viewer shows them); H7 flattens them into page content. */
object AnnotEngine {
    private const val NOTE_SIZE = 22f

    fun apply(input: File, output: File, marks: List<Mark>, flatten: Boolean) {
        loadDoc(input).use { doc ->
            for (m in marks) {
                require(m.page in 1..doc.numberOfPages) { "Page must be between 1 and ${doc.numberOfPages}." }
                val page = doc.getPage(m.page - 1)
                val a = build(doc, PageGeo.of(page), m).apply { isPrinted = true } // renderers (and printers) only draw printable annotations
                val list = page.annotations
                list.add(a)
                page.annotations = list
            }
            if (flatten) flatten(doc)
            doc.save(output)
        }
    }

    /** H7 on an existing file: bakes every annotation that has an appearance into the page; links and form widgets stay. */
    fun flatten(input: File, output: File) = loadDoc(input).use { doc -> flatten(doc); doc.save(output) }

    private fun flatten(doc: PDDocument) = doc.pages.forEach { flattenPage(doc, it) }

    private fun flattenPage(doc: PDDocument, page: PDPage) {
        val keep = mutableListOf<PDAnnotation>()
        val all = page.annotations
        if (all.isEmpty()) return
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            for (a in all) {
                val st = if (a is PDAnnotationLink || a is PDAnnotationWidget || a.isHidden) null
                else a.appearance?.normalAppearance?.takeIf { it.isStream }?.appearanceStream
                val r = a.rectangle
                val bb = st?.bBox
                if (st == null || r == null || bb == null || bb.width <= 0f || bb.height <= 0f) {
                    if (a.subtype != "Popup") keep += a
                    continue
                }
                val sx = r.width / bb.width
                val sy = r.height / bb.height
                cs.saveGraphicsState()
                cs.transform(Matrix(sx, 0f, 0f, sy, r.lowerLeftX - bb.lowerLeftX * sx, r.lowerLeftY - bb.lowerLeftY * sy))
                cs.drawForm(st)
                cs.restoreGraphicsState()
            }
        }
        page.annotations = keep
    }

    private fun build(doc: PDDocument, g: PageGeo, m: Mark): PDAnnotation = when (m) {
        is Mark.Text -> {
            val (x0, y0) = g.disp(m.rect.left, m.rect.bottom).let { g.toPdf(it.first, it.second) }
            val (x1, y1) = g.disp(m.rect.right, m.rect.top).let { g.toPdf(it.first, it.second) }
            val box = PDRectangle(minOf(x0, x1), minOf(y0, y1), kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0))
            val a = PDAnnotationTextMarkup(
                when (m.kind) { Mark.Kind.Highlight -> PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT; Mark.Kind.Underline -> PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE; else -> PDAnnotationTextMarkup.SUB_TYPE_STRIKEOUT },
            )
            val l = box.lowerLeftX; val b = box.lowerLeftY; val r = box.upperRightX; val t = box.upperRightY
            a.quadPoints = floatArrayOf(l, t, r, t, l, b, r, b)
            a.rectangle = box
            a.color = rgb(m.argb)
            appearance(doc, a, box) {
                fill(m.argb)
                when (m.kind) {
                    Mark.Kind.Highlight -> { alpha(0.4f); addRect(l, b, r - l, t - b); fill() }
                    else -> { stroke(m.argb); setLineWidth(1.2f); val y = if (m.kind == Mark.Kind.Underline) b + 1f else (b + t) / 2; moveTo(l, y); lineTo(r, y); stroke() }
                }
            }
            a
        }
        is Mark.Ink -> {
            val pts = m.points.map { (nx, ny) -> g.disp(nx, ny).let { g.toPdf(it.first, it.second) } }
            val pad = m.widthPt
            val box = PDRectangle(pts.minOf { it.first } - pad, pts.minOf { it.second } - pad, pts.maxOf { it.first } - pts.minOf { it.first } + 2 * pad, pts.maxOf { it.second } - pts.minOf { it.second } + 2 * pad)
            val d = COSDictionary()
            d.setName(COSName.TYPE, "Annot"); d.setName(COSName.SUBTYPE, "Ink")
            val ink = COSArray().also { o -> o.add(COSArray().also { i -> pts.forEach { i.add(COSFloat(it.first)); i.add(COSFloat(it.second)) } }) }
            d.setItem(COSName.getPDFName("InkList"), ink)
            val a = PDAnnotation.createAnnotation(d)
            a.rectangle = box
            a.color = rgb(m.argb)
            appearance(doc, a, box) {
                stroke(m.argb); setLineWidth(m.widthPt); setLineCapStyle(1); setLineJoinStyle(1)
                if (m.highlighter) alpha(0.35f)
                pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.first, p.second) else lineTo(p.first, p.second) }
                if (pts.size == 1) lineTo(pts[0].first + 0.1f, pts[0].second)
                stroke()
            }
            a
        }
        is Mark.Note -> {
            val (px, py) = g.disp(m.x, m.y).let { g.toPdf(it.first, it.second) }
            val box = PDRectangle(px, py - NOTE_SIZE, NOTE_SIZE, NOTE_SIZE)
            val a = PDAnnotationText()
            a.rectangle = box
            a.contents = m.text
            a.color = rgb(0xFFFFE066.toInt())
            appearance(doc, a, box) {
                fill(0xFFFFE066.toInt()); stroke(0xFF8A6D00.toInt()); setLineWidth(1f)
                addRect(box.lowerLeftX + 1, box.lowerLeftY + 1, NOTE_SIZE - 2, NOTE_SIZE - 2); fillAndStroke()
                for (i in 1..3) { moveTo(box.lowerLeftX + 5, box.lowerLeftY + 5 + i * 4f); lineTo(box.upperRightX - 5, box.lowerLeftY + 5 + i * 4f); stroke() }
            }
            a
        }
    }

    private fun rgb(argb: Int) = PDColor(floatArrayOf((argb shr 16 and 255) / 255f, (argb shr 8 and 255) / 255f, (argb and 255) / 255f), PDDeviceRGB.INSTANCE)

    private fun appearance(doc: PDDocument, a: PDAnnotation, box: PDRectangle, draw: Canvas.() -> Unit) {
        val s = PDAppearanceStream(doc)
        s.bBox = box
        s.resources = PDResources()
        PDAppearanceContentStream(s).use { Canvas(it).draw() }
        a.appearance = PDAppearanceDictionary().also { it.setNormalAppearance(s) }
    }

    /** Tiny colour/alpha helper around the appearance content stream. */
    private class Canvas(val cs: PDAppearanceContentStream) {
        fun fill(argb: Int) = cs.setNonStrokingColor(argb shr 16 and 255, argb shr 8 and 255, argb and 255)
        fun stroke(argb: Int) = cs.setStrokingColor(argb shr 16 and 255, argb shr 8 and 255, argb and 255)
        fun alpha(a: Float) = cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { setNonStrokingAlphaConstant(a); setStrokingAlphaConstant(a) })
        fun addRect(x: Float, y: Float, w: Float, h: Float) = cs.addRect(x, y, w, h)
        fun fill() = cs.fill()
        fun stroke() = cs.stroke()
        fun fillAndStroke() = cs.fillAndStroke()
        fun moveTo(x: Float, y: Float) = cs.moveTo(x, y)
        fun lineTo(x: Float, y: Float) = cs.lineTo(x, y)
        fun setLineWidth(w: Float) = cs.setLineWidth(w)
        fun setLineCapStyle(i: Int) = cs.setLineCapStyle(i)
        fun setLineJoinStyle(i: Int) = cs.setLineJoinStyle(i)
    }
}
