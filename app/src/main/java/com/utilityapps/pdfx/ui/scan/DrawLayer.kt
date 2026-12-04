package com.utilityapps.pdfx.ui.scan

import android.graphics.Bitmap
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.ui.graphics.Brush as Gradient

/** Pen = solid ink, Marker = wide translucent highlighter, Dashed = dashed line, Text = tap to place a label. */
enum class Brush(val label: Int) { Pen(R.string.ed_pen), Marker(R.string.ed_marker), Dashed(R.string.ed_dashed), Text(R.string.ed_text) }

/** Label fonts: system families only, so nothing is bundled. */
enum class Font(val label: Int, val face: Typeface) {
    Sans(R.string.ed_font_sans, Typeface.SANS_SERIF),
    Serif(R.string.ed_font_serif, Typeface.SERIF),
    Mono(R.string.ed_font_mono, Typeface.MONOSPACE),
    Bold(R.string.ed_font_bold, Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)),
    Script(R.string.ed_font_script, Typeface.create("cursive", Typeface.NORMAL)),
}

/**
 * One stroke or label in page coordinates (0..1), so it bakes at any resolution. [size] is a fraction of the page width.
 * A label's single point is its centre; [rotation] is degrees clockwise about it.
 */
data class Mark(val brush: Brush, val color: Color, val size: Float, val points: List<Offset>, val text: String = "", val font: Font = Font.Sans, val rotation: Float = 0f)

private val Swatches = listOf(Color.Black, Color.White, Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047), Color(0xFFFDD835), Color(0xFFFB8C00), Color(0xFF8E24AA))
private const val TEXT_SCALE = 3f // a label is this many times the brush size tall
private const val MIN_SIZE = .002f
private const val MAX_SIZE = .03f

/** Draw state owned by the page editor so the top-bar Undo can pop marks. [selected] is the label being moved / resized / rotated, or -1. */
class DrawState(brush: Brush) {
    val marks = mutableStateListOf<Mark>()
    var brush by mutableStateOf(brush)
    var color by mutableStateOf(Color(0xFFE53935))
    var size by mutableStateOf(.008f)
    var font by mutableStateOf(Font.Sans)
    var selected by mutableIntStateOf(-1)

    val label: Mark? get() = marks.getOrNull(selected)?.takeIf { it.brush == Brush.Text }
    /** Changes the selected label, if any. */
    fun edit(f: (Mark) -> Mark) { if (label != null) marks[selected] = f(marks[selected]) }
    fun select(i: Int) { selected = i; label?.let { color = it.color; size = it.size; font = it.font } }
    fun undo() { if (marks.isNotEmpty()) marks.removeAt(marks.lastIndex); if (selected !in marks.indices) selected = -1 }
    fun clear() { marks.clear(); selected = -1 }
}

private fun alphaOf(b: Brush) = if (b == Brush.Marker) .4f else 1f
private fun widthOf(m: Mark) = if (m.brush == Brush.Marker) m.size * 3 else m.size
private fun labelPaint(m: Mark, pageW: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = m.color.toArgb(); textSize = m.size * TEXT_SCALE * pageW; typeface = m.font.face; textAlign = Paint.Align.CENTER
}

/** Half width and half height of label [m]'s selection box, padding included. */
private fun halfBox(m: Mark, pageW: Float): Offset {
    val p = labelPaint(m, pageW); val fm = p.fontMetrics; val pad = p.textSize * .2f
    return Offset(p.measureText(m.text) / 2 + pad, (fm.descent - fm.ascent) / 2 + pad)
}

/** Label-frame point ([lx], [ly] from the centre) to screen, through the label's rotation about [c]. */
private fun turn(c: Offset, deg: Float, lx: Float, ly: Float): Offset {
    val a = Math.toRadians(deg.toDouble()); val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
    return Offset(c.x + lx * ca - ly * sa, c.y + lx * sa + ly * ca)
}

/** Draws label [m] centred on (x, y) and rotated; [box] adds the selection outline and a stem up to the rotate handle [stem] px above it (screen only). */
private fun drawLabel(c: android.graphics.Canvas, m: Mark, x: Float, y: Float, pageW: Float, box: Int? = null, stem: Float = 0f) {
    val p = labelPaint(m, pageW); val fm = p.fontMetrics
    c.save(); c.rotate(m.rotation, x, y)
    c.drawText(m.text, x, y - (fm.ascent + fm.descent) / 2, p)
    if (box != null) {
        val h = halfBox(m, pageW); val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = box }
        c.drawLine(x, y - h.y, x, y - h.y - stem, line)
        c.drawRect(x - h.x, y - h.y, x + h.x, y + h.y, line.apply { pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f) })
    }
    c.restore()
}

