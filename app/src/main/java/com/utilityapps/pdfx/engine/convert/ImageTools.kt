package com.utilityapps.pdfx.engine.convert

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

enum class ImgFormat(val ext: String) {
    JPG("jpg"), PNG("png"), WEBP("webp");

    val compress: Bitmap.CompressFormat
        get() = when (this) {
            JPG -> Bitmap.CompressFormat.JPEG
            PNG -> Bitmap.CompressFormat.PNG
            WEBP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        }
}

sealed interface ResizeSpec {
    data class LongestSide(val px: Int) : ResizeSpec
    data class Percent(val pct: Int) : ResizeSpec
    data class Exact(val w: Int, val h: Int) : ResizeSpec
}

enum class Flip { NONE, HORIZONTAL, VERTICAL }

object ImageTools {
    val SizePresetsKb = listOf(20, 50, 100, 200, 500, 1024)
    private const val MIN_Q = 10

    /**
     * Best (quality, scale) with encoded size <= [maxBytes]: for each scale (largest first) binary-search the highest quality.
     * [encode] returns the byte size. If nothing fits, returns the smallest attempt (min quality, min scale).
     */
    fun fitToSize(maxBytes: Long, scales: List<Float> = listOf(1f, .85f, .7f, .55f, .4f, .3f, .2f), encode: (quality: Int, scale: Float) -> Long): Pair<Int, Float> {
        for (s in scales) {
            if (encode(MIN_Q, s) > maxBytes) continue
            var lo = MIN_Q
            var hi = 95
            while (lo < hi) { val mid = (lo + hi + 1) / 2; if (encode(mid, s) <= maxBytes) lo = mid else hi = mid - 1 }
            return lo to s
        }
        return MIN_Q to scales.last()
    }

    /** Decodes with EXIF applied (ImageDecoder, API 28+, also HEIC/HEIF); older devices use BitmapFactory (no EXIF rotation, no HEIC). */
    fun decode(file: File, maxSide: Int = 4096): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            return try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { dec, info, _ ->
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val big = max(info.size.width, info.size.height)
                    if (big > maxSide) dec.setTargetSize((info.size.width * maxSide / big).coerceAtLeast(1), (info.size.height * maxSide / big).coerceAtLeast(1))
                }
            } catch (e: Exception) { throw IllegalArgumentException("This image can't be opened.", e) }
        }
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }
        var sample = 1
        while (max(b.outWidth, b.outHeight) / sample > maxSide * 2) sample *= 2
        return requireNotNull(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })) { "This image can't be opened." }
    }

    fun save(bmp: Bitmap, output: File, format: ImgFormat, quality: Int = 90): Long {
        val flat = if (format == ImgFormat.JPG && bmp.hasAlpha()) flatten(bmp) else bmp
        try { output.outputStream().use { flat.compress(format.compress, quality, it) } } finally { if (flat !== bmp) flat.recycle() }
        return output.length()
    }

    private fun flatten(b: Bitmap): Bitmap =
        Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(-1); drawBitmap(b, 0f, 0f, null) } }

    private fun scaled(b: Bitmap, s: Float): Bitmap =
        if (s >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * s).roundToInt().coerceAtLeast(1), (b.height * s).roundToInt().coerceAtLeast(1), true)

    /** L1: JPEG under [maxBytes]. Returns the final size in bytes. */
    fun compressToSize(input: File, output: File, maxBytes: Long): Long {
        val raw = decode(input)
        val src = flatten(raw).also { raw.recycle() }
        try {
            val buf = ByteArrayOutputStream()
            val (q, s) = fitToSize(maxBytes) { quality, scale ->
                val t = scaled(src, scale)
                buf.reset()
                t.compress(Bitmap.CompressFormat.JPEG, quality, buf)
                if (t !== src) t.recycle()
                buf.size().toLong()
            }
            val t = scaled(src, s)
            try { return save(t, output, ImgFormat.JPG, q) } finally { if (t !== src) t.recycle() }
        } finally { src.recycle() }
    }

    /** L2 */
    fun resize(input: File, output: File, spec: ResizeSpec, format: ImgFormat = ImgFormat.JPG, quality: Int = 90) = withBitmap(input) { b ->
        val (w, h) = when (spec) {
            is ResizeSpec.LongestSide -> max(b.width, b.height).let { m -> (b.width * spec.px.toFloat() / m) to (b.height * spec.px.toFloat() / m) }
            is ResizeSpec.Percent -> (b.width * spec.pct / 100f) to (b.height * spec.pct / 100f)
            is ResizeSpec.Exact -> spec.w.toFloat() to spec.h.toFloat()
        }
        require(w >= 1 && h >= 1 && w <= 10000 && h <= 10000) { "Pick a size between 1 and 10000 pixels." }
        Bitmap.createScaledBitmap(b, w.roundToInt(), h.roundToInt(), true).also { save(it, output, format, quality) }.recycle()
    }

    /** Exactly [w] x [h]: centre-crops to that aspect first so nothing is stretched. */
    fun resizeCover(input: File, output: File, w: Int, h: Int, quality: Int = 90) = withBitmap(input) { b ->
        require(w in 1..10000 && h in 1..10000) { "Pick a size between 1 and 10000 pixels." }
        val c = centerCrop(b.width, b.height, w.toFloat() / h)
        val cropped = Bitmap.createBitmap(b, (c.left * b.width).toInt(), (c.top * b.height).toInt(), (c.width() * b.width).toInt().coerceAtLeast(1), (c.height() * b.height).toInt().coerceAtLeast(1))
        val out = Bitmap.createScaledBitmap(cropped, w, h, true)
        try { save(out, output, ImgFormat.JPG, quality) } finally { if (out !== cropped) out.recycle(); if (cropped !== b) cropped.recycle() }
    }

    /** L3: change format only (JPG/PNG/WebP; HEIC input via [decode]). Existing PdfEngine.convertImage does the same without HEIC. */
    fun convert(input: File, output: File, format: ImgFormat, quality: Int = 90) = withBitmap(input) { save(it, output, format, quality) }

    /** L4: rotate (degrees), flip, then crop to [crop] (fractions 0..1 of the rotated image). */
    fun transform(input: File, output: File, rotate: Int = 0, flip: Flip = Flip.NONE, crop: RectF? = null, format: ImgFormat = ImgFormat.JPG, quality: Int = 90) = withBitmap(input) { b ->
        val m = Matrix().apply {
            postRotate(rotate.toFloat())
            when (flip) { Flip.HORIZONTAL -> postScale(-1f, 1f); Flip.VERTICAL -> postScale(1f, -1f); Flip.NONE -> Unit }
        }
        val t = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        val r = crop?.let {
            Bitmap.createBitmap(t, (it.left * t.width).toInt(), (it.top * t.height).toInt(), (it.width() * t.width).toInt().coerceAtLeast(1), (it.height() * t.height).toInt().coerceAtLeast(1))
        } ?: t
        try { save(r, output, format, quality) } finally { if (r !== t) r.recycle(); if (t !== b) t.recycle() }
    }

    /** Centered crop rectangle (fractions) for [aspect] = width/height. */
    fun centerCrop(w: Int, h: Int, aspect: Float): RectF {
        val cur = w.toFloat() / h
        return if (cur > aspect) { val f = aspect / cur; RectF((1 - f) / 2, 0f, (1 + f) / 2, 1f) } else { val f = cur / aspect; RectF(0f, (1 - f) / 2, 1f, (1 + f) / 2) }
    }

    private inline fun <T> withBitmap(input: File, block: (Bitmap) -> T): T {
        val b = decode(input)
        try { return block(b) } finally { b.recycle() }
    }
}
