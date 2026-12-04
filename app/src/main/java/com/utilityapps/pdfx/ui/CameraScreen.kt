package com.utilityapps.pdfx.ui

import com.utilityapps.pdfx.ui.components.GradientButton
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.utilityapps.pdfx.R
import android.graphics.PointF
import androidx.camera.core.ImageAnalysis
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Path
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.ml.DocDetect
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.max
import com.utilityapps.pdfx.engine.ml.splitBook
import com.utilityapps.pdfx.ui.scan.CaptureType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import com.utilityapps.pdfx.files.copyToCache
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.theme.PdfxTheme

/** Full-screen CameraX capture. Each photo is a JPEG in cache (with EXIF orientation) handed to [onCaptured]. */
@Composable
fun CameraCapture(shots: List<File>, searchable: Boolean, onSearchable: (Boolean) -> Unit, onCaptured: (File) -> Unit, initialType: CaptureType = CaptureType.Document, onType: (CaptureType) -> Unit = {}, onDone: () -> Unit) {
    val count = shots.size
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(initialType) }
    BackHandler(onBack = onDone)
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }

    if (!granted) {
        // shortcut: after "don't ask again" the Allow button does nothing; add an app-settings link if users get stuck.
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text(stringResource(R.string.ui_camera_needed))
            GradientButton({ ask.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.ui_allow_camera)) }
            OutlinedButton(onDone) { Text(stringResource(R.string.ui_back)) }
        }
        return
    }

    val owner = LocalLifecycleOwner.current
    val controller = remember { LifecycleCameraController(ctx).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS); imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY } }
    DisposableEffect(owner) {
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    val dir = remember { File(ctx.cacheDir, "in/camera_${System.nanoTime()}").apply { mkdirs() } }
    var flash by remember { mutableStateOf(false) }
    // Torch, not capture flash: the capture flash is skipped by many phones in low-latency mode, and a steady light also helps live page detection.
    LaunchedEffect(flash) { controller.enableTorch(flash) }
    var shooting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Live page outline: corners as 0..1 of the upright camera frame (frame = its pixel size, for mapping onto the preview).
    var quad by remember { mutableStateOf<List<PointF>?>(null) }
    var frame by remember { mutableStateOf(1 to 1) }
    var auto by remember { mutableStateOf(true) }
    var hold by remember { mutableStateOf(0f) } // 0..1 progress of the steady-hold before auto-capture
    val pageLike = type == CaptureType.Document || type == CaptureType.Whiteboard

    var pages by remember { mutableStateOf(false) }
    var snap by remember { mutableStateOf(false) }
    LaunchedEffect(snap) { if (snap) { kotlinx.coroutines.delay(120); snap = false } }
    val capture: (File) -> Unit = { snap = true; onCaptured(it) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) scope.launch { runCatching { withContext(Dispatchers.IO) { ctx.copyToCache(u) } }.onSuccess(capture).onFailure { error = ctx.getString(R.string.ui_err_photo) } }
    }
    fun shoot() {
        shooting = true; error = null
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        controller.imageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF // the torch is already on when flash is
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (type != CaptureType.Book) {
                        scope.launch {
                            // The photo is kept as shot; the review screen shows it with an adjustable crop area.
                            capture(file) // stays "shooting": the screen closes now, so no auto-shot can sneak in first
                        }
                        return
                    }
                    // Book: one shot -> two pages, split at the gutter.
                    scope.launch {
                        val pages = try {
                            withContext(Dispatchers.IO) {
                                val bmp = PdfEngine.loadImage(file)
                                val (l, r) = splitBook(bmp)
                                listOf(l, r).mapIndexed { i, b ->
                                    File(dir, "${file.nameWithoutExtension}_${i + 1}.jpg").also { f -> f.outputStream().use { o -> b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, o) }; b.recycle() }
                                }.also { bmp.recycle() }
                            }
                        } catch (e: Exception) { error = ctx.getString(R.string.scan_failed); null }
                        pages?.forEach(capture) ?: run { shooting = false }
                    }
                }
                override fun onError(e: ImageCaptureException) { shooting = false; error = ctx.getString(R.string.ui_err_photo) }
            },
        )
    }

    val pageNow by rememberUpdatedState(pageLike)
    val autoNow by rememberUpdatedState(auto)
    val shootingNow by rememberUpdatedState(shooting)
    val shootNow by rememberUpdatedState(::shoot)
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        var last: List<PointF>? = null; var steadySince = 0L; var armed = true
        controller.setImageAnalysisAnalyzer(analysisExecutor, ImageAnalysis.Analyzer { proxy ->
            try {
                val found = if (pageNow) DocDetect.detect(proxy) else null
                val q = found?.first
                quad = q; found?.let { frame = it.second }
                val now = System.currentTimeMillis()
                val prev = last
                steadySince = if (q != null && prev != null && isSteady(prev, q)) (if (steadySince == 0L) now else steadySince) else 0L
                last = q
                // Re-arm once the page leaves or moves, so one page gives one photo.
                if (q == null || steadySince == 0L) armed = true
                hold = if (autoNow && armed && steadySince != 0L) ((now - steadySince) / HOLD_MS.toFloat()).coerceAtMost(1f) else 0f
                if (autoNow && !shootingNow && armed && steadySince != 0L && now - steadySince >= HOLD_MS) {
                    armed = false; steadySince = 0L
                    ContextCompat.getMainExecutor(ctx).execute { shootNow() }
                }
            } finally { proxy.close() }
        })
        onDispose { controller.clearImageAnalysisAnalyzer(); analysisExecutor.shutdown() }
    }

    val primary = PdfxTheme.colors.primary
    val white = Color.White

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onDone) { Icon(painterResource(R.drawable.ic_sv_back), stringResource(R.string.ui_back), tint = white) }
            Spacer(Modifier.weight(1f))
            FilterChip(searchable, { onSearchable(!searchable) }, { Text(stringResource(R.string.ui_searchable)) },
                colors = FilterChipDefaults.filterChipColors(labelColor = white, selectedContainerColor = primary, selectedLabelColor = PdfxTheme.colors.onPrimary),
                border = FilterChipDefaults.filterChipBorder(true, searchable, borderColor = Color(0x55FFFFFF), selectedBorderColor = primary))
            if (pageLike) FilterChip(auto, { auto = !auto }, { Text(stringResource(R.string.scan_auto)) }, Modifier.padding(start = 6.dp),
                colors = FilterChipDefaults.filterChipColors(labelColor = white, selectedContainerColor = primary, selectedLabelColor = PdfxTheme.colors.onPrimary),
                border = FilterChipDefaults.filterChipBorder(true, auto, borderColor = Color(0x55FFFFFF), selectedBorderColor = primary))
            Spacer(Modifier.weight(1f))
            IconButton({ flash = !flash }) { Icon(painterResource(if (flash) R.drawable.ic_sv_flash else R.drawable.ic_sv_flash_off), stringResource(if (flash) R.string.ui_flash_on else R.string.ui_flash_off), tint = if (flash) primary else white) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp))) {
            // PreviewView + controller give tap-to-focus and pinch-zoom for free.
            AndroidView({ PreviewView(it).apply { this.controller = controller } }, Modifier.fillMaxSize())
            quad?.let { q ->
                Canvas(Modifier.fillMaxSize()) {
                    // Preview is FILL_CENTER: scale the frame to cover the view, centred.
                    val fw = frame.first.toFloat(); val fh = frame.second.toFloat()
                    val k = max(size.width / fw, size.height / fh)
                    val dx = (size.width - fw * k) / 2; val dy = (size.height - fh * k) / 2
                    val outline = Path().apply { q.forEachIndexed { i, p -> val x = p.x * fw * k + dx; val y = p.y * fh * k + dy; if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
                    drawPath(outline, primary.copy(alpha = 0.18f))
                    drawPath(outline, primary, style = Stroke(3.dp.toPx()))
                    q.forEach { p -> val c = Offset(p.x * fw * k + dx, p.y * fh * k + dy); drawCircle(Color.White, 10.dp.toPx(), c); drawCircle(primary, 7.dp.toPx(), c) }
                }
            }
            if (snap) Box(Modifier.fillMaxSize().background(Color(0x99FFFFFF)))
            if (type == CaptureType.IdCard || type == CaptureType.BusinessCard) {
                Box(Modifier.align(Alignment.Center).padding(24.dp).fillMaxWidth().aspectRatio(if (type == CaptureType.IdCard) 1.586f else 1.75f)
                    .border(BorderStroke(2.dp, primary), RoundedCornerShape(12.dp))
                    .semantics { contentDescription = ctx.getString(R.string.scan_card_guide) })
            }
            if (type == CaptureType.Book) Text(stringResource(R.string.scan_book_hint), Modifier.align(Alignment.BottomCenter).padding(start = 40.dp, end = 40.dp, bottom = 36.dp), color = white, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (pageLike) Column(Modifier.align(Alignment.BottomCenter).padding(start = 40.dp, end = 40.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (hold > 0f && !shooting) LinearProgressIndicator({ hold }, Modifier.width(120.dp).padding(bottom = 8.dp), color = primary, trackColor = Color(0x55FFFFFF))
                Text(stringResource(when { shooting -> R.string.scan_status_shoot; quad != null -> R.string.scan_status_hold; else -> R.string.scan_status_find }),
                    Modifier.background(Color(0x99000000), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp), color = white, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        error?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            listOf(CaptureType.Document to R.string.scan_type_document, CaptureType.Whiteboard to R.string.scan_type_whiteboard, CaptureType.Book to R.string.scan_type_book,
                CaptureType.IdCard to R.string.scan_type_id, CaptureType.BusinessCard to R.string.scan_type_business).forEach { (t, label) ->
                FilterChip(type == t, { type = t; onType(t) }, { Text(stringResource(label)) }, Modifier.semantics { contentDescription = ctx.getString(R.string.scan_capture_type) },
                    colors = FilterChipDefaults.filterChipColors(labelColor = white, selectedContainerColor = primary, selectedLabelColor = PdfxTheme.colors.onPrimary),
                    border = FilterChipDefaults.filterChipBorder(true, type == t, borderColor = Color(0x55FFFFFF), selectedBorderColor = primary))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton({ pick.launch("image/*") }, Modifier.size(56.dp)) { Icon(painterResource(R.drawable.ic_image), stringResource(R.string.sv_gallery), tint = white, modifier = Modifier.size(30.dp)) }
            Box(Modifier.size(76.dp).border(4.dp, primary, CircleShape).padding(7.dp).clip(CircleShape).background(if (shooting) Color.Gray else white)
                .clickable(enabled = !shooting, onClickLabel = stringResource(R.string.sv_shutter)) { shoot() })
            Box(Modifier.size(56.dp).border(2.dp, white, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).clickable { pages = true }
                .semantics { contentDescription = ctx.getString(R.string.sv_pages_title) }, contentAlignment = Alignment.Center) {
                val last = shots.lastOrNull()
                val thumb by produceState<ImageBitmap?>(null, last) { value = last?.let { f -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap() } } }
                thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                Text("$count", Modifier.align(Alignment.BottomEnd).background(primary, CircleShape).padding(horizontal = 7.dp, vertical = 1.dp), color = PdfxTheme.colors.onPrimary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (pages) PdfxSheet({ pages = false }, stringResource(R.string.sv_pages_title), tall = true) {
        if (shots.isEmpty()) Text(stringResource(R.string.sv_pages_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            shots.forEachIndexed { i, f ->
                val bmp by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap() } }
                bmp?.let { Image(it, stringResource(R.string.viewer_page_desc, i + 1), Modifier.height(120.dp).clip(RoundedCornerShape(12.dp))) }
            }
        }
        PrimaryButton(stringResource(R.string.ui_done_count, count), { pages = false; onDone() })
    }
}

private const val HOLD_MS = 600L

/** Corners moved less than 3% of the frame between two analysed frames. */
private fun isSteady(a: List<PointF>, b: List<PointF>) = a.indices.all { hypot(a[it].x - b[it].x, a[it].y - b[it].y) < 0.03f }
