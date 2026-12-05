package com.utilityapps.pdfx.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import com.utilityapps.pdfx.engine.Ocr
import com.utilityapps.pdfx.engine.suggestName
import androidx.activity.compose.rememberLauncherForActivityResult
import com.utilityapps.pdfx.ui.cloud.CloudSaveSheet
import com.utilityapps.pdfx.ui.cloud.autoUploadResults
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import com.utilityapps.pdfx.ui.components.*
import com.utilityapps.pdfx.ui.toolflow.*
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.res.stringResource
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ads.AdsManager
import com.utilityapps.pdfx.ui.pro.ProConfig
import com.utilityapps.pdfx.ui.pro.ProStore
import com.utilityapps.pdfx.ui.pro.requirePro
import com.utilityapps.pdfx.ui.scan.PageEditor
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.PdfEngine.Level
import com.utilityapps.pdfx.engine.PdfEngine.PageEdit
import com.utilityapps.pdfx.engine.PdfPages
import com.utilityapps.pdfx.engine.parseRanges
import com.utilityapps.pdfx.files.copyTo
import com.utilityapps.pdfx.files.copyToCache
import com.utilityapps.pdfx.files.formatSize
import com.utilityapps.pdfx.files.newOutDir
import com.utilityapps.pdfx.files.share
import com.utilityapps.pdfx.files.zip
import com.utilityapps.pdfx.files.mimeOf
import com.utilityapps.pdfx.files.saveToDownloads
import com.utilityapps.pdfx.engine.edit.EditEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.utilityapps.pdfx.engine.convert.*
import com.utilityapps.pdfx.engine.edit.AnnotEngine
import com.utilityapps.pdfx.engine.optimize.compressDeep
import com.utilityapps.pdfx.engine.organize.*
import com.utilityapps.pdfx.engine.security.*
import com.utilityapps.pdfx.ui.annotate.*

