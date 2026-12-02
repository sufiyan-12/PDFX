package com.utilityapps.pdfx.ui

import android.net.Uri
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
import com.utilityapps.pdfx.ui.home.MainShell
import com.utilityapps.pdfx.ui.settings.Onboarding
import com.utilityapps.pdfx.ui.settings.SettingsStore
import com.utilityapps.pdfx.ui.settings.isDark
import com.utilityapps.pdfx.ui.theme.PDFXTheme

enum class Pick { PDFS, PDF, IMAGES, CAMERA, PDF_OR_IMAGE, CODE, TEXT, NONE }

enum class Tool(val label: String, val pick: Pick) {
    Merge("Merge PDFs", Pick.PDFS),
    Split("Split PDF", Pick.PDF),
    Organize("Organize pages", Pick.PDF),
    Compress("Compress PDF", Pick.PDF),
    ImagesToPdf("Images to PDF", Pick.IMAGES),
    PdfToImages("PDF to images", Pick.PDF),
    Scan("Scan to PDF", Pick.NONE),
    Camera("Camera to PDF", Pick.CAMERA),
    ExtractText("Extract text (OCR)", Pick.PDF_OR_IMAGE),
    QrScan("Scan QR / barcode", Pick.CODE),
    Watermark("Add watermark", Pick.PDF),
    PageNumbers("Add page numbers", Pick.PDF),
    RotateAll("Rotate PDF", Pick.PDF),
    RemovePages("Remove pages", Pick.PDF),
    ExtractPages("Extract pages", Pick.PDF),
    Reverse("Reverse page order", Pick.PDF),
    ResizePages("Change page size", Pick.PDF),
    Repair("Repair PDF", Pick.PDF),
    Grayscale("Grayscale PDF", Pick.PDF),
    Flatten("Flatten PDF", Pick.PDF),
    Metadata("Edit metadata", Pick.PDF),
    PdfToText("PDF to text", Pick.PDF),
    ExtractImages("Extract images", Pick.PDF),
    AddText("Add text / header / footer", Pick.PDF),
    ConvertImage("Convert / resize images", Pick.IMAGES),
    Crop("Crop PDF", Pick.PDF),
    Sign("Sign PDF", Pick.PDF),
    Lock("Lock PDF", Pick.PDF),
    Unlock("Unlock PDF", Pick.PDF),
    SplitModes("Split by pages / size / bookmarks", Pick.PDF),
    InsertPages("Insert blank page", Pick.PDF),
    DuplicatePage("Duplicate page", Pick.PDF),
    NUp("Multiple pages per sheet", Pick.PDF),
    Sanitize("Remove scripts and attachments", Pick.PDF),
    Permissions("Restrict print / copy / edit", Pick.PDF),
    TextToPdf("Text to PDF", Pick.TEXT),
    CompressImage("Compress image to size", Pick.IMAGES),
    ResizeImage("Resize image", Pick.IMAGES),
    RotateCropImage("Rotate / flip image", Pick.IMAGES),
    PdfToLongImage("PDF to long image", Pick.PDF),
    Annotate("Annotate PDF", Pick.PDF),
    AddImage("Add image / signature", Pick.PDF),
    Shapes("Draw shapes", Pick.PDF),
    Stamp("Stamp PDF", Pick.PDF),
    ReplaceText("Replace text", Pick.PDF),
    FillForm("Fill form", Pick.PDF),
    FlattenAnnots("Flatten annotations", Pick.PDF),
    Redact("Redact", Pick.PDF),
}

sealed interface Screen {
    data object Home : Screen
    data class Viewer(val uri: Uri) : Screen
    data class ToolRun(val tool: Tool, val uris: List<Uri> = emptyList()) : Screen
}

@Composable
fun App(screen: Screen, onScreen: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { LibraryRepo(ctx) }
    val store = remember { SettingsStore(ctx) }
    val s by store.settings.collectAsState()
    LaunchedEffect(Unit) { RedactorProvider.redactor = NormalisedRedactor }
    LaunchedEffect(Unit) { ScanIndex.indexer = object : OcrIndexer { override suspend fun index(path: String, text: String) = repo.indexText(path, text) } }
    PDFXTheme(darkTheme = s.isDark(), dynamicColor = s.dynamicColor) {
        if (!s.onboarded) { Onboarding(onDone = { store.update { it.copy(onboarded = true) } }); return@PDFXTheme }
        BackHandler(screen != Screen.Home) { onScreen(Screen.Home) }
        when (screen) {
            Screen.Home -> MainShell(
                tools = remember { Tool.entries.map { defaultToolItem(it.name, it.label) } },
                repo = repo, settings = store,
                onTool = { onScreen(Screen.ToolRun(Tool.valueOf(it))) },
                onOpenFile = { onScreen(Screen.Viewer(it)) },
                onScan = { onScreen(Screen.ToolRun(Tool.Scan)) },
            )
            is Screen.Viewer -> {
                LaunchedEffect(screen.uri) { repo.record(screen.uri.toString(), screen.uri.lastPathSegment ?: "PDF") }
                ViewerScreen(screen.uri, lastPageStore = remember { SharedPrefsLastPageStore(ctx) }) { onScreen(Screen.Home) }
            }
            is Screen.ToolRun -> ToolScreen(screen.tool, screen.uris, { onScreen(Screen.Home) }) { onScreen(Screen.Viewer(it)) }
        }
    }
}
