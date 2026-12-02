package com.utilityapps.pdfx.ui

import android.graphics.RectF
import com.utilityapps.pdfx.engine.edit.RedactFinder
import com.utilityapps.pdfx.engine.edit.Redactor
import com.utilityapps.pdfx.engine.security.RedactEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A3's UI hands rectangles in points; A1's raster engine wants fractions 0..1 of the displayed page. */
object NormalisedRedactor : Redactor {
    override suspend fun redact(input: File, output: File, areas: Map<Int, List<RectF>>) = withContext(Dispatchers.IO) {
        val sizes = RedactFinder.pageSizes(input)
        val frac = areas.mapValues { (i, rs) ->
            val (w, h) = sizes[i]
            rs.map { RectF(it.left / w, it.top / h, it.right / w, it.bottom / h) }
        }
        RedactEngine.redact(input, output, frac)
    }
}
