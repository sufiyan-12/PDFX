package com.utilityapps.pdfx.engine.edit

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

internal fun loadDoc(file: File): PDDocument = PDDocument.load(file, "", MemoryUsageSetting.setupTempFileOnly())

/** Rectangle / segment in the DISPLAYED page, normalised 0..1, origin top-left. Corners need not be ordered. */
data class NRect(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    val left get() = minOf(x1, x2)
    val right get() = maxOf(x1, x2)
    val top get() = minOf(y1, y2)
    val bottom get() = maxOf(y1, y2)
}

/**
 * Maps the displayed page (rotation applied, origin bottom-left, Y up, size [dw] x [dh] points)
 * to PDF user space: x' = a*X + c*Y + e, y' = b*X + d*Y + f.  [m] = a,b,c,d,e,f.
 */
class PageGeo(boxW: Float, boxH: Float, llx: Float, lly: Float, rotation: Int) {
    private val rot = ((rotation % 360) + 360) % 360
    val dw = if (rot % 180 == 0) boxW else boxH
    val dh = if (rot % 180 == 0) boxH else boxW
    val m: FloatArray = when (rot) {
        90 -> floatArrayOf(0f, 1f, -1f, 0f, boxW, 0f)
        180 -> floatArrayOf(-1f, 0f, 0f, -1f, boxW, boxH)
        270 -> floatArrayOf(0f, -1f, 1f, 0f, 0f, boxH)
        else -> floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
    }.also { it[4] += llx; it[5] += lly }

    fun toPdf(x: Float, y: Float) = Pair(m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5])

    /** Normalised top-left (nx, ny) -> displayed-space point (Y up). */
    fun disp(nx: Float, ny: Float) = Pair(nx * dw, (1 - ny) * dh)

    companion object {
        fun of(p: PDPage): PageGeo = p.cropBox.let { PageGeo(it.width, it.height, it.lowerLeftX, it.lowerLeftY, p.rotation) }
    }
}

/** Run [block] in displayed-page coordinates (points, origin bottom-left) regardless of /Rotate. */
internal fun PDPageContentStream.inDisplay(g: PageGeo, block: PDPageContentStream.() -> Unit) {
    saveGraphicsState()
    transform(Matrix(g.m[0], g.m[1], g.m[2], g.m[3], g.m[4], g.m[5]))
    block()
    restoreGraphicsState()
}

internal fun PDPageContentStream.alpha(a: Float) =
    setGraphicsStateParameters(PDExtendedGraphicsState().apply { setNonStrokingAlphaConstant(a); setStrokingAlphaConstant(a) })

internal fun PDPageContentStream.fillColor(argb: Int) =
    setNonStrokingColor(argb shr 16 and 255, argb shr 8 and 255, argb and 255)

internal fun PDPageContentStream.strokeColor(argb: Int) =
    setStrokingColor(argb shr 16 and 255, argb shr 8 and 255, argb and 255)

/**
 * Draws [text] at baseline (x, y) as filled vector outlines from Paint.getTextPath() so Devanagari is shaped
 * correctly (PdfBox cannot shape). Returns the text width in points.
 * shortcut: glyph curves are flattened to short segments (fine at print sizes); not selectable text.
 */
internal fun PDPageContentStream.fillText(text: String, x: Float, y: Float, size: Float, argb: Int, bold: Boolean = false): Float {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
    val p = Path()
    paint.getTextPath(text, 0, text.length, 0f, 0f, p)
    val pm = PathMeasure(p, false)
    val pos = FloatArray(2)
    fillColor(argb)
    do {
        val len = pm.length
        if (len <= 0f) continue
        val n = max(4, ceil(len / max(0.3f, size / 40f)).toInt())
        for (i in 0..n) {
            pm.getPosTan(len * i / n, pos, null)
            if (i == 0) moveTo(x + pos[0], y - pos[1]) else lineTo(x + pos[0], y - pos[1])
        }
        closePath()
    } while (pm.nextContour())
    fillEvenOdd()
    return paint.measureText(text)
}

internal fun measureText(text: String, size: Float, bold: Boolean = false): Float =
    Paint().apply { textSize = size; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }.measureText(text)
