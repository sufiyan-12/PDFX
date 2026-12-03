package com.utilityapps.pdfx

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.utilityapps.pdfx.engine.ml.DocDetect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

@RunWith(AndroidJUnit4::class)
class DocDetectTest {
    private val page = listOf(Point(120.0, 100.0), Point(520.0, 140.0), Point(500.0, 700.0), Point(100.0, 660.0))

    private fun scene(draw: Boolean) = Mat(800, 600, CvType.CV_8UC1, Scalar(40.0)).also {
        if (draw) Imgproc.fillConvexPoly(it, MatOfPoint(*page.toTypedArray()), Scalar(230.0))
    }

    @Test fun findsTiltedPageCorners() {
        assertTrue(DocDetect.ready)
        val q = DocDetect.detect(scene(true))
        assertNotNull(q)
        // TL, TR, BR, BL as fractions of the 600x800 frame, within 3%.
        page.forEachIndexed { i, p ->
            assertEquals(p.x / 600, q!![i].x.toDouble(), 0.03)
            assertEquals(p.y / 800, q[i].y.toDouble(), 0.03)
        }
    }

    // Page running off the left edge (the real-world miss): better no outline than one that snaps to the frame.
    @Test fun pageCutOffByFrameHasNoOutline() {
        val cut = listOf(Point(-60.0, 100.0), Point(520.0, 140.0), Point(500.0, 700.0), Point(-80.0, 660.0))
        val m = Mat(800, 600, CvType.CV_8UC1, Scalar(40.0)).also { Imgproc.fillConvexPoly(it, MatOfPoint(*cut.toTypedArray()), Scalar(230.0)) }
        assertNull(DocDetect.detect(m))
    }

    @Test fun blankFrameHasNoPage() = assertNull(DocDetect.detect(scene(false)))

    @Test fun warpFlattensToPageSize() {
        val src = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val out = DocDetect.warp(src, DocDetect.detect(scene(true))!!)
        // Page is about 400 wide and 560 tall.
        assertEquals(400.0, out.width.toDouble(), 30.0)
        assertEquals(560.0, out.height.toDouble(), 30.0)
    }
}
