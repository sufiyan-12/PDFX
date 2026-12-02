package com.utilityapps.pdfx.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.engine.PdfPages
import com.utilityapps.pdfx.files.copyToCache
import com.utilityapps.pdfx.files.displayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// shortcut: no zoom/search/night mode yet; add pinch-zoom + androidx.pdf when the basics ship.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(uri: Uri, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var pdf by remember { mutableStateOf<PdfPages?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val title = remember(uri) { runCatching { ctx.displayName(uri) }.getOrDefault("PDF") }

    LaunchedEffect(uri) {
        try {
            pdf = withContext(Dispatchers.IO) { PdfPages(ctx.copyToCache(uri)) }
        } catch (e: SecurityException) {
            error = "This PDF is password protected. Use Unlock PDF first."
        } catch (e: Exception) {
            error = "Can't open this file. It may be damaged."
        }
    }
    DisposableEffect(pdf) { onDispose { pdf?.close() } }

    Scaffold(topBar = {
        TopAppBar(title = { Text(title, maxLines = 1) }, navigationIcon = { TextButton(onClick = onBack) { Text("Back") } })
    }) { pad ->
        val doc = pdf
        when {
            error != null -> Box(Modifier.padding(pad).padding(16.dp)) { Text(error!!) }
            doc == null -> Box(Modifier.padding(pad).padding(16.dp)) { Text("Loading…") }
            else -> BoxWithConstraints(Modifier.padding(pad).fillMaxSize()) {
                val widthPx = constraints.maxWidth
                LazyColumn(Modifier.fillMaxSize()) {
                    items((0 until doc.count).toList()) { i ->
                        val bmp by produceState<Bitmap?>(null, doc, i) { value = withContext(Dispatchers.IO) { doc.render(i, widthPx) } }
                        bmp?.let { Image(it.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                            ?: Box(Modifier.fillMaxWidth().aspectRatio(0.7f))
                    }
                }
            }
        }
    }
}
