package com.utilityapps.pdfx.engine.ml

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.camera.core.ImageProxy
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot
import kotlin.math.max

/**
 * Finds the page in a camera frame and flattens it. Classic OpenCV: blur -> Canny -> largest convex 4-corner contour.
 * Corners are TL, TR, BR, BL as 0..1 fractions of the upright frame.
 * Candidates from a brightness split and from edges are pooled, filtered to page-like quads, and scored by size and closeness to the centre.
 * shortcut: still fails on busy backgrounds / low-contrast pages (caller falls back to the uncropped photo); swap [detect] for a trained model if that bites.
 */
object DocDetect {
    /** False if the native library could not load; every call then degrades to "no page found". */
    val ready: Boolean by lazy { runCatching { OpenCVLoader.initLocal() }.getOrDefault(false) }

    private const val WORK_SIDE = 400.0
    private const val MIN_AREA = 0.2
    private const val MIN_FILL = 0.85     // contour area / its quad area
    private const val CENTER_BIAS = 1.2   // score loses this much per unit of centroid distance from the frame centre

    /** Luminance plane of a camera frame, rotated upright, then [detect]. */
    fun detect(proxy: ImageProxy): Pair<List<PointF>, Pair<Int, Int>>? {
        if (!ready) return null
        val w = proxy.width; val h = proxy.height
        val plane = proxy.planes[0]; val buf = plane.buffer.apply { rewind() }; val rs = plane.rowStride
        val bytes = ByteArray(w * h)
        if (rs == w) buf.get(bytes, 0, w * h) else for (r in 0 until h) { buf.position(r * rs); buf.get(bytes, r * w, w) }
        val raw = Mat(h, w, CvType.CV_8UC1).also { it.put(0, 0, bytes) }
        val up = Mat()
        try {
            when (proxy.imageInfo.rotationDegrees) {
                90 -> Core.rotate(raw, up, Core.ROTATE_90_CLOCKWISE)
                180 -> Core.rotate(raw, up, Core.ROTATE_180)
                270 -> Core.rotate(raw, up, Core.ROTATE_90_COUNTERCLOCKWISE)
                else -> raw.copyTo(up)
            }
            return detect(up)?.let { it to (up.cols() to up.rows()) }
        } finally { raw.release(); up.release() }
    }

    /** Page corners (TL, TR, BR, BL; 0..1) in a still photo, or null. */
    fun detect(bmp: Bitmap): List<PointF>? {
        if (!ready) return null
        val m = Mat(); val g = Mat()
        try { Utils.bitmapToMat(bmp, m); Imgproc.cvtColor(m, g, Imgproc.COLOR_RGBA2GRAY); return detect(g) } finally { m.release(); g.release() }
    }

    enum class Fx { Gray, BlackWhite, Enhance }

