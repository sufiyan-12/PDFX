package com.utilityapps.pdfx.engine

/**
 * Maps an OCR box in bitmap pixels (top-left origin) to PDF points (bottom-left origin),
 * for an image drawn at ([x0], [y0]) with [scale] points per pixel. Returns [x, baselineY, width, height].
 */
fun pixelBoxToPdf(left: Int, top: Int, right: Int, bottom: Int, bmpHeight: Int, x0: Float, y0: Float, scale: Float) =
    floatArrayOf(x0 + left * scale, y0 + (bmpHeight - bottom) * scale, (right - left) * scale, (bottom - top) * scale)

/** File name from the first OCR line that has at least 3 letters, else [fallback]. */
fun suggestName(text: String, fallback: String): String =
    text.lineSequence()
        .map { it.replace(Regex("[^\\p{L}\\p{M}\\p{N} _-]"), "").trim().replace(Regex("\\s+"), "_").take(40).trimEnd('_') }
        .firstOrNull { line -> line.count { it.isLetter() } >= 3 }
        ?: fallback
