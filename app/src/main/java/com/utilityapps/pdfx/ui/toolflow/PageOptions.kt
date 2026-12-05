package com.utilityapps.pdfx.ui.toolflow

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.PdfPages
import com.utilityapps.pdfx.engine.parseRanges
import com.utilityapps.pdfx.ui.Tool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** "Pages 1–6, page 8 only" style summary; null when [text] is not a valid selection for [pageCount] pages. */
fun describeRanges(ctx: Context, text: String, pageCount: Int): String? {
    if (pageCount <= 0 || text.isBlank()) return null
    val r = runCatching { parseRanges(text, pageCount) }.getOrNull() ?: return null
    val parts = r.map { if (it.first == it.last) ctx.getString(R.string.v2_page_only, it.first) else ctx.getString(R.string.v2_pages_range, it.first, it.last) }
    return parts.joinToString(", ")
}

/** Error text for a page selection, or null when it is fine. */
fun pageError(ctx: Context, tool: Tool, text: String, pageCount: Int): String? {
    if (pageCount <= 0) return null // count unknown (still loading / encrypted): the engine validates again on run
    if (tool in SINGLE_PAGE_TOOLS) {
        val n = text.trim().ifBlank { "1" }.toIntOrNull()
        return if (n == null || n !in 1..pageCount) ctx.getString(R.string.v2_err_page_number, pageCount) else null
    }
    if (text.isBlank()) return ctx.getString(R.string.v2_err_pages_empty)
    val ranges = runCatching { parseRanges(text, pageCount) }.getOrElse { return ctx.getString(R.string.v2_err_pages_invalid, pageCount) }
    if (tool == Tool.RemovePages && ranges.flatMap { it.toList() }.toSet().size >= pageCount) return ctx.getString(R.string.ui_err_remove_all)
    return null
}

val PAGE_RANGE_TOOLS = setOf(Tool.Split, Tool.RemovePages, Tool.ExtractPages)
val SINGLE_PAGE_TOOLS = setOf(Tool.Sign, Tool.InsertPages, Tool.DuplicatePage)

/** Text field with live summary/error, plus one-tap presets. */
@Composable
fun PageRangeInput(tool: Tool, value: String, onChange: (String) -> Unit, pageCount: Int) {
    val ctx = LocalContext.current
    if (pageCount > 0) Text(stringResource(R.string.v2_doc_pages, pageCount), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val err = if (value.isBlank()) null else pageError(ctx, tool, value, pageCount)
    val summary = describeRanges(ctx, value, pageCount)
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == ',' || it == '-' || it == ' ' }) },
        Modifier.fillMaxWidth(), singleLine = true, isError = err != null,
        label = { Text(stringResource(if (tool == Tool.Split) R.string.v2_split_ranges else R.string.v2_pages)) },
        placeholder = { Text(stringResource(R.string.v2_pages_hint)) },
        supportingText = { Text(err ?: summary?.let { if (tool == Tool.Split) stringResource(R.string.v2_split_files, it) else it } ?: stringResource(R.string.v2_pages_help)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), // the number pads have no comma key
    )
    if (pageCount > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val presets = buildList {
            if (tool == Tool.Split) {
                add(R.string.v2_preset_each to (1..pageCount).joinToString(","))
                if (pageCount >= 2) add(R.string.v2_preset_half to "1-${pageCount / 2},${pageCount / 2 + 1}-$pageCount")
            } else {
                add(R.string.v2_preset_first to "1")
                add(R.string.v2_preset_last to "$pageCount")
                add(R.string.v2_preset_odd to (1..pageCount step 2).joinToString(","))
                if (pageCount >= 2) add(R.string.v2_preset_even to (2..pageCount step 2).joinToString(","))
            }
        }
        presets.forEach { (l, v) -> FilterChip(value == v, { onChange(v) }, { Text(stringResource(l)) }) }
    }
}

