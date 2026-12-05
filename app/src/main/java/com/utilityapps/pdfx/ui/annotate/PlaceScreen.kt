package com.utilityapps.pdfx.ui.annotate

import com.utilityapps.pdfx.ui.components.GradientButton
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.edit.EditEngine
import com.utilityapps.pdfx.engine.edit.NRect
import com.utilityapps.pdfx.engine.edit.SignatureStore
import com.utilityapps.pdfx.files.copyToCache
import com.utilityapps.pdfx.files.newOutDir
import com.utilityapps.pdfx.ui.SignaturePad
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.renderSignature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class PlaceMode(val title: Int) {
    Image(R.string.place_image), Shape(R.string.place_shape), Stamp(R.string.place_stamp),
}

private val STAMPS = listOf("APPROVED", "PAID", "DRAFT", "CONFIDENTIAL")

/** Placed item, in page fractions: centre, size, and clockwise rotation in degrees. */
private data class Box(val cx: Float, val cy: Float, val w: Float, val h: Float, val angle: Float = 0f) {
    fun rect() = NRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
}

/** What a drag on the box changes: move, rotate, or resize; for resize, sx/sy are the side being pulled (-1, 0, 1). */
private sealed interface Grab {
    data object Move : Grab
    data class Rotate(val startAngle: Float, val startPointer: Float) : Grab
    data class Resize(val sx: Int, val sy: Int) : Grab
    data object New : Grab
}

private const val HANDLE_DP = 22f // drawn handle size
private const val KNOB = 0.035f // rotate knob sits this far (page heights) out from the top-right corner, both ways
private const val TOL = 0.045f // touch radius of a handle, in page heights

