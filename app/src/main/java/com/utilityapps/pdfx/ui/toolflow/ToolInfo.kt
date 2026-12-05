package com.utilityapps.pdfx.ui.toolflow

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.Pick
import com.utilityapps.pdfx.ui.Tool
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.defaultToolItem
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Anim { MERGE, SPLIT, SHRINK, CONVERT, ROTATE, LOCK, STAMP, SCAN, REORDER }

private fun anim(t: Tool): Anim = when (t) {
    Tool.Merge, Tool.ImagesToPdf, Tool.NUp -> Anim.MERGE
    Tool.Split, Tool.SplitModes, Tool.ExtractPages, Tool.RemovePages, Tool.ExtractImages -> Anim.SPLIT
    Tool.Compress, Tool.CompressImage, Tool.ResizeImage, Tool.ResizePages, Tool.Crop -> Anim.SHRINK
    Tool.RotateAll, Tool.RotateCropImage -> Anim.ROTATE
    Tool.Lock, Tool.Unlock, Tool.Permissions, Tool.Sanitize, Tool.Redact, Tool.Repair -> Anim.LOCK
    Tool.Scan, Tool.Camera, Tool.ExtractText, Tool.QrScan, Tool.PdfToText -> Anim.SCAN
    Tool.Organize, Tool.Reverse, Tool.InsertPages, Tool.DuplicatePage -> Anim.REORDER
    Tool.PdfToImages, Tool.ConvertImage, Tool.TextToPdf, Tool.PdfToLongImage, Tool.WordToPdf, Tool.ExcelToPdf, Tool.PptToPdf,
    Tool.PdfToWord, Tool.PdfToExcel, Tool.PdfToPpt, Tool.Grayscale, Tool.Flatten, Tool.FlattenAnnots -> Anim.CONVERT
    else -> Anim.STAMP
}

/** (from, to) icons for the CONVERT animation. */
private fun convertIcons(t: Tool): Pair<Int, Int> {
    val pdf = R.drawable.ic_document
    return when (t) {
        Tool.PdfToImages, Tool.PdfToLongImage -> pdf to R.drawable.ic_image
        Tool.ConvertImage -> R.drawable.ic_image to R.drawable.ic_convert
        Tool.TextToPdf -> R.drawable.ic_text_file to pdf
        Tool.WordToPdf -> R.drawable.ic_file_word to pdf
        Tool.ExcelToPdf -> R.drawable.ic_file_sheet to pdf
        Tool.PptToPdf -> R.drawable.ic_file_slides to pdf
        Tool.PdfToWord -> pdf to R.drawable.ic_file_word
        Tool.PdfToExcel -> pdf to R.drawable.ic_file_sheet
        Tool.PdfToPpt -> pdf to R.drawable.ic_file_slides
        Tool.Grayscale -> pdf to R.drawable.ic_grayscale
        else -> pdf to R.drawable.ic_layers
    }
}

private fun note(t: Tool): Int? = when (t) {
    Tool.Compress -> R.string.v2_note_compress
    Tool.Flatten -> R.string.v2_note_flatten
    Tool.FlattenAnnots -> R.string.v2_note_flattenannots
    Tool.Grayscale -> R.string.v2_note_grayscale
    Tool.Repair -> R.string.v2_note_repair
    Tool.Sanitize -> R.string.v2_note_sanitize
    Tool.Permissions -> R.string.v2_note_permissions
    Tool.Lock -> R.string.v2_note_lock
    Tool.ReplaceText -> R.string.v2_note_replacetext
    Tool.Crop -> R.string.v2_note_crop
    Tool.Redact -> R.string.v2_note_redact
    Tool.Metadata -> R.string.v2_note_metadata
    Tool.Split -> R.string.v2_note_split
    Tool.Organize -> R.string.v2_note_organize
    else -> null
}

private val EDITORS = setOf(Tool.Annotate, Tool.AddImage, Tool.Shapes, Tool.Stamp, Tool.FillForm, Tool.Redact)