/** True if screen point [t] is on label [m] centred at [c] (tested in the label's own, unrotated frame, with a finger-sized margin). */
private fun hits(m: Mark, c: Offset, t: Offset, pageW: Float, slop: Float): Boolean {
    val p = labelPaint(m, pageW); val fm = p.fontMetrics
    val a = Math.toRadians(-m.rotation.toDouble()); val dx = t.x - c.x; val dy = t.y - c.y
    val lx = dx * cos(a) - dy * sin(a); val ly = dx * sin(a) + dy * cos(a)
    return abs(lx) <= p.measureText(m.text) / 2 + slop && abs(ly) <= (fm.descent - fm.ascent) / 2 + slop
}

/**
 * The page with the marks on top. Brushes: drag draws. Text: tap a label to select it (then drag moves, pinch resizes and rotates),
 * tap empty space to deselect, or to place a new label when nothing is selected (via [onTextAt]).
 */
@Composable
fun DrawSurface(bmp: Bitmap, st: DrawState, onTextAt: (Offset) -> Unit) {
    val live = remember { mutableStateListOf<Offset>() }
    val boxColor = PdfxTheme.colors.primary.toArgb()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val k = minOf(wPx / bmp.width, hPx / bmp.height)
        val iw = bmp.width * k; val ih = bmp.height * k; val ox = (wPx - iw) / 2; val oy = (hPx - ih) / 2
        fun norm(o: Offset) = Offset(((o.x - ox) / iw).coerceIn(0f, 1f), ((o.y - oy) / ih).coerceIn(0f, 1f))
        fun px(p: Offset) = Offset(ox + p.x * iw, oy + p.y * ih)
        fun labelAt(t: Offset, slop: Float) = st.marks.indices.reversed().firstOrNull { st.marks[it].brush == Brush.Text && hits(st.marks[it], px(st.marks[it].points[0]), t, iw, slop) } ?: -1
        Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        val input = if (st.brush == Brush.Text) Modifier
            .pointerInput(iw, ih) {
                detectTapGestures { t ->
                    val i = labelAt(t, 16.dp.toPx())
                    when { i >= 0 -> st.select(i); st.selected >= 0 -> st.selected = -1; else -> onTextAt(norm(t)) }
                }
            }
            .pointerInput(iw, ih) {
                detectTransformGestures { centroid, pan, zoom, rot ->
                    if (st.label == null) st.select(labelAt(centroid, 16.dp.toPx()))
                    st.edit { m ->
                        val c = m.points[0]
                        m.copy(points = listOf(Offset((c.x + pan.x / iw).coerceIn(0f, 1f), (c.y + pan.y / ih).coerceIn(0f, 1f))),
                            size = (m.size * zoom).coerceIn(MIN_SIZE, MAX_SIZE * 3), rotation = m.rotation + rot)
                    }
                    st.label?.let { st.size = it.size }
                }
            }
        else Modifier.pointerInput(iw, ih) {
            detectDragGestures(
                onDragStart = { live.clear(); live += norm(it) },
                onDragEnd = { if (live.size > 1) st.marks += Mark(st.brush, st.color, st.size, live.toList()); live.clear() },
                onDragCancel = { live.clear() },
            ) { ch, _ -> ch.consume(); live += norm(ch.position) }
        }
        Canvas(Modifier.fillMaxSize().then(input)) {
            val all = st.marks + if (live.size > 1) listOf(Mark(st.brush, st.color, st.size, live.toList())) else emptyList()
            all.forEachIndexed { i, m ->
                if (m.brush == Brush.Text) px(m.points[0]).let { drawLabel(drawContext.canvas.nativeCanvas, m, it.x, it.y, iw, boxColor.takeIf { i == st.selected }, STEM.toPx()) }
                else drawPath(
                    Path().apply { m.points.forEachIndexed { j, p -> px(p).let { if (j == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } },
                    m.color.copy(alpha = alphaOf(m.brush)),
                    style = Stroke(widthOf(m) * iw, cap = if (m.brush == Brush.Marker) StrokeCap.Butt else StrokeCap.Round, join = StrokeJoin.Round,
                        pathEffect = if (m.brush == Brush.Dashed) PathEffect.dashPathEffect(floatArrayOf(widthOf(m) * iw * 3, widthOf(m) * iw * 2)) else null),
                )
            }
        }
        // Handles on the selected label: hold the top one to rotate, the corner one to resize.
        st.label?.let { m ->
            val c = px(m.points[0]); val h = halfBox(m, iw); val stem = with(LocalDensity.current) { STEM.toPx() }
            var size0 by remember { mutableStateOf(0f) }
            Handle(R.drawable.ic_rotate, R.string.ed_rotate, turn(c, m.rotation, 0f, -h.y - stem), iw to ih, {}) { _, now ->
                val cc = st.label?.let { px(it.points[0]) } ?: return@Handle
                st.edit { it.copy(rotation = Math.toDegrees(kotlin.math.atan2((now.y - cc.y).toDouble(), (now.x - cc.x).toDouble())).toFloat() + 90f) }
            }
            Handle(R.drawable.ic_resize, R.string.ed_size, turn(c, m.rotation, h.x, h.y), iw to ih, { size0 = st.label?.size ?: 0f }) { start, now ->
                val cc = st.label?.let { px(it.points[0]) } ?: return@Handle
                val d0 = (start - cc).getDistance().coerceAtLeast(1f)
                st.edit { it.copy(size = (size0 * (now - cc).getDistance() / d0).coerceIn(MIN_SIZE, MAX_SIZE * 3)) }
                st.label?.let { st.size = it.size }
            }
        }
    }
}

private val STEM = 28.dp

/** A round grab handle centred on [at]; [onDrag] gets where the drag started and where the finger is now, in the parent's pixels. */
@Composable
private fun Handle(icon: Int, desc: Int, at: Offset, key: Any, onStart: () -> Unit, onDrag: (start: Offset, now: Offset) -> Unit) {
    val pos by rememberUpdatedState(at)
    Box(
        Modifier.offset { IntOffset((pos.x - HANDLE.toPx() / 2).roundToInt(), (pos.y - HANDLE.toPx() / 2).roundToInt()) }.size(HANDLE)
            .clip(CircleShape).background(PdfxTheme.colors.primary).border(2.dp, Color.White, CircleShape)
            .pointerInput(key) {
                var start = Offset.Zero; var now = Offset.Zero
                detectDragGestures(onDragStart = { start = pos; now = pos; onStart() }) { ch, d -> ch.consume(); now += d; onDrag(start, now) }
            },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), stringResource(desc), Modifier.size(18.dp), tint = Color.White) }
}