@Composable
fun PageNumberInput(value: String, onChange: (String) -> Unit, pageCount: Int, label: String) {
    val n = value.toIntOrNull()
    val bad = value.isNotBlank() && pageCount > 0 && (n == null || n !in 1..pageCount)
    OutlinedTextField(
        value, { v -> onChange(v.filter(Char::isDigit).take(5)) }, Modifier.fillMaxWidth(), singleLine = true, isError = bad,
        label = { Text(label) }, placeholder = { Text("1") },
        supportingText = { if (pageCount > 0) Text(stringResource(if (bad) R.string.v2_err_page_number else R.string.v2_page_between, pageCount)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

/** Blocking "fix your input" message. */
@Composable
fun InvalidInputDialog(message: String, onDismiss: () -> Unit) = AlertDialog(
    onDismiss, confirmButton = { TextButton(onDismiss) { Text(stringResource(android.R.string.ok)) } },
    title = { Text(stringResource(R.string.v2_invalid_title)) }, text = { Text(message) },
)

/** Page 1 with a crop frame: drag any edge or corner. [m] = left, top, right, bottom margins as fractions (each 0..0.45). */
@Composable
fun CropPicker(file: File, m: List<Float>, onChange: (List<Float>) -> Unit) {
    val bmp by produceState<Bitmap?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { PdfPages(file).use { it.render(0, 720) } }.getOrNull() } }
    val b = bmp ?: return Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    val cur by rememberUpdatedState(m)
    val primary = MaterialTheme.colorScheme.primary
    Text(stringResource(R.string.v2_crop_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth().heightIn(max = 380.dp).wrapContentWidth().aspectRatio(b.width.toFloat() / b.height)) {
        Image(b.asImageBitmap(), null, Modifier.fillMaxSize())
        // Which edges a drag moves is decided where it starts: near a corner moves two edges, near an edge one, inside moves the frame.
        var grab by remember { mutableStateOf(BooleanArray(4)) }
        var live = m // the frame as of the last drag event: several events can arrive before [m] recomposes
        Canvas(Modifier.matchParentSize().pointerInput(Unit) {
            detectDragGestures(onDragStart = { o ->
                live = cur
                val (l, t, r, bt) = cur
                val x = o.x / size.width; val y = o.y / size.height; val tol = 0.08f
                grab = booleanArrayOf(abs(x - l) < tol, abs(y - t) < tol, abs(x - (1 - r)) < tol, abs(y - (1 - bt)) < tol)
            }) { c, d ->
                c.consume()
                val dx = d.x / size.width; val dy = d.y / size.height
                val (l, t, r, bt) = live
                fun clamp(v: Float) = v.coerceIn(0f, 0.45f)
                if (grab.none { it }) {
                    val mx = dx.coerceIn(-l, r); val my = dy.coerceIn(-t, bt)
                    live = listOf(clamp(l + mx), clamp(t + my), clamp(r - mx), clamp(bt - my))
                } else live = listOf(
                    if (grab[0]) clamp(l + dx) else l, if (grab[1]) clamp(t + dy) else t,
                    if (grab[2]) clamp(r - dx) else r, if (grab[3]) clamp(bt - dy) else bt,
                )
                onChange(live)
            }
        }) {
            val (l, t, r, bt) = m
            val tl = Offset(l * size.width, t * size.height); val br = Offset((1 - r) * size.width, (1 - bt) * size.height)
            val shade = Color.Black.copy(alpha = 0.45f)
            drawRect(shade, Offset.Zero, Size(size.width, tl.y))
            drawRect(shade, Offset(0f, br.y), Size(size.width, size.height - br.y))
            drawRect(shade, Offset(0f, tl.y), Size(tl.x, br.y - tl.y))
            drawRect(shade, Offset(br.x, tl.y), Size(size.width - br.x, br.y - tl.y))
            drawRect(primary, tl, Size(br.x - tl.x, br.y - tl.y), style = Stroke(2.dp.toPx()))
            val h = 7.dp.toPx()
            listOf(tl, Offset(br.x, tl.y), Offset(tl.x, br.y), br, Offset((tl.x + br.x) / 2, tl.y), Offset((tl.x + br.x) / 2, br.y), Offset(tl.x, (tl.y + br.y) / 2), Offset(br.x, (tl.y + br.y) / 2))
                .forEach { drawCircle(Color.White, h, it); drawCircle(primary, h, it, style = Stroke(2.dp.toPx())) }
        }
    }
    Text(stringResource(R.string.v2_crop_values, (m[0] * 100).toInt(), (m[1] * 100).toInt(), (m[2] * 100).toInt(), (m[3] * 100).toInt()), style = MaterialTheme.typography.bodySmall)
    TextButton({ onChange(listOf(0f, 0f, 0f, 0f)) }) { Text(stringResource(R.string.v2_reset)) }
}
