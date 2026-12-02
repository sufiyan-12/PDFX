package com.utilityapps.pdfx.ui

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
import androidx.compose.material3.Button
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
import com.utilityapps.pdfx.engine.PdfEngine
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
fun CameraCapture(count: Int, onCaptured: (File) -> Unit, initialType: CaptureType = CaptureType.Whiteboard, onDone: () -> Unit) {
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
            Button({ ask.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.ui_allow_camera)) }
            OutlinedButton(onDone) { Text(stringResource(R.string.ui_back)) }
        }
        return
    }

    val owner = LocalLifecycleOwner.current
    val controller = remember { LifecycleCameraController(ctx).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE) } }
    DisposableEffect(owner) {
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    val dir = remember { File(ctx.cacheDir, "in/camera_${System.nanoTime()}").apply { mkdirs() } }
    var flash by remember { mutableStateOf(false) }
    var shooting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val shots = remember { mutableStateListOf<File>() }
    var pages by remember { mutableStateOf(false) }
    val capture: (File) -> Unit = { shots += it; onCaptured(it) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) scope.launch { runCatching { withContext(Dispatchers.IO) { ctx.copyToCache(u) } }.onSuccess(capture).onFailure { error = ctx.getString(R.string.ui_err_photo) } }
    }
    fun shoot() {
        shooting = true; error = null
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        controller.imageCaptureFlashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (type != CaptureType.Book) { shooting = false; capture(file); return }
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
                        pages?.forEach(capture)
                        shooting = false
                    }
                }
                override fun onError(e: ImageCaptureException) { shooting = false; error = ctx.getString(R.string.ui_err_photo) }
            },
        )
    }

    val primary = PdfxTheme.colors.primary
    val white = Color.White

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onDone) { Icon(painterResource(R.drawable.ic_sv_back), stringResource(R.string.ui_back), tint = white) }
            Spacer(Modifier.weight(1f))
            IconButton({ flash = !flash }) { Icon(painterResource(if (flash) R.drawable.ic_sv_flash else R.drawable.ic_sv_flash_off), stringResource(if (flash) R.string.ui_flash_on else R.string.ui_flash_off), tint = if (flash) primary else white) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp))) {
            // PreviewView + controller give tap-to-focus and pinch-zoom for free.
            AndroidView({ PreviewView(it).apply { this.controller = controller } }, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize().padding(20.dp)) {
                val l = 28.dp.toPx(); val st = Stroke(4.dp.toPx(), cap = StrokeCap.Round); val w = size.width; val h = size.height
                listOf(Offset(0f, 0f) to (1f to 1f), Offset(w, 0f) to (-1f to 1f), Offset(0f, h) to (1f to -1f), Offset(w, h) to (-1f to -1f)).forEach { (o, d) ->
                    drawLine(primary, o, Offset(o.x + d.first * l, o.y), st.width, st.cap); drawLine(primary, o, Offset(o.x, o.y + d.second * l), st.width, st.cap)
                }
            }
            if (type == CaptureType.IdCard || type == CaptureType.BusinessCard) {
                Box(Modifier.align(Alignment.Center).padding(24.dp).fillMaxWidth().aspectRatio(if (type == CaptureType.IdCard) 1.586f else 1.75f)
                    .border(BorderStroke(2.dp, primary), RoundedCornerShape(12.dp))
                    .semantics { contentDescription = ctx.getString(R.string.scan_card_guide) })
            }
            if (type == CaptureType.Book) Text(stringResource(R.string.scan_book_hint), Modifier.align(Alignment.BottomCenter).padding(12.dp), color = white)
        }
        error?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            // Document uses the ML Kit scanner elsewhere, so it is not offered here.
            listOf(CaptureType.Whiteboard to R.string.scan_type_whiteboard, CaptureType.Book to R.string.scan_type_book,
                CaptureType.IdCard to R.string.scan_type_id, CaptureType.BusinessCard to R.string.scan_type_business).forEach { (t, label) ->
                FilterChip(type == t, { type = t }, { Text(stringResource(label)) }, Modifier.semantics { contentDescription = ctx.getString(R.string.scan_capture_type) },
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
                Text("$count", color = white, style = MaterialTheme.typography.titleMedium)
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