private fun friendly(e: Exception): String = when (e) {
    is InvalidPasswordException -> PdfEngine.str(R.string.ui_err_password)
    is IllegalArgumentException -> e.message ?: PdfEngine.str(R.string.ui_err_invalid)
    is SecurityException -> PdfEngine.str(R.string.ui_err_protected)
    is OutOfMemoryError -> PdfEngine.str(R.string.ui_err_memory)
    else -> PdfEngine.str(R.string.ui_err_generic)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolScreen(tool: Tool, initial: List<Uri>, onBack: () -> Unit, variant: String? = null, onOpen: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Saveable so captured/picked pages survive process death (cache files persist; MainActivity restores the tool).
    val files = rememberSaveable(
        saver = listSaver<SnapshotStateList<File>, String>({ it.map(File::getPath) }, { paths -> mutableStateListOf(*paths.map(::File).filter(File::exists).toTypedArray()) }),
    ) { mutableStateListOf() }
    var pages by remember { mutableStateOf<List<PageEdit>>(emptyList()) }
    var results by remember { mutableStateOf<List<File>>(emptyList()) }
    var cloudSave by remember { mutableStateOf<List<File>?>(null) }
    LaunchedEffect(results) { if (results.isNotEmpty()) autoUploadResults(ctx, results) } // no-op unless the user enabled cloud auto-upload
    LaunchedEffect(results) { if (results.isNotEmpty()) AdsManager.onToolRunCompleted() } // counted for interstitial pacing; shown later, back on Home
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var ranges by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(Level.Medium) }
    var targetKb by remember { mutableStateOf("") }
    var dpi by remember { mutableStateOf(150) }
    var png by remember { mutableStateOf(false) }
    var toSave by remember { mutableStateOf<File?>(null) }
    var capturing by rememberSaveable { mutableStateOf(tool.pick == Pick.CAMERA) }
    var editAt by rememberSaveable { mutableStateOf<Int?>(null) }
    var retakeAt by rememberSaveable { mutableStateOf<Int?>(null) }
    var scanningCode by rememberSaveable { mutableStateOf(tool.pick == Pick.CODE) }
    var searchable by rememberSaveable { mutableStateOf(false) }
    fun setSearchable(v: Boolean) { if (v && ProConfig.SEARCHABLE_PDF_PRO) requirePro("Searchable") { searchable = true } else searchable = v } // OCR text layer is Pro
    var capType by rememberSaveable { mutableStateOf(com.utilityapps.pdfx.ui.scan.CaptureType.Document) }
    var idCard by rememberSaveable { mutableStateOf(false) }
    var extracted by remember { mutableStateOf<String?>(null) }
    val strokes = remember { mutableStateListOf<List<androidx.compose.ui.geometry.Offset>>() }
    var signPos by remember { mutableStateOf(0) }
    var choice by remember { mutableStateOf(0) }
    var showOptions by remember { mutableStateOf(false) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(showOptions) { if (!showOptions) keyboard?.hide() } // the sheet's text field leaves the IME up over the run button
    var showLevel by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    var invalid by remember { mutableStateOf<String?>(null) }
    var showInfo by remember { mutableStateOf(false) }
    var crop by rememberSaveable { mutableStateOf(listOf(0.05f, 0.05f, 0.05f, 0.05f)) }
    var san by remember { mutableStateOf(SanitizeOptions()) }
    var perm by remember { mutableStateOf(com.utilityapps.pdfx.ui.organize.PermissionsOptions()) }
    val pageCount by produceState(0, files.firstOrNull()) {
        val f = files.firstOrNull()
        value = if (f != null && f.extension.equals("pdf", true)) withContext(Dispatchers.IO) { runCatching { PdfEngine.pageCount(f) }.getOrDefault(0) } else 0
    }
    // Metadata: start from what the file already says, so blank fields are not a surprise.
    LaunchedEffect(files.firstOrNull()) {
        val f = files.firstOrNull()
        if (tool == Tool.Metadata && f != null) runCatching { withContext(Dispatchers.IO) { PdfEngine.metadata(f) } }.getOrNull()?.let { (t, a) -> password = t; ranges = a }
    }

    fun guarded(block: suspend () -> Unit) = scope.launch {
        busy = true; error = null; retry = block
        try { block() } catch (e: IllegalArgumentException) {
            // A require() message is "fix your input", not a failure: say it briefly and reopen Options where it can be fixed.
            val msg = e.message
            if (msg != null) invalid = msg else error = friendly(e)
        } catch (e: InvalidPasswordException) { // also "fix your input": straight back to the password field
            android.widget.Toast.makeText(ctx, friendly(e), android.widget.Toast.LENGTH_LONG).show(); if (tool !in NO_OPTIONS) showOptions = true else error = friendly(e)
        } catch (e: Exception) { error = friendly(e) }
        busy = false
    }

    fun add(uris: List<Uri>) {
        var list = uris
        if ((tool.pick == Pick.PDFS || tool.pick == Pick.IMAGES) && !ProStore.isPro) { // free batch cap
            val room = (ProConfig.FREE_BATCH_LIMIT - files.size).coerceAtLeast(0)
            if (list.size > room) { list = list.take(room); android.widget.Toast.makeText(ctx, ctx.getString(R.string.pro_batch_limit, ProConfig.FREE_BATCH_LIMIT), android.widget.Toast.LENGTH_LONG).show(); ProStore.showDialog() }
        }
        if (list.isEmpty()) return
        guarded {
            val copies = withContext(Dispatchers.IO) { list.map { ctx.copyToCache(it) } }
            if (tool.pick == Pick.PDFS || tool.pick == Pick.IMAGES) files += copies else { files.clear(); files += copies }
            if (tool == Tool.Organize) pages = loadPages(copies.first())
        }
    }
    LaunchedEffect(Unit) {
        add(initial)
        if (tool == Tool.Organize && initial.isEmpty() && files.isNotEmpty()) guarded { pages = loadPages(files.first()) }
    }

    val pickPdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { add(it) }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> add(listOf(u)) } }
    val pickText = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> add(listOf(u)) } }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { add(it) }
    val save = rememberLauncherForActivityResult(object : ActivityResultContracts.CreateDocument("*/*") {
        override fun createIntent(context: android.content.Context, input: String) = super.createIntent(context, input).setType(toSave?.let(::mimeOf) ?: "*/*")
    }) { uri ->
        val f = toSave
        if (uri != null && f != null) guarded { withContext(Dispatchers.IO) { ctx.copyTo(f, uri) } }
    }
    /** System "save as" picker; several results go as one ZIP. */
    fun saveAs() = guarded {
        val f = results.singleOrNull() ?: withContext(Dispatchers.IO) { zip(results, File(ctx.newOutDir(), "pdfx_output.zip")) }
        toSave = f
        save.launch(f.name)
    }

    /** images -> PDF named from OCR text when [searchable]. Blocking. */
    fun buildPdf(images: List<File>, fallback: String, perPage: Int = 1): File {
        val out = ctx.newOutDir()
        val tmp = File(out, "tmp.pdf")
        val text = PdfEngine.imagesToPdf(images, tmp, searchable, perPage)
        return File(out, suggestName(text, fallback) + ".pdf").also { tmp.renameTo(it) }
    }

    fun pick() = when (tool.pick) {
        Pick.PDFS -> pickPdfs.launch(arrayOf("application/pdf"))
        Pick.PDF -> pickPdf.launch(arrayOf("application/pdf"))
        Pick.IMAGES -> pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        Pick.CAMERA -> capturing = true
        Pick.TEXT -> pickText.launch(arrayOf("text/plain"))
        Pick.WORD -> pickText.launch(arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/msword"))
        Pick.SHEET -> pickText.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel"))
        Pick.SLIDES -> pickText.launch(arrayOf("application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.ms-powerpoint"))
        Pick.PDF_OR_IMAGE -> pickPdf.launch(arrayOf("application/pdf", "image/*"))
        Pick.CODE -> scanningCode = true
        Pick.NONE -> Unit
    }

    fun run() {
        if (tool in PAGE_RANGE_TOOLS || tool in SINGLE_PAGE_TOOLS) pageError(ctx, tool, ranges, pageCount)?.let { invalid = it; return }
        guarded { results = withContext(Dispatchers.IO) {
            val out = ctx.newOutDir()
            val src = files.firstOrNull()
            val base = src?.nameWithoutExtension ?: "output"
            when (tool) {
                Tool.Merge -> { require(files.size >= 2) { ctx.getString(R.string.ui_err_pick_two) }; listOf(File(out, "merged.pdf").also { PdfEngine.merge(files.toList(), it) }) }
                Tool.Split -> listOf(src!!).let { PdfEngine.split(src, parseRanges(ranges, PdfEngine.pageCount(src)), out) }
                Tool.Organize -> { require(pages.isNotEmpty()) { ctx.getString(R.string.ui_err_keep_page) }; listOf(File(out, "${base}_organized.pdf").also { PdfEngine.organize(src!!, pages, it) }) }
                Tool.Compress -> {
                    val target = targetKb.trim().takeIf { it.isNotEmpty() }?.let { requireNotNull(it.toLongOrNull()) { ctx.getString(R.string.ui_err_target_kb) } * 1024 }
                    listOf(File(out, "${base}_compressed.pdf").also { compressDeep(src!!, it, level, target) })
                }
                Tool.ImagesToPdf, Tool.Camera, Tool.Scan -> {
                    require(files.isNotEmpty()) { ctx.getString(R.string.ui_err_add_image) }
                    listOf(buildPdf(files.toList(), when (tool) { Tool.Camera -> "camera"; Tool.Scan -> "scan"; else -> "images" }, if (idCard) 2 else 1))
                }
                Tool.ExtractText -> Ocr.extractText(src!!).let { t -> extracted = t; listOf(File(out, "$base.txt").also { it.writeText(t) }) }
                Tool.PdfToImages -> PdfEngine.pdfToImages(src!!, dpi, png, out)
                Tool.Lock -> { require(password.isNotEmpty()) { ctx.getString(R.string.ui_err_enter_password) }; listOf(File(out, "${base}_locked.pdf").also { PdfEngine.lock(src!!, it, password) }) }
                Tool.Watermark -> { require(password.isNotBlank()) { ctx.getString(R.string.ui_err_watermark_text) }; listOf(File(out, "${base}_watermarked.pdf").also { PdfEngine.watermark(src!!, it, password.trim()) }) }
                Tool.PageNumbers -> listOf(File(out, "${base}_numbered.pdf").also { PdfEngine.pageNumbers(src!!, it) })
                Tool.RotateAll -> listOf(File(out, "${base}_rotated.pdf").also { f -> PdfEngine.organize(src!!, List(PdfEngine.pageCount(src)) { PageEdit(it, listOf(90, 180, 270)[choice]) }, f) })
                Tool.RemovePages -> {
                    val n = PdfEngine.pageCount(src!!)
                    val drop = parseRanges(ranges, n).flatMap { it.toList() }.toSet()
                    val keep = (1..n).filter { it !in drop }
                    require(keep.isNotEmpty()) { ctx.getString(R.string.ui_err_remove_all) }
                    listOf(File(out, "${base}_trimmed.pdf").also { PdfEngine.organize(src, keep.map { PageEdit(it - 1, 0) }, it) })
                }
                Tool.ExtractPages -> listOf(File(out, "${base}_extract.pdf").also { f ->
                    PdfEngine.organize(src!!, parseRanges(ranges, PdfEngine.pageCount(src)).flatMap { it.toList() }.map { PageEdit(it - 1, 0) }, f)
                })
                Tool.Reverse -> listOf(File(out, "${base}_reversed.pdf").also { f -> PdfEngine.organize(src!!, (PdfEngine.pageCount(src) - 1 downTo 0).map { PageEdit(it, 0) }, f) })
                Tool.ResizePages -> listOf(File(out, "${base}_resized.pdf").also { PdfEngine.resizePages(src!!, it, listOf(PDRectangle.A4, PDRectangle.A3, PDRectangle.A5, PDRectangle.LETTER, PDRectangle.LEGAL)[choice]) })
                Tool.Repair -> listOf(File(out, "${base}_repaired.pdf").also { PdfEngine.repair(src!!, it) })
                Tool.Grayscale -> listOf(File(out, "${base}_gray.pdf").also { PdfEngine.rasterize(src!!, it, gray = true) })
                Tool.Flatten -> listOf(File(out, "${base}_flat.pdf").also { PdfEngine.rasterize(src!!, it, gray = false) })
                Tool.Metadata -> listOf(File(out, "${base}_meta.pdf").also { PdfEngine.setMetadata(src!!, it, password, ranges) })
                Tool.PdfToText -> PdfEngine.text(src!!).let { t -> extracted = t; listOf(File(out, "$base.txt").also { it.writeText(t) }) }
                Tool.ExtractImages -> PdfEngine.extractImages(src!!, out).also { require(it.isNotEmpty()) { ctx.getString(R.string.ui_err_no_images) } }
                Tool.AddText -> { require(password.isNotBlank()) { ctx.getString(R.string.ui_err_enter_text) }; listOf(File(out, "${base}_text.pdf").also { PdfEngine.stampText(src!!, it, password.trim(), choice) }) }
                Tool.ConvertImage -> {
                    require(files.isNotEmpty()) { ctx.getString(R.string.ui_err_add_image) }
                    val maxSide = ranges.trim().takeIf { it.isNotEmpty() }?.let { requireNotNull(it.toIntOrNull()?.takeIf { v -> v > 0 }) { ctx.getString(R.string.ui_err_max_px) } }
                    val (fmt, ext) = listOf(Bitmap.CompressFormat.JPEG to "jpg", Bitmap.CompressFormat.PNG to "png", Bitmap.CompressFormat.WEBP to "webp")[choice]
                    files.mapIndexed { i, f -> File(out, "${f.nameWithoutExtension}_$i.$ext").also { PdfEngine.convertImage(f, it, maxSide, fmt, (level.quality * 100 + 15).toInt()) } }
                }
                Tool.Crop -> {
                    require(crop.any { it > 0f }) { ctx.getString(R.string.v2_err_crop_none) }
                    val (l, t, r, b) = crop
                    listOf(File(out, "${base}_cropped.pdf").also { PdfEngine.crop(src!!, it, l, t, r, b) })
                }
                Tool.Sign -> {
                    require(strokes.isNotEmpty()) { ctx.getString(R.string.ui_err_draw_sig) }
                    val page = requireNotNull(ranges.ifBlank { "1" }.trim().toIntOrNull()) { ctx.getString(R.string.ui_err_page_num) }
                    listOf(File(out, "${base}_signed.pdf").also { PdfEngine.sign(src!!, it, renderSignature(strokes.toList()), page, signPos) })
                }
                Tool.Unlock -> listOf(File(out, "${base}_unlocked.pdf").also { PdfEngine.unlock(src!!, it, password) })
                Tool.SplitModes -> splitPages(src!!, SplitOptions(SplitKind.entries[choice], ranges.toIntOrNull()?.coerceAtLeast(1) ?: 2, ranges.toIntOrNull()?.coerceAtLeast(1) ?: 5), out)
                Tool.InsertPages -> listOf(File(out, "${base}_inserted.pdf").also { insertPages(src!!, null, (ranges.toIntOrNull() ?: 1) - 1, it) })
                Tool.DuplicatePage -> listOf(File(out, "${base}_dup.pdf").also { duplicatePage(src!!, it, (ranges.toIntOrNull() ?: 1) - 1) })
                Tool.NUp -> listOf(File(out, "${base}_nup.pdf").also { nUp(src!!, it, listOf(2, 4, 6, 9)[choice]) })
                Tool.Sanitize -> listOf(File(out, "${base}_clean.pdf").also { run { require(san.metadata || san.javaScript || san.attachments || san.links || san.annotations || san.formFields) { ctx.getString(R.string.v2_err_pick_one) }; sanitize(src!!, it, san) } })
                Tool.Permissions -> { require(perm.ownerPassword.isNotEmpty()) { ctx.getString(R.string.ui_err_owner_pw) }; listOf(File(out, "${base}_restricted.pdf").also { setPermissions(src!!, it, perm.ownerPassword, perm.allowPrint, perm.allowCopy, perm.allowEdit) }) }
                Tool.TextToPdf -> listOf(File(out, "$base.pdf").also { TextToPdf.convert(src!!, it) })
                Tool.WordToPdf, Tool.ExcelToPdf, Tool.PptToPdf -> listOf(File(out, "$base.pdf").also { OfficeToPdf.convert(src!!, it) })
                Tool.PdfToWord -> listOf(File(out, "$base.docx").also { PdfToOffice.toDocx(src!!, it) })
                Tool.PdfToExcel -> listOf(File(out, "$base.xlsx").also { PdfToOffice.toXlsx(src!!, it) })
                Tool.PdfToPpt -> listOf(File(out, "$base.pptx").also { PdfToOffice.toPptx(src!!, it) })
                Tool.CompressImage -> { require(files.isNotEmpty()) { ctx.getString(R.string.ui_err_add_image) }; val kb = listOf(20, 50, 100, 200, 500, 1024)[choice]; files.map { f -> File(out, "${f.nameWithoutExtension}_${kb}kb.jpg").also { ImageTools.compressToSize(f, it, kb * 1024L) } } }
                Tool.ResizeImage -> {
                    require(files.isNotEmpty()) { ctx.getString(R.string.ui_err_add_image) }
                    val px = requireNotNull(ranges.toIntOrNull()?.takeIf { it in 1..10000 }) { ctx.getString(R.string.ui_err_longest_px) }
                    val ratio = RATIOS[choice.coerceIn(RATIOS.indices)]
                    files.mapIndexed { i, f ->
                        File(out, "${f.nameWithoutExtension}_$i.jpg").also {
                            if (ratio == null) ImageTools.resize(f, it, ResizeSpec.LongestSide(px)) else ImageTools.resizeCover(f, it, px, (px * ratio.second / ratio.first).coerceAtLeast(1))
                        }
                    }
                }
                Tool.RotateCropImage -> { require(files.isNotEmpty()) { ctx.getString(R.string.ui_err_add_image) }; files.mapIndexed { i, f -> File(out, "${f.nameWithoutExtension}_$i.jpg").also { ImageTools.transform(f, it, rotate = if (choice < 3) listOf(90, 180, 270)[choice] else 0, flip = if (choice == 3) Flip.HORIZONTAL else if (choice == 4) Flip.VERTICAL else Flip.NONE) } } }
                Tool.PdfToLongImage -> PdfLongImage.render(src!!, out, base)
                Tool.FlattenAnnots -> listOf(File(out, "${base}_flat.pdf").also { AnnotEngine.flatten(src!!, it) })
                Tool.ReplaceText -> listOf(File(out, "${base}_replaced.pdf").also { f ->
                    val n = EditEngine.replaceAll(src!!, f, password, ranges)
                    withContext(Dispatchers.Main) { android.widget.Toast.makeText(ctx, ctx.resources.getQuantityString(R.plurals.v2_replaced, n, n), android.widget.Toast.LENGTH_LONG).show() }
                })
                Tool.Annotate, Tool.AddImage, Tool.Shapes, Tool.Stamp, Tool.FillForm, Tool.Redact, Tool.QrScan -> emptyList()
            }
        } }
    }

    if (scanningCode) {
        CodeScan(startOnBar = variant == "bar", onResult = { extracted = it; scanningCode = false }) { scanningCode = false; if (extracted == null) onBack() }
        return
    }

    editAt?.let { at ->
        if (at in files.indices) {
            // Right after a capture the editor is a review: back = next page, Retake = discard and reshoot, Done = finish scanning.
            val review = capturing && retakeAt == null
            PageEditor(files, at, { editAt = null },
                onRetake = if (review) ({ i -> files.removeAt(i); editAt = null }) else null,
                onDone = if (review) ({ editAt = null; capturing = false }) else null)
            return
        }
        editAt = null
    }

    if (capturing) {
        CameraCapture(
            files, searchable, ::setSearchable,
            onCaptured = { f ->
                val at = retakeAt
                if (at != null && at in files.indices) { files[at] = f; retakeAt = null; capturing = false } else { files += f; editAt = files.lastIndex }
            },
            initialType = capType, onType = { capType = it },
        ) { retakeAt = null; capturing = false; if (tool == Tool.Scan && files.isEmpty()) onBack() }
        return
    }

    val editDone: (File) -> Unit = { results = listOf(it) }
    if (results.isEmpty() && files.isNotEmpty() && tool in EDIT_TOOLS) {
        val f = files.first()
        when (tool) {
            Tool.Annotate -> AnnotateScreen(f, editDone, onBack)
            Tool.AddImage -> PlaceScreen(f, PlaceMode.Image, editDone, onBack)
            Tool.Shapes -> PlaceScreen(f, PlaceMode.Shape, editDone, onBack)
            Tool.Stamp -> PlaceScreen(f, PlaceMode.Stamp, editDone, onBack)
            Tool.FillForm -> FormScreen(f, editDone, onBack)
            Tool.Redact -> RedactScreen(f, editDone, onBack)
            else -> Unit
        }
        return
    }
    val multi = tool == Tool.Merge || tool == Tool.ImagesToPdf || tool == Tool.Camera || tool == Tool.Scan
    val images = tool == Tool.ImagesToPdf || tool == Tool.Camera || tool == Tool.Scan
    val primaryPick = tool.pick == Pick.NONE || tool.pick == Pick.CAMERA || tool.pick == Pick.CODE
    val label = stringResource(tool.label)
    val runLabel = if (multi && files.size > 1) stringResource(R.string.tf_run_count, label, files.size) else label
    Scaffold(
        topBar = {
            androidx.compose.material3.Surface(shadowElevation = 4.dp) {
                TopAppBar(
                    title = { Text(label) },
                    navigationIcon = { IconButton(onBack) { Icon(painterResource(R.drawable.ic_tf_arrow_back), stringResource(R.string.ui_back)) } },
                    actions = { IconButton({ showInfo = true }) { Icon(painterResource(R.drawable.ic_info), stringResource(R.string.v2_about_tool)) } },
                )
            }
        },
        bottomBar = {
            if (tool != Tool.QrScan) Box(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) { PrimaryButton(runLabel, ::run, enabled = !busy && files.size >= (if (tool == Tool.Merge) 2 else 1)) }
        },
    ) { pad ->
        Column(Modifier.padding(pad).padding(start = 16.dp, end = 16.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolHeader(tool)
            extracted?.let { t ->
                SelectionContainer(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { Text(t.ifBlank { stringResource(R.string.ui_no_text) }) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", t)) }) { Text(stringResource(R.string.ui_copy)) }
                    // Only web links: never hand arbitrary scanned URIs (intent:, tel:, …) to the system.
                    if (tool == Tool.QrScan && (t.startsWith("https://") || t.startsWith("http://"))) {
                        OutlinedButton({ try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t))) } catch (e: ActivityNotFoundException) { error = ctx.getString(R.string.ui_err_no_app) } }) { Text(stringResource(R.string.ui_open_link)) }
                    }
                }
            }
            if (tool.pick == Pick.NONE || files.isEmpty()) {
                if (primaryPick) PrimaryButton(stringResource(when (tool) { Tool.Scan, Tool.Camera -> R.string.ui_open_camera; Tool.QrScan -> R.string.ui_scan_code; else -> R.string.ui_choose_files }), ::pick, enabled = !busy)
                else AddFilesButton(stringResource(R.string.ui_choose_files), ::pick, enabled = !busy)
            }
            if (tool == Tool.Organize) {
                if (pages.isNotEmpty()) OrganizeGrid(files.first(), pages, { pages = it }, Modifier.weight(1f))
            } else {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ReorderColumn(files.toList(), { it.path }, { a, b -> files.add(b, files.removeAt(a)) }) { i, f ->
                        FileCard(
                            f, if (images) stringResource(R.string.ui_page_n, i + 1) else f.name, thumb = images || tool.pick == Pick.IMAGES, handle = if (multi && files.size > 1) handle else null,
                            onRemove = { files.remove(f) },
                            onOpen = if (images && tool != Tool.ImagesToPdf) ({ editAt = files.indexOf(f) }) else null,
                        ) { if (tool == Tool.Camera) TextButton({ retakeAt = files.indexOf(f); capturing = true }, contentPadding = PaddingValues(4.dp)) { Text(stringResource(R.string.ui_retake)) } }
                    }
                    if (multi && files.size > 1) Text(stringResource(R.string.v2_drag_hint), style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                    if (files.isNotEmpty() && multi) AddFilesButton(stringResource(R.string.tf_add_files), ::pick)
                    if (tool == Tool.Compress) {
                        OptionRow(stringResource(R.string.tf_compress_level), levelLabel(level)) { showLevel = true }
                        OptionRow(stringResource(R.string.tf_target_size), targetKb.ifBlank { stringResource(R.string.tf_not_set) }) { showOptions = true }
                    } else if (tool !in NO_OPTIONS) {
                        OptionRow(optionTitle(tool), optionSummary(tool, ranges, password, dpi, png, choice, pageCount, crop, san, perm, level)) { showOptions = true }
                    }
                }
            }
        }
    }

    if (showLevel) {
        val names = Level.entries.associateWith { levelLabel(it) }; val subs = Level.entries.associateWith { levelSub(it) }
        ChoiceSheet(stringResource(R.string.tf_compress_level), Level.entries, level, { names.getValue(it) }, { level = it }, { showLevel = false }, sub = { subs[it] })
    }
    if (showOptions) PdfxSheet({ showOptions = false }, if (tool == Tool.Compress) label else optionTitle(tool)) {
        when (tool) {
            in PAGE_RANGE_TOOLS -> PageRangeInput(tool, ranges, { ranges = it }, pageCount)
            Tool.InsertPages, Tool.DuplicatePage, Tool.Sign -> PageNumberInput(ranges, { ranges = it }, pageCount, stringResource(if (tool == Tool.InsertPages) R.string.org_insert_before else R.string.org_page_number))
            Tool.Crop -> files.firstOrNull()?.let { CropPicker(it, crop) { c -> crop = c } }
            Tool.Sanitize -> com.utilityapps.pdfx.ui.organize.SanitizeOptionsUi(san) { san = it }
            Tool.Permissions -> com.utilityapps.pdfx.ui.organize.PermissionsOptionsUi(perm) { perm = it }
            else -> Options(tool, ranges, { ranges = it }, password, { password = it }, level, { level = it }, targetKb, { targetKb = it }, dpi, { dpi = it }, png, { png = it }, choice, { choice = it })
        }
        if (tool == Tool.Sign) {
            Text(stringResource(R.string.ui_sign_below))
            SignaturePad(strokes)
            OutlinedButton({ strokes.clear() }) { Text(stringResource(R.string.ui_clear)) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(stringResource(R.string.ui_pos_bottom_right), stringResource(R.string.ui_pos_bottom_left), stringResource(R.string.ui_pos_centre)).forEachIndexed { i, l -> FilterChip(signPos == i, { signPos = i }, { Text(l) }) }
            }
        }
        if (images) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(searchable, { setSearchable(!searchable) }, { Text(stringResource(R.string.ui_searchable)) })
                FilterChip(idCard, { idCard = !idCard }, { Text(stringResource(R.string.ui_id_card)) })
            }
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton(stringResource(android.R.string.ok), {
            val err = if (tool in PAGE_RANGE_TOOLS || tool in SINGLE_PAGE_TOOLS) pageError(ctx, tool, ranges, pageCount) else null
            if (err != null) invalid = err else showOptions = false
        })
    }
    if (showInfo) ToolInfoSheet(tool, tool !in NO_OPTIONS) { showInfo = false }
    invalid?.let { msg -> InvalidInputDialog(msg) { invalid = null; if (tool !in NO_OPTIONS && !showOptions) showOptions = true } }
    if (busy) ProgressSheet()
    else error?.let { ErrorSheet(it, { retry?.let { b -> guarded(b) } }, { error = null }) }
    cloudSave?.let { CloudSaveSheet(it) { cloudSave = null } }
    if (results.isNotEmpty() && !busy) {
        ResultSheet(
            results, files.firstOrNull()?.takeIf { tool == Tool.Compress },
            onOpen = results.singleOrNull()?.takeIf { it.extension == "pdf" }?.let { f -> { onOpen(Uri.fromFile(f)) } },
            onShare = { ctx.share(results) },
            onCloud = { cloudSave = results },
            onSave = {
                if (android.os.Build.VERSION.SDK_INT >= 29) guarded {
                    val where = withContext(Dispatchers.IO) { ctx.saveToDownloads(results) }
                    android.widget.Toast.makeText(ctx, ctx.resources.getQuantityString(R.plurals.v2_saved_to, results.size, results.size, where), android.widget.Toast.LENGTH_LONG).show()
                } else saveAs()
            },
            onSaveAs = ::saveAs,
            onDismiss = { results = emptyList() },
        )
    }
}

