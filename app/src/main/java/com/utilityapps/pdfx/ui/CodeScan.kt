package com.utilityapps.pdfx.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.camera.core.ImageAnalysis
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import java.util.concurrent.Executors

private enum class CodeKind(@StringRes val label: Int, val formats: IntArray) {
    All(R.string.cs_all, intArrayOf()),
    Qr(R.string.cs_qr, intArrayOf(Barcode.FORMAT_QR_CODE)),
    Bar(R.string.cs_bar, intArrayOf(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_CODE_128,
        Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93, Barcode.FORMAT_CODABAR, Barcode.FORMAT_ITF)),
    DataMatrix(R.string.cs_dm, intArrayOf(Barcode.FORMAT_DATA_MATRIX)),
    Pdf417(R.string.cs_pdf417, intArrayOf(Barcode.FORMAT_PDF417)),
    Aztec(R.string.cs_aztec, intArrayOf(Barcode.FORMAT_AZTEC)),
}

/** Full-screen live code reader on the same CameraX layout as [CameraCapture]; the first decoded value goes to [onResult]. */
@Composable
fun CodeScan(startOnBar: Boolean, onResult: (String) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onDone)
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    if (!granted) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text(stringResource(R.string.ui_camera_needed))
            Button({ ask.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.ui_allow_camera)) }
            OutlinedButton(onDone) { Text(stringResource(R.string.ui_back)) }
        }
        return
    }

    var kind by remember { mutableStateOf(if (startOnBar) CodeKind.Bar else CodeKind.All) }
    var torch by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    val controller = remember { LifecycleCameraController(ctx).apply { setEnabledUseCases(CameraController.IMAGE_ANALYSIS) } }
    DisposableEffect(owner) {
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    LaunchedEffect(torch) { controller.enableTorch(torch) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(kind) {
        val scanner = BarcodeScanning.getClient(
            if (kind.formats.isEmpty()) BarcodeScannerOptions.Builder().build()
            else BarcodeScannerOptions.Builder().setBarcodeFormats(kind.formats.first(), *kind.formats.drop(1).toIntArray()).build(),
        )
        var found = false
        controller.setImageAnalysisAnalyzer(executor, ImageAnalysis.Analyzer { proxy ->
            val img = proxy.image
            if (img == null || found) { proxy.close(); return@Analyzer }
            scanner.process(InputImage.fromMediaImage(img, proxy.imageInfo.rotationDegrees))
                .addOnSuccessListener { codes ->
                    val v = codes.firstNotNullOfOrNull { it.rawValue ?: it.displayValue }
                    if (v != null && !found) { found = true; onResult(v) }
                }
                .addOnCompleteListener { proxy.close() }
        })
        onDispose { controller.clearImageAnalysisAnalyzer(); scanner.close() }
    }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }

    val primary = PdfxTheme.colors.primary
    val white = Color.White
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onDone) { Icon(painterResource(R.drawable.ic_sv_back), stringResource(R.string.ui_back), tint = white) }
            Spacer(Modifier.weight(1f))
            IconButton({ torch = !torch }) { Icon(painterResource(if (torch) R.drawable.ic_sv_flash else R.drawable.ic_sv_flash_off), stringResource(if (torch) R.string.ui_flash_on else R.string.ui_flash_off), tint = if (torch) primary else white) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp))) {
            AndroidView({ PreviewView(it).apply { this.controller = controller } }, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize().padding(20.dp)) {
                val l = 28.dp.toPx(); val st = Stroke(4.dp.toPx(), cap = StrokeCap.Round); val w = size.width; val h = size.height
                listOf(Offset(0f, 0f) to (1f to 1f), Offset(w, 0f) to (-1f to 1f), Offset(0f, h) to (1f to -1f), Offset(w, h) to (-1f to -1f)).forEach { (o, d) ->
                    drawLine(primary, o, Offset(o.x + d.first * l, o.y), st.width, st.cap); drawLine(primary, o, Offset(o.x, o.y + d.second * l), st.width, st.cap)
                }
            }
            Text(stringResource(R.string.cs_hint), Modifier.align(Alignment.BottomCenter).padding(12.dp), color = white)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            CodeKind.entries.forEach { k ->
                FilterChip(kind == k, { kind = k }, { Text(stringResource(k.label)) },
                    colors = FilterChipDefaults.filterChipColors(labelColor = white, selectedContainerColor = primary, selectedLabelColor = PdfxTheme.colors.onPrimary),
                    border = FilterChipDefaults.filterChipBorder(true, kind == k, borderColor = Color(0x55FFFFFF), selectedBorderColor = primary))
            }
        }
    }
}