/** G8 image/logo/watermark/signature, G9 shapes, G10 stamps: pick options, place a box on the page, then move, resize or turn it. */
@Composable
fun PlaceScreen(input: File, mode: PlaceMode, onDone: (File) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdf = rememberPdfPages(input)
    val store = remember { SignatureStore(ctx) }
    var saved by remember { mutableStateOf(store.list()) }
    var page by remember { mutableStateOf(0) }
    var box by remember { mutableStateOf<Box?>(null) }
    var grab by remember { mutableStateOf<Grab?>(null) }
    var newStart by remember { mutableStateOf(Offset.Zero) }
    var pageAspect by remember { mutableStateOf(0.7f) } // width / height of the page on screen, for square handles
    var color by remember { mutableStateOf(Palette[1]) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    val previewImg = remember(image) { image?.asImageBitmap() }
    var opacity by remember { mutableStateOf(1f) }
    var allPages by remember { mutableStateOf(false) }
    var signing by remember { mutableStateOf(false) }
    var shape by remember { mutableStateOf(EditEngine.Shape.Rect) }
    var stampIdx by remember { mutableStateOf(0) } // 0..3 presets, 4 date, 5 custom
    var custom by remember { mutableStateOf("") }
    val rotateIcon = rememberVectorPainter(ImageVector.vectorResource(R.drawable.ic_v2_rotate))
    val primary = MaterialTheme.colorScheme.primary

    /** A box that fits [aspect] (w/h in pixels) at about 40% of the page width, centred on [at]. */
    fun defaultBox(aspect: Float, at: Offset = Offset(0.5f, 0.5f)): Box {
        val w = 0.4f; val h = (w * pageAspect / aspect).coerceAtMost(0.5f)
        return Box(at.x, at.y, w, h)
    }
    fun useImage(b: Bitmap) { image = b; box = box?.let { it.copy(h = it.w * pageAspect * b.height / b.width) } ?: defaultBox(b.width.toFloat() / b.height) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.runEdit({ busy = it }, { error = it }) { val b = PdfEngine.loadImage(ctx.copyToCache(uri), 1600); withContext(Dispatchers.Main) { useImage(b) } }
    }
    val stampText = when { stampIdx < 4 -> STAMPS[stampIdx]; stampIdx == 4 -> DateFormat.getDateInstance().format(Date()); else -> custom }
    val isLine = mode == PlaceMode.Shape && (shape == EditEngine.Shape.Line || shape == EditEngine.Shape.Arrow)
    val ready = box != null && when (mode) {
        PlaceMode.Image -> image != null
        PlaceMode.Stamp -> stampText.isNotBlank()
        else -> true
    }

    EditScaffold(stringResource(mode.title), onBack) {
        when (mode) {
            PlaceMode.Image -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                previewImg?.let { Image(it, stringResource(R.string.place_choose_image), Modifier.size(44.dp).border(2.dp, primary, RoundedCornerShape(8.dp)).padding(4.dp)) }
                OutlinedButton({ pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.heightIn(min = 44.dp)) { Text(stringResource(R.string.place_choose_image)) }
                OutlinedButton({ signing = true }, Modifier.heightIn(min = 44.dp)) { Text(stringResource(R.string.place_draw_signature)) }
            }
            PlaceMode.Shape -> {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditEngine.Shape.entries.forEach { s -> FilterChip(shape == s, { shape = s; box = box?.let { b -> if (s == EditEngine.Shape.Line || s == EditEngine.Shape.Arrow) b.copy(h = 0.04f) else b } }, { Text(stringResource(shapeLabel(s))) }) }
                }
                ColorRow(color, Modifier.horizontalScroll(rememberScrollState()), dot = 28.dp) { color = it }
            }
            PlaceMode.Stamp -> {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (STAMPS + stringResource(R.string.place_date) + stringResource(R.string.place_custom)).forEachIndexed { i, s -> FilterChip(stampIdx == i, { stampIdx = i }, { Text(s) }) }
                }
                if (stampIdx == 5) OutlinedTextField(custom, { custom = it }, label = { Text(stringResource(R.string.place_stamp_text)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ColorRow(color, Modifier.horizontalScroll(rememberScrollState()), dot = 28.dp) { color = it }
            }
        }
        Text(stringResource(if (box == null) R.string.v2_place_hint_new else R.string.v2_place_hint_edit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val p = pdf
        if (p == null) Text(stringResource(R.string.edit_loading)) else {
            PageCanvas(
                p, page, onPage = { page = it.coerceIn(0, p.count - 1) },
                onTap = { at -> if (box == null) box = if (mode == PlaceMode.Image) image?.let { defaultBox(it.width.toFloat() / it.height, at) } ?: defaultBox(1.5f, at) else if (isLine) Box(at.x, at.y, 0.4f, 0.04f) else defaultBox(2.5f, at) },
                onDragStart = { at ->
                    newStart = at
                    grab = box?.let { hit(it, at, pageAspect) } ?: Grab.New
                    if (grab is Grab.New) box = Box(at.x, at.y, 0f, 0f)
                },
                onDrag = { at ->
                    val b = box
                    when (val g = grab) {
                        Grab.New -> box = Box((newStart.x + at.x) / 2, (newStart.y + at.y) / 2, abs(at.x - newStart.x), if (isLine) 0.04f else abs(at.y - newStart.y))
                        Grab.Move -> if (b != null) { box = b.copy(cx = (b.cx + at.x - newStart.x).coerceIn(0f, 1f), cy = (b.cy + at.y - newStart.y).coerceIn(0f, 1f)); newStart = at }
                        is Grab.Rotate -> if (b != null) box = b.copy(angle = snap(g.startAngle + pointerAngle(b, at, pageAspect) - g.startPointer))
                        is Grab.Resize -> if (b != null) box = resize(b, g, at, pageAspect)
                        null -> Unit
                    }
                },
                onDragEnd = {
                    grab = null
                    box?.let { if (it.w < 0.02f || (!isLine && it.h < 0.01f)) box = null } // a stray tap-drag leaves nothing behind
                },
                overlay = {
                    pageAspect = size.width / size.height
                    box?.let { drawBox(it, mode, isLine, shape, Color(color), previewImg, opacity, stampText, primary, rotateIcon) }
                },
            )
        }
        if (mode == PlaceMode.Image) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.place_opacity), style = MaterialTheme.typography.bodySmall)
                Slider(opacity, { opacity = it }, Modifier.weight(1f).heightIn(max = 32.dp), valueRange = 0.1f..1f)
                Text(stringResource(R.string.v2_every_page), style = MaterialTheme.typography.bodySmall)
                Switch(allPages, { allPages = it })
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        GradientButton(
            onClick = {
                val b = box ?: return@GradientButton
                scope.runEdit({ busy = it }, { error = it }) {
                    val out = File(ctx.newOutDir(), input.nameWithoutExtension + when (mode) { PlaceMode.Image -> "_image"; PlaceMode.Shape -> "_shapes"; PlaceMode.Stamp -> "_stamped" } + ".pdf")
                    val n = page + 1
                    when (mode) {
                        PlaceMode.Image -> EditEngine.addImage(input, out, image!!, if (allPages) (1..(pdf?.count ?: 1)).toList() else listOf(n), b.rect(), opacity, b.angle)
                        PlaceMode.Shape -> EditEngine.addShape(input, out, n, shape, b.rect(), color, angle = b.angle)
                        PlaceMode.Stamp -> EditEngine.addStamp(input, out, n, stampText, b.rect(), color, b.angle)
                    }
                    withContext(Dispatchers.Main) { onDone(out) }
                }
            },
            enabled = ready && !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(if (busy) R.string.edit_working else R.string.edit_save)) }
    }

    if (signing) {
        val strokes = remember { mutableStateListOf<List<Offset>>() }
        PdfxSheet({ signing = false }, stringResource(R.string.place_draw_signature), closable = true) {
            Text(stringResource(R.string.ui_sign_below), style = MaterialTheme.typography.bodyMedium)
            SignaturePad(strokes)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                OutlinedButton({ strokes.clear() }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_clear)) }
                PrimaryButton(stringResource(R.string.v2_use_signature), {
                    if (strokes.isNotEmpty()) { val b = renderSignature(strokes.toList()); store.save(b); saved = store.list(); useImage(b); signing = false }
                }, Modifier.weight(1f), enabled = strokes.isNotEmpty())
            }
            if (saved.isNotEmpty()) {
                Text(stringResource(R.string.place_saved_signature), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    saved.forEach { f ->
                        val b = remember(f) { store.load(f) }
                        if (b != null) Image(b.asImageBitmap(), stringResource(R.string.place_saved_signature), Modifier.width(120.dp).heightIn(max = 48.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).clickable { useImage(b); signing = false }.padding(4.dp))
                    }
                }
            }
        }
    }
}