private val NO_OPTIONS = setOf(
    Tool.Merge, Tool.Organize, Tool.PageNumbers, Tool.Reverse, Tool.Repair, Tool.Grayscale, Tool.Flatten, Tool.PdfToText, Tool.ExtractImages,
    Tool.TextToPdf, Tool.PdfToLongImage, Tool.FlattenAnnots, Tool.ExtractText, Tool.QrScan,
    Tool.WordToPdf, Tool.ExcelToPdf, Tool.PptToPdf, Tool.PdfToWord, Tool.PdfToExcel, Tool.PdfToPpt,
)

@Composable
private fun levelLabel(l: Level) = stringResource(when (l) { Level.Low -> R.string.tf_level_low; Level.Medium -> R.string.tf_level_medium; Level.High -> R.string.tf_level_high })

@Composable
private fun levelSub(l: Level) = stringResource(when (l) { Level.Low -> R.string.tf_level_low_sub; Level.Medium -> R.string.tf_level_medium_sub; Level.High -> R.string.tf_level_high_sub })

@Composable private fun rotateLabels() = listOf(stringResource(R.string.ui_rot_right), stringResource(R.string.ui_rot_180), stringResource(R.string.ui_rot_left))
@Composable private fun posLabels() = listOf(R.string.ui_pos_top_left, R.string.ui_pos_top, R.string.ui_pos_top_right, R.string.ui_pos_bottom_left, R.string.ui_pos_bottom, R.string.ui_pos_bottom_right).map { stringResource(it) }
@Composable private fun splitLabels() = listOf(R.string.ui_split_every_n, R.string.ui_split_odd_even, R.string.ui_split_by_size, R.string.ui_split_bookmarks).map { stringResource(it) }
@Composable private fun imgTransformLabels() = rotateLabels() + listOf(stringResource(R.string.ui_flip_lr), stringResource(R.string.ui_flip_ud))
private val PAGE_SIZES = listOf("A4", "A3", "A5", "Letter", "Legal")
private val IMG_KB = listOf("20 KB", "50 KB", "100 KB", "200 KB", "500 KB", "1 MB")