/** "About this tool": looping illustration, what it does, steps and a note for the tools people find confusing. */
@Composable
fun ToolInfoSheet(tool: Tool, hasOptions: Boolean, onDismiss: () -> Unit) = PdfxSheet(onDismiss, stringResource(tool.label), closable = true) {
    ToolAnimation(tool, Modifier.fillMaxWidth().height(150.dp).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f), RoundedCornerShape(20.dp)))
    Spacer(Modifier.height(12.dp))
    Text(stringResource(toolDescription(tool)), style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.v2_how_to), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    val label = stringResource(tool.label)
    val steps = listOfNotNull(
        stringResource(when (tool.pick) {
            Pick.PDFS -> R.string.v2_step_pick_pdfs; Pick.IMAGES -> R.string.v2_step_pick_images; Pick.CAMERA -> R.string.v2_step_camera
            Pick.CODE -> R.string.v2_step_code; Pick.TEXT, Pick.WORD, Pick.SHEET, Pick.SLIDES -> R.string.v2_step_pick_doc; else -> R.string.v2_step_pick_pdf
        }),
        if (tool in EDITORS) stringResource(R.string.v2_step_edit) else if (hasOptions) stringResource(R.string.v2_step_options) else null,
        stringResource(R.string.v2_step_run, label),
    )
    steps.forEachIndexed { i, s ->
        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                Text("${i + 1}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
            }
            Text(s, style = MaterialTheme.typography.bodyMedium)
        }
    }
    note(tool)?.let { n ->
        Spacer(Modifier.height(8.dp))
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_info), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(n), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** 0..1 within [a, b] of the loop, eased. */
private fun seg(t: Float, a: Float, b: Float) = FastOutSlowInEasing.transform(((t - a) / (b - a)).coerceIn(0f, 1f))

