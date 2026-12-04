package com.utilityapps.pdfx.ui.scan

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.Ocr
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.ml.DocDetect
import com.utilityapps.pdfx.engine.ml.baseName
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

private enum class Mode { View, Crop, Filter, Draw }

/** A filter preview tile; [fx] null is Original (no filter). */
private class FxTile(val label: Int, val preview: androidx.compose.ui.graphics.ImageBitmap, val fx: DocDetect.Fx?)

/** Swipe through scanned pages and crop / rotate / filter each. Every edit writes a new file, so Undo just restores the previous one. */
@Composable
fun PageEditor(files: SnapshotStateList<File>, start: Int, onClose: () -> Unit, onRetake: ((Int) -> Unit)? = null, onDone: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(start.coerceIn(0, files.lastIndex)) { files.size }
    val prev = remember { mutableMapOf<File, File>() }
    // Each shown page remembers its unfiltered version and its one filter, so filters replace each other instead of stacking.
    val baseOf = remember { mutableMapOf<File, File>() }
    val fxOf = remember { androidx.compose.runtime.mutableStateMapOf<File, DocDetect.Fx>() }
    val draw = remember { DrawState(Brush.Pen) }
    var askText by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    // Right after a capture (review) the page opens in Crop: the photo as shot, with the detected page as an adjustable area.
    var mode by remember { mutableStateOf(if (onDone != null) Mode.Crop else Mode.View) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val page = pager.currentPage.coerceIn(0, files.lastIndex)

    /**
     * Off the main thread: apply [op] (null = none) to the page's unfiltered version, then put filter [fx] (null = Original) on top, and swap in the result.
     * [flat] instead edits the page as shown and makes that the new unfiltered version (drawing must keep its colours).
     */
    fun edit(fx: DocDetect.Fx? = fxOf[files[page]], flat: Boolean = false, op: ((Bitmap) -> Bitmap)?) {
        val i = page; val old = files[i]
        busy = true; failed = false
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    fun fresh() = File(old.parentFile, "${baseName(old)}_e${System.nanoTime()}.jpg")
                    fun apply(f: File, o: (Bitmap) -> Bitmap) = PdfEngine.loadImage(f).let { src ->
                        try { val b = o(src); fresh().also { out -> out.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }; b.recycle() } } finally { src.recycle() }
                    }
                    val from = if (flat) old else baseOf[old] ?: old
                    val base = if (op != null) apply(from, op) else from.copyTo(fresh()) // new file even for Original, so Undo history stays per file
                    base to (if (!flat && fx != null) apply(base) { DocDetect.filter(it, fx) } else base)
                }.getOrNull()
            }
            if (res != null && i in files.indices) {
                val (base, shown) = res
                prev[shown] = old; baseOf[shown] = base; if (!flat && fx != null) fxOf[shown] = fx
                files[i] = shown
            } else failed = true
            busy = false; mode = Mode.View
        }
    }

    /** Turn the current page so its text reads upright; a page that already does is left as it is (no new copy, no Undo step). */
    fun turnUpright() {
        val f = files[page]; busy = true
        scope.launch {
            val deg = withContext(Dispatchers.IO) { runCatching { PdfEngine.loadImage(f).let { b -> try { Ocr.uprightRotation(b) } finally { b.recycle() } } }.getOrDefault(0) }
            if (deg != 0 && files.getOrNull(page) == f) edit(op = { b -> Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true) }) else busy = false
        }
    }

    askText?.let { at -> TextPrompt({ t -> draw.marks += Mark(Brush.Text, draw.color, draw.size, listOf(at), t, draw.font); draw.select(draw.marks.lastIndex); askText = null }) { askText = null } }
    androidx.activity.compose.BackHandler(mode != Mode.View) { draw.clear(); mode = Mode.View }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(painterResource(R.drawable.ic_sv_back), stringResource(R.string.ui_back), tint = Color.White) }
                Text("${page + 1} / ${files.size}", Modifier.weight(1f), color = Color.White, textAlign = TextAlign.Center)
                // One Undo for everything, top right: the last stroke while drawing, otherwise the page's last edit.
                val canUndo = if (mode == Mode.Draw) draw.marks.isNotEmpty() else !busy && files[page] in prev
                if (mode != Mode.Crop) IconButton({ if (mode == Mode.Draw) draw.undo() else prev.remove(files[page])?.let { files[page] = it } }, enabled = canUndo) {
                    Icon(painterResource(R.drawable.ic_undo), stringResource(R.string.ed_undo), tint = if (canUndo) Color.White else Color.Gray)
                }
                if (mode != Mode.Crop && mode != Mode.Draw) TextButton(onDone ?: onClose) { Text(stringResource(R.string.ui_done), color = PdfxTheme.colors.primary) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (mode == Mode.Crop) {
                    CropView(files[page], { q -> edit(op = { Ocr.upright(DocDetect.warp(it, q)) }) }) { mode = Mode.View; turnUpright() }
                } else if (mode == Mode.Draw) {
                    val f = files[page]
                    val bmp by produceState<Bitmap?>(null, f) { value = withContext(Dispatchers.IO) { runCatching { PdfEngine.loadImage(f, 1600) }.getOrNull() } }
                    bmp?.let { DrawSurface(it, draw) { at -> askText = at } }
                } else HorizontalPager(pager, Modifier.fillMaxSize(), key = { files.getOrNull(it)?.path ?: it }) { i ->
                    val f = files.getOrNull(i)
                    val bmp by produceState<Bitmap?>(null, f) { value = f?.let { withContext(Dispatchers.IO) { runCatching { PdfEngine.loadImage(it, 1600) }.getOrNull() } } }
                    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit) }
                }
                if (busy) CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            if (failed) Text(stringResource(R.string.ed_failed), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
            if (mode == Mode.Filter) {
                // One tile per filter, each showing this page with it applied; Original is the photo as shot, kept at the page's first edit.
                val cur = files[page]; val base = baseOf[cur] ?: cur; val on = fxOf[cur]
                val tiles by produceState(emptyList<FxTile>(), base) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val small = PdfEngine.loadImage(base, 600)
                            listOf(FxTile(R.string.ed_original, small.asImageBitmap(), null)) +
                                listOf(DocDetect.Fx.Enhance to R.string.ed_enhance, DocDetect.Fx.Gray to R.string.ed_gray, DocDetect.Fx.BlackWhite to R.string.ed_bw)
                                    .map { (fx, label) -> FxTile(label, DocDetect.filter(small, fx).asImageBitmap(), fx) }
                        }.getOrDefault(emptyList())
                    }
                }
                Row(Modifier.fillMaxWidth().height(132.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    tiles.forEach { t ->
                        val sel = t.fx == on
                        Column(Modifier.clickable(enabled = !busy && !sel) { edit(fx = t.fx, op = null) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(t.preview, null, Modifier.size(72.dp, 96.dp).clip(RoundedCornerShape(8.dp))
                                .border(if (sel) 3.dp else 1.dp, if (sel) PdfxTheme.colors.primary else Color(0x55FFFFFF), RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                            Text(stringResource(t.label), color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
            if (mode == Mode.Draw) DrawToolbar(draw, { draw.clear(); mode = Mode.View }) { val m = draw.marks.toList(); draw.clear(); edit(flat = true, op = { bake(it, m) }) }
            else if (mode != Mode.Crop) Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Capture review only: back to the camera for the next page, or redo this one.
                if (onDone != null) ToolButton(R.drawable.ic_fs_add, R.string.ed_add_page, !busy, onClose)
                onRetake?.let { ToolButton(R.drawable.ic_camera, R.string.ui_retake, !busy) { it(page) } }
                ToolButton(R.drawable.ic_crop, R.string.ed_crop, !busy) { mode = Mode.Crop }
                ToolButton(R.drawable.ic_rotate, R.string.ed_rotate, !busy) { edit(op = { b -> Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true) }) }
                ToolButton(R.drawable.ic_fs_tune, R.string.ed_filter, !busy) { mode = if (mode == Mode.Filter) Mode.View else Mode.Filter }
                ToolButton(R.drawable.ic_annotate, R.string.ed_draw, !busy) { draw.brush = Brush.Pen; mode = Mode.Draw }
                ToolButton(R.drawable.ic_add_text, R.string.ed_text, !busy) { draw.brush = Brush.Text; mode = Mode.Draw }
            }
        }
    }
}

@Composable
private fun ToolButton(icon: Int, label: Int, enabled: Boolean, onClick: () -> Unit) =
    TextButton(onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(icon), null, tint = if (enabled) Color.White else Color.Gray)
            Text(stringResource(label), color = if (enabled) Color.White else Color.Gray, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }

/** The photo with four draggable corner dots, starting at the detected page (or an inset box if none was found). */
@Composable
private fun CropView(file: File, onApply: (List<PointF>) -> Unit, onCancel: () -> Unit) {
    val primary = PdfxTheme.colors.primary
    val bmp by produceState<Bitmap?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { PdfEngine.loadImage(file, 1600) }.getOrNull() } }
    var q by remember(file) { mutableStateOf<List<PointF>?>(null) }
    LaunchedEffect(bmp) {
        val b = bmp ?: return@LaunchedEffect
        q = withContext(Dispatchers.IO) { DocDetect.detect(b) } ?: listOf(PointF(.1f, .1f), PointF(.9f, .1f), PointF(.9f, .9f), PointF(.1f, .9f))
    }
    val b = bmp; val pts = q
    Column(Modifier.fillMaxSize()) {
        Text(stringResource(R.string.ed_crop_hint), Modifier.fillMaxWidth().padding(8.dp), color = Color.White, textAlign = TextAlign.Center)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (b != null && pts != null) {
                val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
                val k = minOf(wPx / b.width, hPx / b.height)
                val iw = b.width * k; val ih = b.height * k; val ox = (wPx - iw) / 2; val oy = (hPx - ih) / 2
                Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                Canvas(Modifier.fillMaxSize().pointerInput(b) {
                    var drag = -1
                    detectDragGestures(
                        onDragStart = { o -> val cur = q!!; drag = cur.indices.minBy { hypot(cur[it].x * iw + ox - o.x, cur[it].y * ih + oy - o.y) } },
                        onDragEnd = { drag = -1 }, onDragCancel = { drag = -1 },
                    ) { change, d ->
                        change.consume()
                        val i = drag.takeIf { it >= 0 } ?: return@detectDragGestures
                        q = q!!.toMutableList().also { l -> l[i] = PointF((l[i].x + d.x / iw).coerceIn(0f, 1f), (l[i].y + d.y / ih).coerceIn(0f, 1f)) }
                    }
                }) {
                    val c = pts.map { Offset(it.x * iw + ox, it.y * ih + oy) }
                    drawPath(Path().apply { c.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }, primary, style = Stroke(3.dp.toPx()))
                    c.forEach { drawCircle(Color.White, 12.dp.toPx(), it); drawCircle(primary, 9.dp.toPx(), it) }
                }
            } else CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
        EditorActions(R.string.ui_done, pts != null, onCancel) { pts?.let { onApply(DocDetect.order(it)) } }
    }
}