/** Heading of the options card and sheet: says what is being chosen instead of a generic "Options". */
@Composable
private fun optionTitle(tool: Tool): String = stringResource(when (tool) {
    Tool.Split -> R.string.v2_split_ranges
    Tool.RemovePages -> R.string.v2_pages_to_remove
    Tool.ExtractPages -> R.string.v2_pages_to_extract
    Tool.Sign, Tool.DuplicatePage -> R.string.org_page_number
    Tool.InsertPages -> R.string.org_insert_before
    Tool.Lock, Tool.Unlock -> R.string.ui_password
    Tool.Permissions -> R.string.v2_restrictions
    Tool.RotateAll, Tool.RotateCropImage -> R.string.v2_rotation
    Tool.ResizePages -> R.string.v2_page_size
    Tool.Crop -> R.string.v2_crop_area
    Tool.Sanitize -> R.string.v2_remove_items
    Tool.ReplaceText -> R.string.v2_find_replace
    Tool.ResizeImage -> R.string.v2_output_size
    Tool.ConvertImage -> R.string.v2_format
    Tool.CompressImage -> R.string.tf_target_size
    Tool.Watermark -> R.string.v2_watermark_text
    Tool.AddText -> R.string.v2_text_position
    Tool.Metadata -> R.string.v2_doc_info
    Tool.NUp -> R.string.v2_layout
    Tool.SplitModes -> R.string.v2_split_how
    Tool.PdfToImages -> R.string.v2_image_quality
    else -> R.string.tf_options
})