private fun shapeLabel(s: EditEngine.Shape) = when (s) {
    EditEngine.Shape.Rect -> R.string.v2_shape_rect; EditEngine.Shape.Ellipse -> R.string.v2_shape_ellipse
    EditEngine.Shape.Line -> R.string.v2_shape_line; EditEngine.Shape.Arrow -> R.string.v2_shape_arrow
}

private fun snap(a: Float): Float { val n = ((a % 360) + 360) % 360; val r = Math.round(n / 90f) * 90f; return if (abs(n - r) < 4f) r % 360 else n }

/** Pointer angle around the box centre in degrees, measured in an undistorted (square) frame. */
private fun pointerAngle(b: Box, at: Offset, aspect: Float) = Math.toDegrees(atan2(((at.y - b.cy)).toDouble(), ((at.x - b.cx) * aspect).toDouble())).toFloat()

/**
 * Box-local point: undistort to a frame where x and y share a unit (page height), then undo the box rotation.
 * Returned in the same units, so half-width is w*aspect/2 and half-height h/2.
 */
private fun local(b: Box, at: Offset, aspect: Float): Offset {
    val dx = (at.x - b.cx) * aspect; val dy = at.y - b.cy
    val r = Math.toRadians(-b.angle.toDouble())
    return Offset((dx * cos(r) - dy * sin(r)).toFloat(), (dx * sin(r) + dy * cos(r)).toFloat())
}

private fun hit(b: Box, at: Offset, aspect: Float): Grab? {
    val q = local(b, at, aspect)
    val hw = b.w * aspect / 2; val hh = b.h / 2
    val tol = TOL
    val rot = Offset(hw + KNOB, -hh - KNOB)
    if (hypot(q.x - rot.x, q.y - rot.y) < tol) return Grab.Rotate(b.angle, pointerAngle(b, at, aspect))
    for (sx in -1..1) for (sy in -1..1) {
        if (sx == 0 && sy == 0) continue
        if (hypot(q.x - sx * hw, q.y - sy * hh) < tol) return Grab.Resize(sx, sy)
    }
    if (abs(q.x) <= hw + tol / 2 && abs(q.y) <= hh + tol / 2) return Grab.Move
    return null
}

/** Pulls side(s) [g] to the pointer while the opposite side stays put. */
private fun resize(b: Box, g: Grab.Resize, at: Offset, aspect: Float): Box {
    val q = local(b, at, aspect)
    val hw = b.w * aspect / 2; val hh = b.h / 2
    val fx = -g.sx * hw; val fy = -g.sy * hh // fixed opposite side, local
    val nw = if (g.sx != 0) abs(q.x - fx).coerceAtLeast(0.03f) else hw * 2
    val nh = if (g.sy != 0) abs(q.y - fy).coerceAtLeast(0.02f) else hh * 2
    val lcx = if (g.sx != 0) fx + g.sx * nw / 2 else 0f
    val lcy = if (g.sy != 0) fy + g.sy * nh / 2 else 0f
    val r = Math.toRadians(b.angle.toDouble())
    val wx = (lcx * cos(r) - lcy * sin(r)).toFloat(); val wy = (lcx * sin(r) + lcy * cos(r)).toFloat()
    return b.copy(cx = b.cx + wx / aspect, cy = b.cy + wy, w = nw / aspect, h = nh)
}

