package com.utilityapps.pdfx.engine.ml

import android.graphics.Bitmap
import com.utilityapps.pdfx.engine.PdfEngine
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** K3 hook: the library (A2) swaps [ScanIndex.indexer] for its FTS-backed one. */
interface OcrIndexer { suspend fun index(path: String, text: String) }

object ScanIndex { @Volatile var indexer: OcrIndexer = object : OcrIndexer { override suspend fun index(path: String, text: String) {} } }

const val DEFAULT_SCAN_PATTERN = "Scan_{yyyy-MM-dd}_{HHmm}"

/** Replaces each {date-pattern} with the formatted time; bad patterns and unsafe characters fall back safely. */
fun scanFileName(pattern: String, now: LocalDateTime = LocalDateTime.now()): String {
    val out = try {
        Regex("\\{([^{}]+)\\}").replace(pattern) { DateTimeFormatter.ofPattern(it.groupValues[1]).format(now) }
    } catch (e: IllegalArgumentException) { return scanFileName(DEFAULT_SCAN_PATTERN, now) }
    return out.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { scanFileName(DEFAULT_SCAN_PATTERN, now) }
}

/**
 * Gutter column of a book spread from per-column darkness (0 = white .. 1 = black).
 * Looks for the darkest column in the middle 40%; falls back to the centre when nothing stands out.
 */
fun findGutter(darkness: DoubleArray): Int {
    val n = darkness.size
    val centre = n / 2
    if (n < 10) return centre
    val lo = (n * 0.3).toInt(); val hi = (n * 0.7).toInt()
    val best = (lo..hi).maxBy { darkness[it] }
    val mean = darkness.average()
    return if (darkness[best] > mean + 0.1) best else centre
}

/** One shot of an open book -> left and right page. Caller recycles [src] if wanted. */
fun splitBook(src: Bitmap): Pair<Bitmap, Bitmap> {
    val w = src.width; val h = src.height
    val px = IntArray(w)
    val dark = DoubleArray(w)
    var rows = 0
    for (y in 0 until h step 4) { // sampled rows keep this cheap on 12MP photos
        src.getPixels(px, 0, w, 0, y, w, 1); rows++
        for (x in 0 until w) {
            val c = px[x]
            dark[x] += 1 - (0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255)) / 255
        }
    }
    for (x in 0 until w) dark[x] /= rows
    val g = findGutter(dark).coerceIn(1, w - 1)
    return Bitmap.createBitmap(src, 0, 0, g, h) to Bitmap.createBitmap(src, g, 0, w - g, h)
}

/** A7: append [added] (a PDF) to [scan]. Output is a new file; the original is untouched. */
fun addScanPages(scan: File, added: File, output: File) = PdfEngine.merge(listOf(scan, added), output)

/** A7: swap the 0-based page [index] of [scan] for [replacement] (a one-page PDF). */
fun replaceScanPage(scan: File, index: Int, replacement: File, output: File) {
    val n = PdfEngine.pageCount(scan)
    require(index in 0 until n) { "No such page" }
    val tmp = File(output.parentFile, "rp_${System.nanoTime()}").apply { mkdirs() }
    try {
        val parts = buildList {
            if (index > 0) addAll(PdfEngine.split(scan, listOf(1..index), tmp))
            add(replacement)
            if (index < n - 1) addAll(PdfEngine.split(scan, listOf(index + 2..n), tmp))
        }
        PdfEngine.merge(parts, output)
    } finally { tmp.deleteRecursively() }
}

/** Where [autoClean] keeps the untouched photo; also valid for edited copies (`photo_1_e99.jpg` -> `photo_1_raw.jpg`). */
fun rawOf(file: File) = File(file.parentFile, file.nameWithoutExtension.substringBefore("_e") + "_raw.jpg")

/**
 * Scan-style clean-up of a fresh photo, in place: flatten the detected page, then remove shadows.
 * No page found (or any failure) leaves the photo as shot; a cleaned photo keeps its original at [rawOf].
 */
fun autoClean(file: File) {
    val src = PdfEngine.loadImage(file)
    try {
        val q = DocDetect.detect(src) ?: return
        // Pull the corners 1.5% inward so the page's own edge shadow stays out of the crop.
        val cx = q.map { it.x }.average().toFloat(); val cy = q.map { it.y }.average().toFloat()
        val flat = DocDetect.warp(src, q.map { android.graphics.PointF(cx + (it.x - cx) * 0.985f, cy + (it.y - cy) * 0.985f) })
        val out = DocDetect.filter(flat, DocDetect.Fx.Enhance)
        flat.recycle()
        file.copyTo(rawOf(file), overwrite = true)
        file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        out.recycle()
    } finally { src.recycle() }
}