@Composable
private fun optionSummary(
    tool: Tool, ranges: String, password: String, dpi: Int, png: Boolean, choice: Int, pageCount: Int,
    crop: List<Float>, san: SanitizeOptions, perm: com.utilityapps.pdfx.ui.organize.PermissionsOptions, level: Level,
): String {
    val ctx = LocalContext.current
    val notSet = stringResource(R.string.tf_not_set)
    return when (tool) {
        Tool.PdfToImages -> stringResource(R.string.tf_dpi_format, dpi, if (png) "PNG" else "JPG")
        Tool.Split, Tool.RemovePages, Tool.ExtractPages -> describeRanges(ctx, ranges, pageCount)?.let { if (tool == Tool.Split) stringResource(R.string.v2_split_files, it) else it } ?: ranges.ifBlank { notSet }
        Tool.Sign, Tool.InsertPages, Tool.DuplicatePage -> stringResource(R.string.v2_page_n_of, ranges.ifBlank { "1" }, pageCount)
        Tool.Lock, Tool.Unlock -> if (password.isEmpty()) notSet else "••••••"
        Tool.Permissions -> if (perm.ownerPassword.isEmpty()) notSet else listOf(perm.allowPrint to R.string.v2_print, perm.allowCopy to R.string.v2_copy, perm.allowEdit to R.string.v2_edit)
            .joinToString(" · ") { (on, l) -> (if (on) "✓ " else "✗ ") + ctx.getString(l) }
        Tool.Watermark -> password.ifBlank { notSet }
        Tool.AddText -> if (password.isBlank()) notSet else "“${password.trim()}” · ${posLabels()[choice.coerceIn(0, 5)]}"
        Tool.Metadata -> listOf(password, ranges).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { notSet }
        Tool.RotateAll -> rotateLabels()[choice.coerceIn(0, 2)]
        Tool.RotateCropImage -> imgTransformLabels()[choice.coerceIn(0, 4)]
        Tool.ResizePages -> PAGE_SIZES[choice.coerceIn(PAGE_SIZES.indices)]
        Tool.ConvertImage -> listOf("JPG", "PNG", "WebP")[choice.coerceIn(0, 2)] + " · " + stringResource(R.string.ui_quality, level.name)
        Tool.Crop -> stringResource(R.string.v2_crop_values, (crop[0] * 100).toInt(), (crop[1] * 100).toInt(), (crop[2] * 100).toInt(), (crop[3] * 100).toInt())
        Tool.SplitModes -> splitLabels()[choice.coerceIn(0, 3)] + (if (choice == 0 || choice == 2) " · ${ranges.ifBlank { if (choice == 0) "2" else "5" }}" else "")
        Tool.NUp -> stringResource(R.string.ui_per_sheet, listOf(2, 4, 6, 9)[choice.coerceIn(0, 3)])
        Tool.Sanitize -> listOf(san.metadata to R.string.v2_san_meta, san.javaScript to R.string.v2_san_js, san.attachments to R.string.v2_san_files, san.links to R.string.v2_san_links, san.annotations to R.string.v2_san_comments, san.formFields to R.string.v2_san_fields)
            .filter { it.first }.joinToString(", ") { ctx.getString(it.second) }.ifBlank { notSet }
        Tool.CompressImage -> stringResource(R.string.ui_under, IMG_KB[choice.coerceIn(IMG_KB.indices)])
        Tool.ResizeImage -> {
            val px = ranges.toIntOrNull()
            val r = RATIOS[choice.coerceIn(RATIOS.indices)]
            when { px == null -> notSet; r == null -> stringResource(R.string.v2_longest_side, px); else -> "$px × ${px * r.second / r.first} px (${r.first}:${r.second})" }
        }
        Tool.ReplaceText -> if (password.isBlank()) notSet else "“$password” → “$ranges”"
        else -> stringResource(R.string.tf_options_default)
    }
}