private val HANDLE = 36.dp

/** Returns a new bitmap with [marks] painted on [src]; same maths as [DrawSurface] at full resolution. */
fun bake(src: Bitmap, marks: List<Mark>): Bitmap {
    val out = src.copy(Bitmap.Config.ARGB_8888, true)
    val c = android.graphics.Canvas(out); val w = out.width.toFloat(); val h = out.height.toFloat()
    marks.forEach { m ->
        if (m.brush == Brush.Text) { drawLabel(c, m, m.points[0].x * w, m.points[0].y * h, w); return@forEach }
        val sw = widthOf(m) * w
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = m.color.copy(alpha = alphaOf(m.brush)).toArgb(); style = Paint.Style.STROKE; strokeWidth = sw; strokeJoin = Paint.Join.ROUND
            strokeCap = if (m.brush == Brush.Marker) Paint.Cap.BUTT else Paint.Cap.ROUND
            if (m.brush == Brush.Dashed) pathEffect = DashPathEffect(floatArrayOf(sw * 3, sw * 2), 0f)
        }
        c.drawPath(android.graphics.Path().apply { m.points.forEachIndexed { i, o -> if (i == 0) moveTo(o.x * w, o.y * h) else lineTo(o.x * w, o.y * h) } }, p)
    }
    return out
}

/** Slider tinted with the ink colour; near-black ink shows as dark grey so the thumb stays visible on the black editor. */
@Composable
private fun InkSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, ink: Color, modifier: Modifier = Modifier) {
    val c = if (ink.luminance() < .08f) Color(0xFF757575) else ink
    Slider(value, onChange, modifier, valueRange = range,
        colors = SliderDefaults.colors(thumbColor = c, activeTrackColor = c, inactiveTrackColor = c.copy(alpha = .3f), activeTickColor = c, inactiveTickColor = c))
}

