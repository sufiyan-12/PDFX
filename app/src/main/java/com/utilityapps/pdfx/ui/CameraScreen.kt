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

    fun shoot() {
        shooting = true; error = null
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        controller.imageCaptureFlashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (type != CaptureType.Book) { shooting = false; onCaptured(file); return }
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
                        pages?.forEach(onCaptured)
                        shooting = false
                    }
                }
                override fun onError(e: ImageCaptureException) { shooting = false; error = ctx.getString(R.string.ui_err_photo) }
            },
        )
    }

    Box(Modifier.fillMaxSize()) {
        // PreviewView + controller give tap-to-focus and pinch-zoom for free.
        AndroidView({ PreviewView(it).apply { this.controller = controller } }, Modifier.fillMaxSize())
        if (type == CaptureType.IdCard || type == CaptureType.BusinessCard) {
            Box(Modifier.align(Alignment.Center).padding(24.dp).fillMaxWidth().aspectRatio(if (type == CaptureType.IdCard) 1.586f else 1.75f)
                .border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), MaterialTheme.shapes.medium)
                .semantics { contentDescription = ctx.getString(R.string.scan_card_guide) })
        }
        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Document uses the ML Kit scanner elsewhere, so it is not offered here.
            listOf(CaptureType.Whiteboard to R.string.scan_type_whiteboard, CaptureType.Book to R.string.scan_type_book,
                CaptureType.IdCard to R.string.scan_type_id, CaptureType.BusinessCard to R.string.scan_type_business).forEach { (t, label) ->
                FilterChip(type == t, { type = t }, { Text(stringResource(label)) }, Modifier.semantics { contentDescription = ctx.getString(R.string.scan_capture_type) })
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (type == CaptureType.Book) Text(stringResource(R.string.scan_book_hint), color = androidx.compose.ui.graphics.Color.White)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ flash = !flash }) { Text(stringResource(if (flash) R.string.ui_flash_on else R.string.ui_flash_off)) }
                Button(::shoot, enabled = !shooting) { Text(if (shooting) "…" else stringResource(R.string.ui_capture)) }
                Button(onDone) { Text(stringResource(R.string.ui_done_count, count)) }
            }
        }
    }
}