private val EDIT_TOOLS = setOf(Tool.Annotate, Tool.AddImage, Tool.Shapes, Tool.Stamp, Tool.FillForm, Tool.Redact)

/** Resize presets as width:height; null keeps the image's own ratio (the number is then the longest side). */
private val RATIOS = listOf(null, 1 to 1, 4 to 5, 4 to 3, 3 to 4, 16 to 9, 9 to 16, 3 to 2, 2 to 3)

private suspend fun loadPages(file: File) = withContext(Dispatchers.IO) { PdfPages(file).use { p -> List(p.count) { PageEdit(it, 0) } } }

@Composable
private fun Options(
    tool: Tool,
    ranges: String, setRanges: (String) -> Unit,
    password: String, setPassword: (String) -> Unit,
    level: Level, setLevel: (Level) -> Unit,
    targetKb: String, setTargetKb: (String) -> Unit,
    dpi: Int, setDpi: (Int) -> Unit,
    png: Boolean, setPng: (Boolean) -> Unit,
    choice: Int, setChoice: (Int) -> Unit,
) {
    when (tool) {
        Tool.Split -> OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.ui_opt_pages_split)) }, modifier = Modifier.fillMaxWidth())
        Tool.Compress -> {
            OutlinedTextField(targetKb, setTargetKb, label = { Text(stringResource(R.string.ui_opt_target_kb)) }, modifier = Modifier.fillMaxWidth())
        }
        Tool.PdfToImages -> {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(100, 150, 300).forEach { FilterChip(dpi == it, { setDpi(it) }, { Text(stringResource(R.string.ui_dpi, it)) }) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!png, { setPng(false) }, { Text("JPG") })
                FilterChip(png, { setPng(true) }, { Text("PNG") })
            }
        }
        Tool.Lock, Tool.Unlock -> PasswordField(password, setPassword, stringResource(R.string.ui_password))
        Tool.ReplaceText -> {
            OutlinedTextField(password, setPassword, label = { Text(stringResource(R.string.v2_find_text)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.v2_replace_with)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.v2_replace_note), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        }
        Tool.RotateAll -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { rotateLabels().forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
        Tool.RemovePages, Tool.ExtractPages -> OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.ui_opt_pages)) }, modifier = Modifier.fillMaxWidth())
        Tool.ResizePages -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { PAGE_SIZES.forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
        Tool.Metadata -> {
            OutlinedTextField(password, setPassword, label = { Text(stringResource(R.string.ui_opt_title)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.ui_opt_author)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        Tool.AddText -> {
            OutlinedTextField(password, setPassword, label = { Text(stringResource(R.string.ui_opt_text_every)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(stringResource(R.string.ui_pos_top_left), stringResource(R.string.ui_pos_top), stringResource(R.string.ui_pos_top_right)).forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(stringResource(R.string.ui_pos_bottom_left), stringResource(R.string.ui_pos_bottom), stringResource(R.string.ui_pos_bottom_right)).forEachIndexed { i, l -> FilterChip(choice == i + 3, { setChoice(i + 3) }, { Text(l) }) } }
        }
        Tool.ConvertImage -> {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("JPG", "PNG", "WebP").forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Level.entries.forEach { FilterChip(level == it, { setLevel(it) }, { Text(stringResource(R.string.ui_quality, it.name)) }) } }
            OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.ui_opt_longest_blank)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        Tool.Crop -> OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.ui_opt_trim)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Tool.Sign -> OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.ui_opt_sign_page)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Tool.Watermark -> OutlinedTextField(password, setPassword, label = { Text(stringResource(R.string.ui_opt_wm_text)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Tool.SplitModes -> {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(stringResource(R.string.ui_split_every_n), stringResource(R.string.ui_split_odd_even), stringResource(R.string.ui_split_by_size), stringResource(R.string.ui_split_bookmarks)).forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
            if (choice == 0 || choice == 2) OutlinedTextField(ranges, setRanges, label = { Text(if (choice == 0) stringResource(R.string.ui_opt_pages_per_file) else stringResource(R.string.ui_opt_max_mb)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        Tool.InsertPages, Tool.DuplicatePage -> OutlinedTextField(ranges, setRanges, label = { Text(stringResource(R.string.ui_opt_page_num)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Tool.NUp -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(2, 4, 6, 9).forEachIndexed { i, n -> FilterChip(choice == i, { setChoice(i) }, { Text(stringResource(R.string.ui_per_sheet, n)) }) } }
        Tool.Sanitize -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(stringResource(R.string.ui_san_scripts), stringResource(R.string.ui_san_more)).forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
        Tool.Permissions -> {
            OutlinedTextField(password, setPassword, label = { Text(stringResource(R.string.ui_opt_owner_pw)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(stringResource(R.string.ui_perm_no_print), stringResource(R.string.ui_perm_allow_print)).forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
            Text(stringResource(R.string.ui_perm_note))
        }
        Tool.CompressImage -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { IMG_KB.forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(stringResource(R.string.ui_under, l)) }) } }
        Tool.ResizeImage -> {
            val ratio = RATIOS[choice.coerceIn(RATIOS.indices)]
            Text(stringResource(R.string.v2_aspect_ratio), style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RATIOS.forEachIndexed { i, r -> FilterChip(choice == i, { setChoice(i) }, { Text(r?.let { "${it.first}:${it.second}" } ?: stringResource(R.string.v2_original)) }) }
            }
            Text(stringResource(if (ratio == null) R.string.v2_longest_side_label else R.string.v2_width), style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(480, 720, 1080, 1280, 1920).forEach { w -> FilterChip(ranges == "$w", { setRanges("$w") }, { Text("$w") }) }
            }
            OutlinedTextField(ranges, { setRanges(it.filter(Char::isDigit).take(5)) }, label = { Text(stringResource(if (ratio == null) R.string.v2_longest_side_label else R.string.v2_width)) }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                supportingText = { ranges.toIntOrNull()?.let { w -> Text(if (ratio == null) stringResource(R.string.v2_keep_ratio) else stringResource(R.string.v2_result_size, w, w * ratio.second / ratio.first)) } })
        }
        Tool.RotateCropImage -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { imgTransformLabels().forEachIndexed { i, l -> FilterChip(choice == i, { setChoice(i) }, { Text(l) }) } }
        else -> Unit
    }
}

@Composable
private fun OrganizeGrid(file: File, pages: List<PageEdit>, onChange: (List<PageEdit>) -> Unit, modifier: Modifier) {
    val pdf = remember(file) { PdfPages(file) }
    DisposableEffect(pdf) { onDispose { pdf.close() } }
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val current by androidx.compose.runtime.rememberUpdatedState(pages)
    val reorder = rememberGridReorder(grid) { a, b -> onChange(current.toMutableList().also { it.add(b, it.removeAt(a)) }) }
    Text(stringResource(R.string.v2_organize_hint), style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
    LazyVerticalGrid(GridCells.Adaptive(110.dp), modifier.gridReorder(reorder, grid), grid, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(pages, key = { _, p -> p.src }) { i, p ->
            val bmp by produceState<Bitmap?>(null, p.src) { value = withContext(Dispatchers.IO) { pdf.render(p.src, 240) } }
            Card(Modifier.gridItem(reorder, p.src).then(if (reorder.dragKey == p.src) Modifier else Modifier.animateItem())) {
                Column {
                    bmp?.let { Image(it.asImageBitmap(), stringResource(R.string.ui_page_n, p.src + 1), Modifier.fillMaxWidth().aspectRatio(0.75f).rotate(p.rotation.toFloat())) }
                    Text("${i + 1}", Modifier.padding(horizontal = 8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        PageAction(R.drawable.ic_rotate, R.string.ed_rotate, true) { onChange(pages.toMutableList().also { it[i] = p.copy(rotation = (p.rotation + 90) % 360) }) }
                        PageAction(R.drawable.ic_delete, R.string.ui_delete_page, pages.size > 1) { onChange(pages.toMutableList().also { it.removeAt(i) }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageAction(icon: Int, desc: Int, enabled: Boolean, onClick: () -> Unit) =
    androidx.compose.material3.IconButton(onClick, Modifier.size(40.dp), enabled = enabled) { Icon(painterResource(icon), stringResource(desc), Modifier.size(20.dp)) }

/** Password text field with a show/hide eye. */
@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, supporting: String? = null) {
    var shown by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        supportingText = supporting?.let { { Text(it) } },
        visualTransformation = if (shown) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
        trailingIcon = { IconButton({ shown = !shown }) { Icon(painterResource(if (shown) R.drawable.ic_v2_eye_off else R.drawable.ic_v2_eye), stringResource(if (shown) R.string.v2_hide_password else R.string.v2_show_password)) } },
    )
}