/** Brush chips, fonts (Text), colour swatches plus a custom hue, size and (selected label) rotation, Cancel / Apply. Changes also apply to the selected label. */
@Composable
fun DrawToolbar(st: DrawState, onCancel: () -> Unit, onApply: () -> Unit) {
    var custom by remember { mutableStateOf(false) }
    var hue by remember { mutableStateOf(200f) }
    val primary = PdfxTheme.colors.primary
    val chip = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedContainerColor = primary, selectedLabelColor = Color.White)
    fun ink(c: Color) { st.color = c; st.edit { it.copy(color = c) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Brush.entries.forEach { b -> FilterChip(st.brush == b, { st.brush = b; if (b != Brush.Text) st.selected = -1 }, { Text(stringResource(b.label)) }, colors = chip) }
        }
        if (st.brush == Brush.Text) {
            Text(stringResource(R.string.ed_text_hint), color = Color(0xB3FFFFFF), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Font.entries.forEach { f ->
                    FilterChip(st.font == f, { st.font = f; st.edit { it.copy(font = f) } }, { Text(stringResource(f.label), fontFamily = FontFamily(f.face)) }, colors = chip)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Swatches.forEach { c -> Dot(c, st.color == c && !custom) { ink(c); custom = false } }
            Box(Modifier.size(30.dp).clip(CircleShape).background(Gradient.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                .border(if (custom) 3.dp else 1.dp, Color.White, CircleShape).clickable { custom = true; ink(Color.hsv(hue, .9f, .9f)) })
        }
        if (custom) InkSlider(hue, { hue = it; ink(Color.hsv(it, .9f, .9f)) }, 0f..359f, st.color)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ed_size), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
            InkSlider(st.size.coerceIn(MIN_SIZE, MAX_SIZE), { v -> st.size = v; st.edit { it.copy(size = v) } }, MIN_SIZE..MAX_SIZE, st.color, Modifier.weight(1f).padding(horizontal = 8.dp))
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) { Box(Modifier.size((4 + st.size * 900).dp.coerceAtMost(30.dp)).clip(CircleShape).background(st.color).border(1.dp, Color(0x55FFFFFF), CircleShape)) }
        }
        st.label?.let { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ed_rotate), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                InkSlider(((m.rotation + 540f) % 360f) - 180f, { v -> st.edit { it.copy(rotation = v) } }, -180f..180f, st.color, Modifier.weight(1f).padding(horizontal = 8.dp))
                Text("${(((m.rotation + 540f) % 360f) - 180f).toInt()}°", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(40.dp))
            }
        }
        EditorActions(R.string.ed_apply, st.marks.isNotEmpty(), onCancel, onApply)
    }
}

@Composable
private fun Dot(c: Color, selected: Boolean, onClick: () -> Unit) =
    Box(Modifier.size(30.dp).clip(CircleShape).background(c).border(if (selected) 3.dp else 1.dp, if (selected) PdfxTheme.colors.primary else Color(0x88FFFFFF), CircleShape).clickable(onClick = onClick))

/** Asks for the label text; [onOk] gets it trimmed (blank cancels). */
@Composable
fun TextPrompt(onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf("") }
    AlertDialog(onDismiss, title = { Text(stringResource(R.string.ed_text)) },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton({ if (t.isNotBlank()) onOk(t.trim()) else onDismiss() }) { Text(stringResource(R.string.ed_apply)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.ed_cancel)) } })
}

/** Full-width Cancel (outlined, white) and confirm (filled, brand colour) pair for the dark editor screens. */
@Composable
fun EditorActions(confirm: Int, enabled: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onCancel, Modifier.weight(1f).height(48.dp), border = BorderStroke(1.5.dp, Color.White)) { Text(stringResource(R.string.ed_cancel), color = Color.White) }
        Button(onConfirm, Modifier.weight(1f).height(48.dp), enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = PdfxTheme.colors.primary, contentColor = Color.White, disabledContainerColor = Color(0xFF3A3A3A), disabledContentColor = Color.Gray)) {
            Text(stringResource(confirm))
        }
    }
}
