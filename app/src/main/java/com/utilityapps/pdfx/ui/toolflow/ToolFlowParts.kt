package com.utilityapps.pdfx.ui.toolflow

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.files.formatSize
import com.utilityapps.pdfx.ui.Tool
import com.utilityapps.pdfx.ui.components.IconTile
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.defaultToolItem
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@StringRes
fun toolDescription(tool: Tool): Int = when (tool) {
    Tool.Merge -> R.string.tf_desc_merge
    Tool.Split -> R.string.tf_desc_split
    Tool.Compress -> R.string.tf_desc_compress
    Tool.ImagesToPdf -> R.string.tf_desc_imagestopdf
    Tool.PdfToImages -> R.string.tf_desc_pdftoimages
    Tool.Lock -> R.string.tf_desc_lock
    Tool.Unlock -> R.string.tf_desc_unlock
    Tool.Watermark -> R.string.tf_desc_watermark
    Tool.PageNumbers -> R.string.tf_desc_pagenumbers
    Tool.RotateAll -> R.string.tf_desc_rotateall
    Tool.RemovePages -> R.string.tf_desc_removepages
    Tool.ExtractPages -> R.string.tf_desc_extractpages
    Tool.Sign -> R.string.tf_desc_sign
    Tool.Organize -> R.string.tf_desc_organize
    Tool.ExtractText -> R.string.tf_desc_extracttext
    Tool.Reverse -> R.string.tf_desc_reverse
    Tool.ResizePages -> R.string.tf_desc_resizepages
    Tool.Repair -> R.string.tf_desc_repair
    Tool.Grayscale -> R.string.tf_desc_grayscale
    Tool.Flatten -> R.string.tf_desc_flatten
    Tool.Metadata -> R.string.tf_desc_metadata
    Tool.PdfToText -> R.string.tf_desc_pdftotext
    Tool.ExtractImages -> R.string.tf_desc_extractimages
    Tool.AddText -> R.string.tf_desc_addtext
    Tool.ConvertImage -> R.string.tf_desc_convertimage
    Tool.Crop -> R.string.tf_desc_crop
    Tool.SplitModes -> R.string.tf_desc_splitmodes
    Tool.InsertPages -> R.string.tf_desc_insertpages
    Tool.DuplicatePage -> R.string.tf_desc_duplicatepage
    Tool.NUp -> R.string.tf_desc_nup
    Tool.Sanitize -> R.string.tf_desc_sanitize
    Tool.Permissions -> R.string.tf_desc_permissions
    Tool.TextToPdf -> R.string.tf_desc_texttopdf
    Tool.CompressImage -> R.string.tf_desc_compressimage
    Tool.ResizeImage -> R.string.tf_desc_resizeimage
    Tool.RotateCropImage -> R.string.tf_desc_rotatecropimage
    Tool.PdfToLongImage -> R.string.tf_desc_pdftolongimage
    Tool.Annotate -> R.string.tf_desc_annotate
    Tool.AddImage -> R.string.tf_desc_addimage
    Tool.Shapes -> R.string.tf_desc_shapes
    Tool.Stamp -> R.string.tf_desc_stamp
    Tool.ReplaceText -> R.string.tf_desc_replacetext
    Tool.FillForm -> R.string.tf_desc_fillform
    Tool.FlattenAnnots -> R.string.tf_desc_flattenannots
    Tool.Redact -> R.string.tf_desc_redact
    Tool.WordToPdf -> R.string.tf_desc_wordtopdf
    Tool.ExcelToPdf -> R.string.tf_desc_exceltopdf
    Tool.PptToPdf -> R.string.tf_desc_ppttopdf
    Tool.PdfToWord -> R.string.tf_desc_pdftoword
    Tool.PdfToExcel -> R.string.tf_desc_pdftoexcel
    Tool.PdfToPpt -> R.string.tf_desc_pdftoppt
    Tool.QrScan -> R.string.tf_desc_qrscan
    Tool.Scan -> R.string.tf_desc_scan
    Tool.Camera -> R.string.tf_desc_camera
    else -> R.string.tf_desc_generic
}

