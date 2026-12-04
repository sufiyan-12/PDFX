package com.utilityapps.pdfx.ui.annotate

import com.utilityapps.pdfx.ui.components.GradientButton
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.edit.EditEngine
import com.utilityapps.pdfx.engine.edit.NRect
import com.utilityapps.pdfx.engine.edit.SignatureStore
import com.utilityapps.pdfx.files.copyToCache
import com.utilityapps.pdfx.files.newOutDir
import com.utilityapps.pdfx.ui.SignaturePad
import com.utilityapps.pdfx.ui.renderSignature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

enum class PlaceMode(val title: Int) {
    Image(R.string.place_image), Shape(R.string.place_shape), Stamp(R.string.place_stamp), ReplaceText(R.string.place_replace),
}

private val STAMPS = listOf("APPROVED", "PAID", "DRAFT", "CONFIDENTIAL")

/** G8 image/logo/watermark/signature, G9 shapes, G10 stamps, G11 replace text: pick options, drag a box on the page, save. */
@Composable
fun PlaceScreen(input: File, mode: PlaceMode, onDone: (File) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdf = rememberPdfPages(input)
    val store = remember { SignatureStore(ctx) }
    var saved by remember { mutableStateOf(store.list()) }
    var page by remember { mutableStateOf(0) }
    var start by remember { mutableStateOf<Offset?>(null) }
    var rect by remember { mutableStateOf<NRect?>(null) }
    var color by remember { mutableStateOf(Palette[1]) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // image
    var image by remember { mutableStateOf<Bitmap?>(null) }
    val previewImg = remember(image) { image?.asImageBitmap() }
    var opacity by remember { mutableStateOf(1f) }
    var allPages by remember { mutableStateOf(false) }
    var drawing by remember { mutableStateOf(false) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    // shape / stamp / text
    var shape by remember { mutableStateOf(EditEngine.Shape.Rect) }
    var stampIdx by remember { mutableStateOf(0) } // 0..3 presets, 4 date, 5 custom
    var custom by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.runEdit({ busy = it }, { error = it }) { image = PdfEngine.loadImage(ctx.copyToCache(uri), 1600) }
    }
    val stampText = when { stampIdx < 4 -> STAMPS[stampIdx]; stampIdx == 4 -> DateFormat.getDateInstance().format(Date()); else -> custom }
    val ready = rect != null && when (mode) {
        PlaceMode.Image -> image != null
        PlaceMode.Stamp -> stampText.isNotBlank()
        PlaceMode.ReplaceText -> text.isNotBlank()
        else -> true
    }

    EditScaffold(stringResource(mode.title), onBack) {
        // Only the options scroll (capped), so the page below keeps its height and drags on it never scroll the screen.
        androidx.compose.foundation.layout.Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (mode) {
                PlaceMode.Image -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        // The picked or drawn image, outlined, so it is clear what will be placed.
                        previewImg?.let { Image(it, stringResource(R.string.place_choose_image), Modifier.size(48.dp).border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)).padding(4.dp)) }
                        OutlinedButton(onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.place_choose_image)) }
                        OutlinedButton(onClick = { drawing = !drawing }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.place_draw_signature)) }
                        saved.forEach { f ->
                            val b = remember(f) { store.load(f) }
                            if (b != null) Image(b.asImageBitmap(), stringResource(R.string.place_saved_signature), Modifier.size(width = 96.dp, height = 48.dp).clickable { image = b })
                        }
                    }
                    if (drawing) {
                        SignaturePad(strokes)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { strokes.clear() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_clear)) }
                            GradientButton(onClick = {
                                if (strokes.isNotEmpty()) { val b = renderSignature(strokes.toList()); store.save(b); saved = store.list(); image = b; strokes.clear(); drawing = false }
                            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.place_save_signature)) }
                        }
                    }
                    Text(stringResource(R.string.place_opacity))
                    Slider(opacity, { opacity = it }, valueRange = 0.1f..1f)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Switch(allPages, { allPages = it }); Text(stringResource(R.string.place_all_pages)) }
                }
                PlaceMode.Shape -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditEngine.Shape.entries.forEach { s -> FilterChip(shape == s, { shape = s }, { Text(s.name) }, modifier = Modifier.heightIn(min = 48.dp)) }
                    }
                    ColorRow(color) { color = it }
                }
                PlaceMode.Stamp -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (STAMPS + stringResource(R.string.place_date) + stringResource(R.string.place_custom)).forEachIndexed { i, s -> FilterChip(stampIdx == i, { stampIdx = i }, { Text(s) }, modifier = Modifier.heightIn(min = 48.dp)) }
                    }
                    if (stampIdx == 5) OutlinedTextField(custom, { custom = it }, label = { Text(stringResource(R.string.place_stamp_text)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ColorRow(color) { color = it }
                }
                PlaceMode.ReplaceText -> {
                    OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.place_new_text)) }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.place_replace_note), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(stringResource(R.string.place_hint))
        }
            val p = pdf
            if (p == null) Text(stringResource(R.string.edit_loading)) else {
                PageNav(page, p.count) { page = it.coerceIn(0, p.count - 1); rect = null }
                PageCanvas(
                    p, page,
                    onDragStart = { start = it; rect = NRect(it.x, it.y, it.x, it.y) },
                    onDrag = { o -> start?.let { s -> rect = NRect(s.x, s.y, o.x.coerceIn(0f, 1f), o.y.coerceIn(0f, 1f)) } },
                    overlay = {
                        rect?.let { r ->
                            val tl = Offset(r.left * size.width, r.top * size.height)
                            if (mode == PlaceMode.Shape && (shape == EditEngine.Shape.Line || shape == EditEngine.Shape.Arrow)) drawLine(Color(color), Offset(r.x1 * size.width, r.y1 * size.height), Offset(r.x2 * size.width, r.y2 * size.height), 4f)
                            else {
                                val sz = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                                // Show the picture itself where it will land, at the chosen opacity, not just an outline.
                                if (mode == PlaceMode.Image) previewImg?.let { drawImage(it, dstOffset = androidx.compose.ui.unit.IntOffset(tl.x.toInt(), tl.y.toInt()), dstSize = androidx.compose.ui.unit.IntSize(sz.width.toInt().coerceAtLeast(1), sz.height.toInt().coerceAtLeast(1)), alpha = opacity) }
                                drawRect(Color(color), tl, sz, style = Stroke(3f))
                            }
                        }
                    },
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            GradientButton(
                onClick = {
                    val r = rect ?: return@GradientButton
                    scope.runEdit({ busy = it }, { error = it }) {
                        val out = File(ctx.newOutDir(), input.nameWithoutExtension + when (mode) { PlaceMode.Image -> "_image"; PlaceMode.Shape -> "_shapes"; PlaceMode.Stamp -> "_stamped"; PlaceMode.ReplaceText -> "_replaced" } + ".pdf")
                        val n = page + 1
                        when (mode) {
                            PlaceMode.Image -> EditEngine.addImage(input, out, image!!, if (allPages) (1..(pdf?.count ?: 1)).toList() else listOf(n), r, opacity)
                            PlaceMode.Shape -> EditEngine.addShape(input, out, n, shape, r, color)
                            PlaceMode.Stamp -> EditEngine.addStamp(input, out, n, stampText, r, color)
                            PlaceMode.ReplaceText -> EditEngine.replaceText(input, out, n, r, text)
                        }
                        withContext(Dispatchers.Main) { onDone(out) }
                    }
                },
                enabled = ready && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(if (busy) R.string.edit_working else R.string.edit_save)) }
    }
}