private fun DrawScope.drawBox(
    b: Box, mode: PlaceMode, isLine: Boolean, shape: EditEngine.Shape, color: Color, img: androidx.compose.ui.graphics.ImageBitmap?, opacity: Float,
    stamp: String, accent: Color, rotateIcon: androidx.compose.ui.graphics.painter.Painter,
) {
    val c = Offset(b.cx * size.width, b.cy * size.height)
    val w = b.w * size.width; val h = b.h * size.height
    val tl = Offset(c.x - w / 2, c.y - h / 2)
    val handle = HANDLE_DP / 2 * density
    rotate(b.angle, c) {
        when (mode) {
            PlaceMode.Image -> img?.let { drawImage(it, dstOffset = androidx.compose.ui.unit.IntOffset(tl.x.toInt(), tl.y.toInt()), dstSize = androidx.compose.ui.unit.IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)), alpha = opacity) }
            PlaceMode.Shape -> when {
                isLine -> {
                    drawLine(color, Offset(tl.x, c.y), Offset(tl.x + w, c.y), 3.dp.toPx())
                    if (shape == EditEngine.Shape.Arrow) { val l = 12.dp.toPx(); for (s in listOf(-1, 1)) drawLine(color, Offset(tl.x + w, c.y), Offset(tl.x + w - l * cos(0.45f), c.y + s * l * sin(0.45f)), 3.dp.toPx()) }
                }
                shape == EditEngine.Shape.Ellipse -> drawOval(color, tl, Size(w, h), style = Stroke(2.dp.toPx()))
                else -> drawRect(color, tl, Size(w, h), style = Stroke(2.dp.toPx()))
            }
            PlaceMode.Stamp -> {
                drawRect(color, tl, Size(w, h), style = Stroke(2.dp.toPx()))
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt()); typeface = android.graphics.Typeface.DEFAULT_BOLD; textSize = 1f }
                val ts = minOf(h * 0.6f, w * 0.9f / paint.measureText(stamp).coerceAtLeast(0.01f)); paint.textSize = ts
                drawContext.canvas.nativeCanvas.drawText(stamp, c.x - paint.measureText(stamp) / 2, c.y + ts * 0.35f, paint)
            }
        }
        // Selection frame, side bars, corner dots and the rotate knob.
        drawRect(accent, tl, Size(w, h), style = Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
        val bar = 5.dp.toPx(); val barLen = 18.dp.toPx()
        if (!isLine) {
            listOf(Offset(c.x, tl.y), Offset(c.x, tl.y + h)).forEach { drawRoundRect(Color.White, Offset(it.x - barLen / 2, it.y - bar / 2), Size(barLen, bar), androidx.compose.ui.geometry.CornerRadius(bar)); drawRoundRect(accent, Offset(it.x - barLen / 2, it.y - bar / 2), Size(barLen, bar), androidx.compose.ui.geometry.CornerRadius(bar), style = Stroke(1.5.dp.toPx())) }
        }
        listOf(Offset(tl.x, c.y), Offset(tl.x + w, c.y)).forEach { drawRoundRect(Color.White, Offset(it.x - bar / 2, it.y - barLen / 2), Size(bar, barLen), androidx.compose.ui.geometry.CornerRadius(bar)); drawRoundRect(accent, Offset(it.x - bar / 2, it.y - barLen / 2), Size(bar, barLen), androidx.compose.ui.geometry.CornerRadius(bar), style = Stroke(1.5.dp.toPx())) }
        if (!isLine) listOf(tl, Offset(tl.x, tl.y + h), Offset(tl.x + w, tl.y + h)).forEach { drawCircle(Color.White, handle * 0.55f, it); drawCircle(accent, handle * 0.55f, it, style = Stroke(1.5.dp.toPx())) }
        val knob = Offset(tl.x + w + KNOB * size.height, tl.y - KNOB * size.height)
        drawCircle(accent, handle * 0.75f, knob)
        translate(knob.x - handle * 0.45f, knob.y - handle * 0.45f) { with(rotateIcon) { draw(Size(handle * 0.9f, handle * 0.9f), colorFilter = ColorFilter.tint(Color.White)) } }
    }
}