@Composable
fun ToolHeader(tool: Tool) = Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    IconTile(defaultToolItem(tool.name, "").icon, PdfxTheme.colors.primary, size = 88.dp)
    Text(stringResource(toolDescription(tool)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
fun Thumb(f: File, size: Dp = 56.dp) {
    val bmp by produceState<Bitmap?>(null, f) { value = withContext(Dispatchers.IO) { if (f.extension.equals("pdf", true)) com.utilityapps.pdfx.ui.home.firstPage(f.path, 160) else runCatching { PdfEngine.loadImage(f, 160) }.getOrNull() } }
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp))) { bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

/** Rounded file row: drag grip (when [handle] is given), optional thumbnail, name + size, round remove button. */
@Composable
fun FileCard(file: File, title: String, thumb: Boolean, handle: Modifier?, onRemove: () -> Unit, onOpen: (() -> Unit)? = null, extra: @Composable () -> Unit = {}) {
    Surface(Modifier.fillMaxWidth().then(if (onOpen != null) Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen) else Modifier), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (handle != null) Icon(painterResource(R.drawable.ic_tf_drag_handle), stringResource(R.string.v2_drag_reorder), handle.size(32.dp).padding(4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (thumb) Thumb(file) else IconTile(R.drawable.ic_document, PdfxTheme.colors.danger, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(formatSize(file.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            extra()
            IconButton(onRemove, Modifier.size(40.dp)) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_tf_close), stringResource(R.string.ui_remove), Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun AddFilesButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val c = PdfxTheme.colors.primary
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick)
            .drawBehind { drawRoundRect(c, cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)))) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(R.drawable.ic_tf_add), null, tint = c)
        Spacer(Modifier.width(8.dp))
        Text(label, color = c, style = MaterialTheme.typography.titleMedium)
    }
}

/** Card showing a title and the current summary; tapping opens the options sheet. */
@Composable
fun OptionRow(title: String, summary: String, onClick: () -> Unit) {
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_tf_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shown while busy; swipe-down is ignored (shortcut: the sheet may visually hide but stays until the work ends). */
@Composable
fun ProgressSheet() = PdfxSheet({}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CircularProgressIndicator()
        Text(stringResource(R.string.ui_working), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun ErrorSheet(message: String, onRetry: () -> Unit, onDismiss: () -> Unit) = PdfxSheet(onDismiss, stringResource(R.string.tf_error_title)) {
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
    PrimaryButton(stringResource(R.string.tf_retry), { onDismiss(); onRetry() })
}

@Composable
fun ResultSheet(results: List<File>, original: File?, onOpen: (() -> Unit)?, onShare: () -> Unit, onSave: () -> Unit, onDismiss: () -> Unit, onCloud: (() -> Unit)? = null, onSaveAs: (() -> Unit)? = null) = PdfxSheet(onDismiss, stringResource(R.string.ui_done)) {
    val first = results.first()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Thumb(first, 72.dp)
        Column(Modifier.weight(1f)) {
            if (original != null) {
                val before = original.length(); val after = first.length()
                if (before > 0 && after < before) Text(stringResource(R.string.tf_reduction, ((before - after) * 100 / before).toInt()), style = MaterialTheme.typography.titleMedium, color = PdfxTheme.colors.primary)
                else Text(stringResource(R.string.v2_already_small), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.ui_before_after, formatSize(before), formatSize(after)), style = MaterialTheme.typography.bodySmall)
            }
            results.take(5).forEach { Text("${it.name} · ${formatSize(it.length())}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) }
            if (results.size > 5) Text(stringResource(R.string.ui_and_more, results.size - 5), style = MaterialTheme.typography.bodySmall)
        }
    }
    Spacer(Modifier.height(12.dp))
    if (onOpen != null) PrimaryButton(stringResource(R.string.ui_open), { onDismiss(); onOpen() })
    Spacer(Modifier.height(4.dp))
    if (onCloud != null) OutlinedButton(onCloud, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cl_save_to)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onShare, Modifier.weight(1f)) { Text(stringResource(R.string.ui_share)) }
        OutlinedButton(onSave, Modifier.weight(1f)) { Text(stringResource(if (onSaveAs != null && android.os.Build.VERSION.SDK_INT >= 29) R.string.v2_save_downloads else if (results.size > 1) R.string.ui_save_zip else R.string.ui_save_to)) }
    }
    if (onSaveAs != null && android.os.Build.VERSION.SDK_INT >= 29) TextButton(onSaveAs, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(if (results.size > 1) R.string.ui_save_zip else R.string.v2_save_as)) }
}