    /** Scan-style clean-up; returns a new bitmap. */
    fun filter(src: Bitmap, fx: Fx): Bitmap {
        val m = Mat(); val g = Mat()
        try {
            Utils.bitmapToMat(src, m); Imgproc.cvtColor(m, g, Imgproc.COLOR_RGBA2GRAY)
            when (fx) {
                Fx.Gray -> Unit
                Fx.BlackWhite -> {
                    // Window = 31 px at the 2480 px working size, scaled so a small preview matches the full result.
                    val block = (max(g.cols(), g.rows()) / 80).coerceAtLeast(7).let { if (it % 2 == 0) it + 1 else it }
                    Imgproc.adaptiveThreshold(g, g, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, block, 15.0)
                }
                // Divide by a heavy blur of the page to flatten shadows, then stretch contrast.
                Fx.Enhance -> {
                    val bg = Mat(); val f = Mat()
                    try {
                        // Blur a quarter-size copy: same background estimate, ~16x less work on a 10 MP page.
                        Imgproc.resize(g, bg, Size(), 0.25, 0.25, Imgproc.INTER_AREA)
                        Imgproc.GaussianBlur(bg, bg, Size(0.0, 0.0), max(g.cols(), g.rows()) / 412.0) // = 6 at 2480 px
                        Imgproc.resize(bg, bg, g.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
                        Core.divide(g, bg, f, 255.0, CvType.CV_8U); f.convertTo(g, -1, 1.2, -25.0)
                    } finally { bg.release(); f.release() }
                }
            }
            Imgproc.cvtColor(g, m, Imgproc.COLOR_GRAY2RGBA)
            return Bitmap.createBitmap(m.cols(), m.rows(), Bitmap.Config.ARGB_8888).also { Utils.matToBitmap(m, it) }
        } finally { m.release(); g.release() }
    }

    /** [gray] is an 8-bit single-channel upright image. */
    fun detect(gray: Mat): List<PointF>? {
        if (!ready) return null
        val mats = ArrayList<Mat>()
        fun <T : Mat> T.track() = also { mats += it }
        try {
            val k = WORK_SIDE / max(gray.cols(), gray.rows())
            val small = Mat().track()
            Imgproc.resize(gray, small, Size(), k, k, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
            val minArea = small.cols() * small.rows() * MIN_AREA
            /** Big contours of [bin] that are real page-like quads: convex, near-right corners, and filling their outline (merged sheets do not). */
            fun quadsIn(bin: Mat, mode: Int): List<Pair<List<PointF>, Double>> {
                val contours = ArrayList<MatOfPoint>()
                try {
                    Imgproc.findContours(bin, contours, Mat().track(), mode, Imgproc.CHAIN_APPROX_SIMPLE)
                    return contours.map { it to Imgproc.contourArea(it) }.filter { it.second >= minArea }
                        .sortedByDescending { it.second }.take(8)
                        .mapNotNull { (c, area) ->
                            val pts = fourCorners(c) ?: return@mapNotNull null
                            val quadArea = Imgproc.contourArea(MatOfPoint(*pts).track())
                            if (quadArea <= 0 || area / quadArea < MIN_FILL || !squarish(pts)) return@mapNotNull null
                            order(pts.map { PointF((it.x / small.cols()).toFloat(), (it.y / small.rows()).toFloat()) }).takeUnless(::hugsFrame)?.let { it to quadArea }
                        }
                } finally { contours.forEach { it.release() } }
            }
            // Paper is brighter than what it lies on: an Otsu split finds it even when edges are faint.
            val paper = Mat().track()
            Imgproc.threshold(small, paper, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
            Imgproc.morphologyEx(paper, paper, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0)).track())
            val edges = Mat().track()
            Imgproc.Canny(small, edges, 50.0, 150.0)
            Imgproc.morphologyEx(edges, edges, Imgproc.MORPH_CLOSE, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0)).track())
            // Other sheets around or under the page: pool both methods' candidates and favour big quads near the middle, where people aim.
            return (quadsIn(paper, Imgproc.RETR_EXTERNAL) + quadsIn(edges, Imgproc.RETR_LIST))
                .maxByOrNull { (q, area) -> area * (1 - CENTER_BIAS * hypot(q.sumOf { it.x.toDouble() } / 4 - .5, q.sumOf { it.y.toDouble() } / 4 - .5)) }?.first
        } finally { mats.forEach { it.release() } }
    }

    /** Looser epsilons tolerate curled or rounded page corners. */
    private fun fourCorners(c: MatOfPoint): Array<Point>? {
        val c2f = MatOfPoint2f(*c.toArray()); val approx = MatOfPoint2f()
        try {
            return listOf(0.02, 0.035, 0.05).firstNotNullOfOrNull { eps ->
                Imgproc.approxPolyDP(c2f, approx, eps * Imgproc.arcLength(c2f, true), true)
                val pts = approx.toArray(); val poly = MatOfPoint(*pts)
                try { if (pts.size == 4 && Imgproc.isContourConvex(poly)) pts else null } finally { poly.release() }
            }
        } finally { c2f.release(); approx.release() }
    }

    /** Every corner between 55 and 125 degrees: rejects the skewed 4-gons that approxPolyDP makes out of merged or folded sheets. */
    internal fun squarish(p: Array<Point>): Boolean = p.indices.all { i ->
        val a = p[(i + p.size - 1) % p.size]; val b = p[i]; val c = p[(i + 1) % p.size]
        val v1x = a.x - b.x; val v1y = a.y - b.y; val v2x = c.x - b.x; val v2y = c.y - b.y
        val cos = (v1x * v2x + v1y * v2y) / (hypot(v1x, v1y) * hypot(v2x, v2y)).coerceAtLeast(1e-9)
        cos in -0.574..0.574 // cos(125deg)..cos(55deg)
    }

    /** Two corners on the frame border means the "page" is really the frame or the page is cut off: better no outline than a wrong one. */
    private fun hugsFrame(q: List<PointF>) = q.count { it.x < 0.02f || it.x > 0.98f || it.y < 0.02f || it.y > 0.98f } >= 2

    /** TL, TR, BR, BL: TL has the smallest x+y, BR the largest, TR the smallest y-x, BL the largest. */
    internal fun order(p: List<PointF>): List<PointF> = listOf(
        p.minBy { it.x + it.y }, p.minBy { it.y - it.x }, p.maxBy { it.x + it.y }, p.maxBy { it.y - it.x },
    )

    /** Perspective-flatten [q] (normalised corners) out of [src]. Caller owns both bitmaps. */
    fun warp(src: Bitmap, q: List<PointF>): Bitmap {
        val m = Mat(); val out = Mat()
        try {
            Utils.bitmapToMat(src, m)
            val s = q.map { Point((it.x * src.width).toDouble(), (it.y * src.height).toDouble()) }
            val w = max(hypot(s[1].x - s[0].x, s[1].y - s[0].y), hypot(s[2].x - s[3].x, s[2].y - s[3].y))
            val h = max(hypot(s[3].x - s[0].x, s[3].y - s[0].y), hypot(s[2].x - s[1].x, s[2].y - s[1].y))
            require(w > 100 && h > 100) { "outline too small" }
            val from = MatOfPoint2f(*s.toTypedArray())
            val to = MatOfPoint2f(Point(0.0, 0.0), Point(w, 0.0), Point(w, h), Point(0.0, h))
            val t = Imgproc.getPerspectiveTransform(from, to)
            Imgproc.warpPerspective(m, out, t, Size(w, h))
            from.release(); to.release(); t.release()
            return Bitmap.createBitmap(out.cols(), out.rows(), Bitmap.Config.ARGB_8888).also { Utils.matToBitmap(out, it) }
        } finally { m.release(); out.release() }
    }
}
