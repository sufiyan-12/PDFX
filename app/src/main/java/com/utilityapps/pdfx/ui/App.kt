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

enum class Pick { PDFS, PDF, IMAGES, CAMERA, PDF_OR_IMAGE, CODE, NONE }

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
}

sealed interface Screen {
    data object Home : Screen
    data class Viewer(val uri: Uri) : Screen
    data class ToolRun(val tool: Tool, val uris: List<Uri> = emptyList()) : Screen
}

@Composable
fun App(screen: Screen, onScreen: (Screen) -> Unit) {
    BackHandler(screen != Screen.Home) { onScreen(Screen.Home) }
    when (screen) {
        Screen.Home -> Home(onScreen)
        is Screen.Viewer -> ViewerScreen(screen.uri) { onScreen(Screen.Home) }
        is Screen.ToolRun -> ToolScreen(screen.tool, screen.uris, { onScreen(Screen.Home) }) { onScreen(Screen.Viewer(it)) }
    }
}

@Composable
private fun Home(onScreen: (Screen) -> Unit) {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { onScreen(Screen.Viewer(it)) }
    }
    Scaffold { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Button(onClick = { open.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    Text("Open a PDF")
                }
            }
            items(Tool.entries) { tool ->
                Card(Modifier.fillMaxWidth().height(96.dp).clickable { onScreen(Screen.ToolRun(tool)) }) {
                    Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { Text(tool.label) }
                }
            }
        }
    }
}
