package com.utilityapps.pdfx.ui

import android.net.Uri
import com.utilityapps.pdfx.files.persistRecent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.annotation.StringRes
import com.utilityapps.pdfx.R
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.utilityapps.pdfx.data.LibraryRepo
import com.utilityapps.pdfx.engine.edit.RedactorProvider
import com.utilityapps.pdfx.engine.ml.OcrIndexer
import com.utilityapps.pdfx.engine.ml.ScanIndex
import com.utilityapps.pdfx.ui.viewer.SharedPrefsLastPageStore
import com.utilityapps.pdfx.ui.settings.Onboarding
import com.utilityapps.pdfx.ui.settings.SettingsStore
import com.utilityapps.pdfx.ui.theme.PDFXTheme

enum class Pick { PDFS, PDF, IMAGES, CAMERA, PDF_OR_IMAGE, CODE, TEXT, NONE }

enum class Tool(@StringRes val label: Int, val pick: Pick) {
    Merge(R.string.tool_merge, Pick.PDFS),
    Split(R.string.tool_split, Pick.PDF),
    Organize(R.string.tool_organize, Pick.PDF),
    Compress(R.string.tool_compress, Pick.PDF),
    ImagesToPdf(R.string.tool_imagestopdf, Pick.IMAGES),
    PdfToImages(R.string.tool_pdftoimages, Pick.PDF),
    Scan(R.string.tool_scan, Pick.CAMERA),
    Camera(R.string.tool_camera, Pick.CAMERA),
    ExtractText(R.string.tool_extracttext, Pick.PDF_OR_IMAGE),
    QrScan(R.string.tool_qrscan, Pick.CODE),
    Watermark(R.string.tool_watermark, Pick.PDF),
    PageNumbers(R.string.tool_pagenumbers, Pick.PDF),
    RotateAll(R.string.tool_rotateall, Pick.PDF),
    RemovePages(R.string.tool_removepages, Pick.PDF),
    ExtractPages(R.string.tool_extractpages, Pick.PDF),
    Reverse(R.string.tool_reverse, Pick.PDF),
    ResizePages(R.string.tool_resizepages, Pick.PDF),
    Repair(R.string.tool_repair, Pick.PDF),
    Grayscale(R.string.tool_grayscale, Pick.PDF),
    Flatten(R.string.tool_flatten, Pick.PDF),
    Metadata(R.string.tool_metadata, Pick.PDF),
    PdfToText(R.string.tool_pdftotext, Pick.PDF),
    ExtractImages(R.string.tool_extractimages, Pick.PDF),
    AddText(R.string.tool_addtext, Pick.PDF),
    ConvertImage(R.string.tool_convertimage, Pick.IMAGES),
    Crop(R.string.tool_crop, Pick.PDF),
    Sign(R.string.tool_sign, Pick.PDF),
    Lock(R.string.tool_lock, Pick.PDF),
    Unlock(R.string.tool_unlock, Pick.PDF),
    SplitModes(R.string.tool_splitmodes, Pick.PDF),
    InsertPages(R.string.tool_insertpages, Pick.PDF),
    DuplicatePage(R.string.tool_duplicatepage, Pick.PDF),
    NUp(R.string.tool_nup, Pick.PDF),
    Sanitize(R.string.tool_sanitize, Pick.PDF),
    Permissions(R.string.tool_permissions, Pick.PDF),
    TextToPdf(R.string.tool_texttopdf, Pick.TEXT),
    CompressImage(R.string.tool_compressimage, Pick.IMAGES),
    ResizeImage(R.string.tool_resizeimage, Pick.IMAGES),
    RotateCropImage(R.string.tool_rotatecropimage, Pick.IMAGES),
    PdfToLongImage(R.string.tool_pdftolongimage, Pick.PDF),
    Annotate(R.string.tool_annotate, Pick.PDF),
    AddImage(R.string.tool_addimage, Pick.PDF),
    Shapes(R.string.tool_shapes, Pick.PDF),
    Stamp(R.string.tool_stamp, Pick.PDF),
    ReplaceText(R.string.tool_replacetext, Pick.PDF),
    FillForm(R.string.tool_fillform, Pick.PDF),
    FlattenAnnots(R.string.tool_flattenannots, Pick.PDF),
    Redact(R.string.tool_redact, Pick.PDF),
}

sealed interface Screen {
    data object Home : Screen
    data class Viewer(val uri: Uri) : Screen
    data class ToolRun(val tool: Tool, val uris: List<Uri> = emptyList(), val variant: String? = null) : Screen
}

@Composable
fun App(screen: Screen, onScreen: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { LibraryRepo(ctx) }
    val store = remember { SettingsStore(ctx) }
    val s by store.settings.collectAsState()
    LaunchedEffect(Unit) { RedactorProvider.redactor = NormalisedRedactor }
    LaunchedEffect(Unit) { ScanIndex.indexer = object : OcrIndexer { override suspend fun index(path: String, text: String) = repo.indexText(path, text) } }
    PDFXTheme(s.theme, s.dynamicColor) {
        if (!s.onboarded) { Onboarding(onDone = { store.update { it.copy(onboarded = true) } }); return@PDFXTheme }
        BackHandler(screen != Screen.Home) { onScreen(Screen.Home) }
        when (screen) {
            Screen.Home -> MainShell(
                tools = remember(ctx) { Tool.entries.map { defaultToolItem(it.name, ctx.getString(it.label)) } },
                repo = repo, settings = store,
                // "Tool:variant" lets one tool open pre-set (e.g. QrScan:bar).
                onTool = { onScreen(Screen.ToolRun(Tool.valueOf(it.substringBefore(':')), variant = it.substringAfter(':', "").ifEmpty { null })) },
                onOpenFile = { onScreen(Screen.Viewer(it)) },
            )
            is Screen.Viewer -> {
                LaunchedEffect(screen.uri) {
                    val f = withContext(Dispatchers.IO) { runCatching { ctx.persistRecent(screen.uri) }.getOrNull() }
                    if (f != null) repo.record(f.absolutePath, f.name, f.length())
                }
                ViewerScreen(screen.uri, lastPageStore = remember { SharedPrefsLastPageStore(ctx) }) { onScreen(Screen.Home) }
            }
            is Screen.ToolRun -> ToolScreen(screen.tool, screen.uris, { onScreen(Screen.Home) }, variant = screen.variant) { onScreen(Screen.Viewer(it)) }
        }
    }
}