@Composable
private fun ToolAnimation(tool: Tool, modifier: Modifier) {
    val p = rememberInfiniteTransition(label = "info").animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val icon = defaultToolItem(tool.name, "").icon
    // The whole scene fades out at the end of each loop so the restart is not a jump.
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.size(260.dp, 130.dp).graphicsLayer { alpha = 1f - seg(p.value, 0.9f, 1f) }, contentAlignment = Alignment.Center) {
            when (anim(tool)) {
                Anim.MERGE -> {
                    val inIcon = if (tool == Tool.ImagesToPdf) R.drawable.ic_image else R.drawable.ic_document
                    Doc(inIcon, Modifier.at(p) { t -> IntOffset((-70 * (1 - seg(t, 0.1f, 0.5f))).dp.roundToPx(), 0) }.fade(p) { 1f - seg(it, 0.45f, 0.55f) }, small = true)
                    Doc(inIcon, Modifier.at(p) { t -> IntOffset((70 * (1 - seg(t, 0.1f, 0.5f))).dp.roundToPx(), 0) }.fade(p) { 1f - seg(it, 0.45f, 0.55f) }, small = true)
                    Doc(icon, Modifier.graphicsLayer { val s = seg(p.value, 0.45f, 0.65f); alpha = s; scaleX = 0.6f + 0.4f * s; scaleY = scaleX }, accent = true)
                }
                Anim.SPLIT -> {
                    Doc(R.drawable.ic_document, Modifier.fade(p) { 1f - seg(it, 0.3f, 0.4f) })
                    Doc(R.drawable.ic_document, Modifier.at(p) { t -> IntOffset((-70 * seg(t, 0.3f, 0.6f)).dp.roundToPx(), 0) }.fade(p) { seg(it, 0.3f, 0.4f) }, small = true, accent = true)
                    Doc(R.drawable.ic_document, Modifier.at(p) { t -> IntOffset((70 * seg(t, 0.3f, 0.6f)).dp.roundToPx(), 0) }.fade(p) { seg(it, 0.3f, 0.4f) }, small = true, accent = true)
                }
                Anim.SHRINK -> {
                    Doc(icon, Modifier.graphicsLayer { val s = 1f - 0.4f * seg(p.value, 0.2f, 0.6f); scaleX = s; scaleY = s }, accent = true)
                    Badge(R.drawable.ic_tf_chevron, Modifier.at(p) { IntOffset(70.dp.roundToPx(), 0) }.graphicsLayer { rotationZ = 90f; alpha = seg(p.value, 0.2f, 0.4f) })
                }
                Anim.CONVERT -> {
                    val (a, b) = convertIcons(tool)
                    Doc(a, Modifier.at(p) { IntOffset((-80).dp.roundToPx(), 0) })
                    Badge(R.drawable.ic_v2_arrow_right, Modifier.graphicsLayer { alpha = seg(p.value, 0.15f, 0.35f); translationX = (-12 + 12 * seg(p.value, 0.15f, 0.45f)) * density })
                    Doc(b, Modifier.at(p) { IntOffset(80.dp.roundToPx(), 0) }.graphicsLayer { val s = seg(p.value, 0.4f, 0.65f); alpha = s; scaleX = 0.6f + 0.4f * s; scaleY = scaleX }, accent = true)
                }
                Anim.ROTATE -> Doc(icon, Modifier.graphicsLayer { rotationZ = 90f * seg(p.value, 0.25f, 0.6f) }, accent = true)
                Anim.LOCK -> {
                    Doc(R.drawable.ic_document, Modifier)
                    Badge(icon, Modifier.at(p) { t -> IntOffset(18.dp.roundToPx(), ((-60 + 70 * seg(t, 0.15f, 0.5f))).dp.roundToPx()) }.fade(p) { seg(it, 0.15f, 0.3f) })
                }
                Anim.STAMP -> {
                    Doc(R.drawable.ic_document, Modifier)
                    Badge(icon, Modifier.graphicsLayer { val s = seg(p.value, 0.2f, 0.45f); alpha = s; scaleX = 1.8f - 0.8f * s; scaleY = scaleX; translationY = 14f * density })
                }
                Anim.SCAN -> {
                    Doc(icon, Modifier, accent = true)
                    Box(Modifier.size(72.dp, 3.dp).at(p) { t -> IntOffset(0, ((-42 + 84 * sin(Math.PI * seg(t, 0.1f, 0.85f)).toFloat()) ).dp.roundToPx()) }.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
                }
                Anim.REORDER -> {
                    val s = seg(p.value, 0.25f, 0.65f)
                    Page("1", Modifier.at(p) { IntOffset(((-40 + 80 * s)).dp.roundToPx(), (-30 * sin(Math.PI * s)).toFloat().dp.roundToPx()) })
                    Page("2", Modifier.at(p) { IntOffset(((40 - 80 * s)).dp.roundToPx(), (30 * sin(Math.PI * s)).toFloat().dp.roundToPx()) }, accent = true)
                }
            }
        }
    }
}

private fun Modifier.at(p: State<Float>, o: androidx.compose.ui.unit.Density.(Float) -> IntOffset) = offset { o(p.value) }
private fun Modifier.fade(p: State<Float>, a: (Float) -> Float) = graphicsLayer { alpha = a(p.value) }

@Composable
private fun Doc(@DrawableRes icon: Int, modifier: Modifier, small: Boolean = false, accent: Boolean = false) {
    val c = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(modifier.size(if (small) 52.dp else 64.dp, if (small) 68.dp else 84.dp), RoundedCornerShape(10.dp), MaterialTheme.colorScheme.surface, border = BorderStroke(1.5.dp, c), shadowElevation = 3.dp) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(if (small) 24.dp else 30.dp), tint = c) }
    }
}

@Composable
private fun Page(label: String, modifier: Modifier, accent: Boolean = false) {
    val c = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(modifier.size(52.dp, 68.dp), RoundedCornerShape(10.dp), MaterialTheme.colorScheme.surface, border = BorderStroke(1.5.dp, c), shadowElevation = 3.dp) {
        Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.titleLarge, color = c) }
    }
}

@Composable
private fun Badge(@DrawableRes icon: Int, modifier: Modifier) =
    Box(modifier.size(40.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimary)
    }
