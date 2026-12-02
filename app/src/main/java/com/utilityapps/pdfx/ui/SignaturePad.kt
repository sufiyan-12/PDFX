package com.utilityapps.pdfx.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

/** Strokes are stored normalised to 0..1 so they don't depend on the pad's pixel size. */
typealias Strokes = SnapshotStateList<List<Offset>>

const val SIGNATURE_ASPECT = 3f

@Composable
fun SignaturePad(strokes: Strokes, modifier: Modifier = Modifier) {
    ComposeCanvas(
        modifier.fillMaxWidth().aspectRatio(SIGNATURE_ASPECT)
            .background(Color.White, RoundedCornerShape(8.dp)).border(1.dp, Color.Gray, RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                fun norm(o: Offset) = Offset(o.x / size.width, o.y / size.height)
                detectDragGestures(onDragStart = { strokes += listOf(norm(it)) }) { change, _ ->
                    change.consume()
                    if (strokes.isNotEmpty()) strokes[strokes.lastIndex] = strokes.last() + norm(change.position)
                }
            },
    ) {
        strokes.forEach { s ->
            val p = androidx.compose.ui.graphics.Path()
            s.forEachIndexed { i, o -> if (i == 0) p.moveTo(o.x * size.width, o.y * size.height) else p.lineTo(o.x * size.width, o.y * size.height) }
            if (s.size == 1) p.lineTo(s[0].x * size.width + 0.1f, s[0].y * size.height)
            drawPath(p, Color.Black, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Transparent-background bitmap of the drawn signature. */
fun renderSignature(strokes: List<List<Offset>>, width: Int = 900): Bitmap {
    val h = (width / SIGNATURE_ASPECT).toInt()
    val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; style = Paint.Style.STROKE; strokeWidth = width / 150f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    strokes.forEach { s ->
        val p = Path()
        s.forEachIndexed { i, o -> if (i == 0) p.moveTo(o.x * width, o.y * h) else p.lineTo(o.x * width, o.y * h) }
        if (s.size == 1) p.lineTo(s[0].x * width + 0.1f, s[0].y * h)
        c.drawPath(p, paint)
    }
    return bmp
}
