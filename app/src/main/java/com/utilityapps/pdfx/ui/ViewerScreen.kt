package com.utilityapps.pdfx.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.TopAppBarDefaults
import com.utilityapps.pdfx.ui.components.ActionSheet
import com.utilityapps.pdfx.ui.components.ChoiceSheet
import com.utilityapps.pdfx.ui.components.SheetAction
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.render.NIGHT_MATRIX
import com.utilityapps.pdfx.engine.render.PageText
import com.utilityapps.pdfx.engine.render.SEPIA_MATRIX
import com.utilityapps.pdfx.engine.render.TocItem
import com.utilityapps.pdfx.engine.render.ViewerDoc
import com.utilityapps.pdfx.engine.render.clampZoom
import com.utilityapps.pdfx.engine.render.decryptTo
import com.utilityapps.pdfx.engine.render.findAll
import com.utilityapps.pdfx.engine.render.firstHitFrom
import com.utilityapps.pdfx.engine.render.rectOf
import com.utilityapps.pdfx.engine.render.renderWidth
import com.utilityapps.pdfx.engine.render.wordAt
import com.utilityapps.pdfx.engine.render.wrapIndex
import com.utilityapps.pdfx.files.copyToCache
import com.utilityapps.pdfx.files.displayName
import com.utilityapps.pdfx.files.newOutDir
import com.utilityapps.pdfx.files.share
import com.utilityapps.pdfx.ui.viewer.GoToDialog
import com.utilityapps.pdfx.ui.viewer.Glyph
import com.utilityapps.pdfx.ui.viewer.LastPageStore
import com.utilityapps.pdfx.ui.viewer.PasswordDialog
import com.utilityapps.pdfx.ui.viewer.SearchBar
import com.utilityapps.pdfx.ui.viewer.SharedPrefsLastPageStore
import com.utilityapps.pdfx.ui.viewer.ThumbSheet
import com.utilityapps.pdfx.ui.viewer.TocSheet
import com.utilityapps.pdfx.ui.viewer.printPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class ReadMode { Normal, Night, Sepia }
private enum class Sheet { None, Thumbs, Toc, Go, Mode }
private class Hit(val page: Int, val range: IntRange)
private class Sel(val page: Int, val range: IntRange, val text: String)

/** [onPickTool] is called with the open file's uri when the user taps "Edit with tool..."; null hides the item. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(uri: Uri, onPickTool: ((Uri) -> Unit)? = null, lastPageStore: LastPageStore? = null, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = lastPageStore ?: remember { SharedPrefsLastPageStore(ctx) }
    val title = remember(uri) { runCatching { ctx.displayName(uri) }.getOrDefault(ctx.getString(R.string.ui_pdf_default)) }
    var src by remember { mutableStateOf<File?>(null) }
    var viewer by remember { mutableStateOf<ViewerDoc?>(null) }
    var needPassword by remember { mutableStateOf(false) }
    var wrongPassword by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(uri) {
        try {
            val f = withContext(Dispatchers.IO) { PdfEngine.init(ctx); ctx.copyToCache(uri) }
            src = f
            viewer = withContext(Dispatchers.IO) { ViewerDoc(f) }
        } catch (e: SecurityException) {
            needPassword = true
        } catch (e: Exception) {
            failed = true
        }
    }
    DisposableEffect(viewer) { val v = viewer; onDispose { v?.close() } }

    val doc = viewer
    if (doc != null) {
        Reader(doc, uri, title, src!!, onBack, onPickTool, store)
        return
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, navigationIcon = { Glyph(R.drawable.ic_sv_back, stringResource(R.string.viewer_back), onBack) })
    }) { pad ->
        Box(Modifier.padding(pad).padding(16.dp)) { Text(stringResource(if (failed) R.string.viewer_error_open else R.string.viewer_loading)) }
    }
    if (needPassword) PasswordDialog(wrongPassword, onCancel = onBack, onSubmit = { pw ->
        scope.launch {
            try {
                val f = src!!
                viewer = withContext(Dispatchers.IO) { File(f.parentFile, "unlocked_${f.name}").also { decryptTo(f, pw, it) }.let { ViewerDoc(it) } }
                needPassword = false
            } catch (e: InvalidPasswordException) {
                wrongPassword = true
            } catch (e: Exception) {
                needPassword = false; failed = true
            }
        }
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Reader(doc: ViewerDoc, uri: Uri, title: String, original: File, onBack: () -> Unit, onPickTool: ((Uri) -> Unit)?, store: LastPageStore) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val count = doc.renderer.count
    val key = uri.toString()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = store.get(key).coerceIn(0, maxOf(0, count - 1)))
    LaunchedEffect(list) { snapshotFlow { list.firstVisibleItemIndex }.collect { store.set(key, it) } }

    var zoom by remember { mutableFloatStateOf(1f) }
    var mode by remember { mutableStateOf(ReadMode.Normal) }
    var menu by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(Sheet.None) }
    var toc by remember { mutableStateOf<List<TocItem>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<Hit>()) }
    var searched by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var cur by remember { mutableStateOf(0) }
    var sel by remember { mutableStateOf<Sel?>(null) }

    fun goTo(page: Int) { sheet = Sheet.None; scope.launch { list.scrollToItem(page.coerceIn(0, count - 1)) } }
    fun step(d: Int) {
        if (hits.isEmpty()) return
        cur = wrapIndex(cur, hits.size, d)
        scope.launch { list.scrollToItem(hits[cur].page) }
    }
    fun runSearch() = scope.launch {
        val q = query.trim()
        if (q.isEmpty()) return@launch
        busy = true
        val found = withContext(Dispatchers.IO) { (0 until count).flatMap { p -> findAll(doc.text(p).text, q).map { Hit(p, it) } } }
        hits = found; searched = true; busy = false
        cur = firstHitFrom(found.map { it.page }, list.firstVisibleItemIndex)
        found.getOrNull(cur)?.let { list.scrollToItem(it.page) }
    }

    val filter = when (mode) {
        ReadMode.Normal -> null
        ReadMode.Night -> ColorFilter.colorMatrix(ColorMatrix(NIGHT_MATRIX))
        ReadMode.Sepia -> ColorFilter.colorMatrix(ColorMatrix(SEPIA_MATRIX))
    }
    val byPage = remember(hits) { hits.withIndex().groupBy { it.value.page } }

    Scaffold(
        topBar = {
            if (searching) SearchBar(
                query, { query = it; searched = false }, { runSearch() },
                if (busy) stringResource(R.string.viewer_searching) else if (!searched) "" else if (hits.isEmpty()) stringResource(R.string.viewer_no_hits) else stringResource(R.string.viewer_hits, cur + 1, hits.size),
                { step(-1) }, { step(1) }, { searching = false; hits = emptyList(); searched = false },
            ) else TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PdfxTheme.colors.surface),
                title = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                navigationIcon = { Glyph(R.drawable.ic_sv_back, stringResource(R.string.viewer_back), onBack) },
                actions = {
                    Glyph(R.drawable.ic_search, stringResource(R.string.viewer_search)) { searching = true }
                    Glyph(R.drawable.ic_sv_more, stringResource(R.string.viewer_more)) { menu = true }
                },
            )
        },
        bottomBar = {
            sel?.let { s ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(s.text, Modifier.weight(1f), maxLines = 1)
                    TextButton(onClick = {
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("PDF", s.text))
                        Toast.makeText(ctx, R.string.viewer_copied, Toast.LENGTH_SHORT).show()
                        sel = null
                    }) { Text(stringResource(R.string.viewer_copy)) }
                }
            }
        },
    ) { pad ->
        BoxWithConstraints(Modifier.padding(pad).fillMaxSize()) {
            val viewPx = constraints.maxWidth
            val viewDp = maxWidth
            val shown by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) { // pinch: consumed before the list sees it; one-finger scroll is untouched
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            do {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                if (ev.changes.count { it.pressed } >= 2) {
                                    val z = ev.calculateZoom()
                                    if (z != 1f) { zoom = clampZoom(zoom * z); ev.changes.forEach { it.consume() } }
                                }
                            } while (ev.changes.any { it.pressed })
                        }
                    }
                    .horizontalScroll(rememberScrollState()),
            ) {
                // shortcut: zoom is about the left edge, not the pinch centre; add focal-point maths if users notice.
                LazyColumn(Modifier.requiredWidth(viewDp * zoom).fillMaxSize().background(PdfxTheme.colors.surfaceVariant), list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items((0 until count).toList()) { i ->
                        Page(
                            doc, i, viewPx, zoom, filter,
                            hits = byPage[i].orEmpty(), current = cur, sel = sel?.takeIf { it.page == i }?.range,
                            onDoubleTap = { zoom = if (zoom > 1.5f) 1f else 2.5f },
                            onTap = { sel = null },
                            onLongPress = { fx, fy ->
                                scope.launch {
                                    val pt = withContext(Dispatchers.IO) { doc.text(i) }
                                    sel = wordAt(pt, fx, fy)?.let { Sel(i, it, pt.text.substring(it.first, it.last + 1)) }
                                }
                            },
                        )
                    }
                }
            }
            Text("$shown / $count", Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 16.dp)
                .background(Color(0xCC555555), androidx.compose.foundation.shape.RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp), color = Color.White)
        }
    }

    if (menu) ActionSheet(null, buildList {
        add(SheetAction(R.drawable.ic_insert_page, stringResource(R.string.viewer_go_to_page)) { sheet = Sheet.Go })
        add(SheetAction(R.drawable.ic_images, stringResource(R.string.viewer_pages)) { sheet = Sheet.Thumbs })
        add(SheetAction(R.drawable.ic_document, stringResource(R.string.viewer_contents)) {
            sheet = Sheet.Toc
            if (toc == null) scope.launch { toc = withContext(Dispatchers.IO) { runCatching { doc.toc() }.getOrDefault(emptyList()) } }
        })
        add(SheetAction(R.drawable.ic_grayscale, stringResource(R.string.sv_read_mode)) { sheet = Sheet.Mode })
        add(SheetAction(R.drawable.ic_document, stringResource(R.string.viewer_print)) { ctx.printPdf(doc.file, title) })
        add(SheetAction(R.drawable.ic_sv_share, stringResource(R.string.viewer_share)) { scope.launch { shareOriginal(ctx, original) } })
        if (onPickTool != null) add(SheetAction(R.drawable.ic_annotate, stringResource(R.string.viewer_edit_with_tool)) { onPickTool(uri) })
    }) { menu = false }
    when (sheet) {
        Sheet.Mode -> ChoiceSheet(stringResource(R.string.sv_read_mode), ReadMode.entries, mode,
            { ctx.getString(when (it) { ReadMode.Normal -> R.string.viewer_normal; ReadMode.Night -> R.string.viewer_night; ReadMode.Sepia -> R.string.viewer_sepia }) },
            { mode = it }, { sheet = Sheet.None })
        Sheet.Thumbs -> ThumbSheet(doc, ::goTo) { sheet = Sheet.None }
        Sheet.Toc -> TocSheet(toc, ::goTo) { sheet = Sheet.None }
        Sheet.Go -> GoToDialog(count, ::goTo) { sheet = Sheet.None }
        Sheet.None -> Unit
    }
}

@Composable
private fun Page(
    doc: ViewerDoc, i: Int, viewPx: Int, zoom: Float, filter: ColorFilter?,
    hits: List<IndexedValue<Hit>>, current: Int, sel: IntRange?,
    onDoubleTap: () -> Unit, onTap: () -> Unit, onLongPress: (Float, Float) -> Unit,
) {
    val rw = renderWidth(viewPx, zoom)
    // the previous bitmap stays on screen (scaled) until the sharper one is ready
    val bmp by produceState<Bitmap?>(null, doc, i, rw) { value = withContext(Dispatchers.IO) { doc.renderer.render(i, rw) } }
    val aspect by produceState(1.414f, doc, i) { value = withContext(Dispatchers.IO) { doc.renderer.aspect(i) } }
    val needText = hits.isNotEmpty() || sel != null
    val text by produceState<PageText?>(null, doc, i, needText) { value = if (needText) withContext(Dispatchers.IO) { doc.text(i) } else null }
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f / aspect).pointerInput(zoom) {
            detectTapGestures(onDoubleTap = { onDoubleTap() }, onTap = { onTap() }, onLongPress = { onLongPress(it.x / size.width, it.y / size.height) })
        },
    ) {
        bmp?.let { Image(it.asImageBitmap(), stringResource(R.string.viewer_page_desc, i + 1), Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = filter) }
        val pt = text
        if (pt != null) Canvas(Modifier.fillMaxSize()) {
            fun mark(r: IntRange, c: Color) = rectOf(pt, r)?.let { drawRect(c, Offset(it[0] * size.width, it[1] * size.height), Size((it[2] - it[0]) * size.width, (it[3] - it[1]) * size.height)) }
            hits.forEach { mark(it.value.range, if (it.index == current) Color(0x99FF9800) else Color(0x66FFEB3B)) }
            sel?.let { mark(it, Color(0x6642A5F5)) }
        }
    }
}

private suspend fun shareOriginal(ctx: Context, original: File) = withContext(Dispatchers.IO) {
    // FileProvider only serves cache/out, so share a copy
    val copy = File(ctx.newOutDir(), original.name).also { original.copyTo(it, overwrite = true) }
    withContext(Dispatchers.Main) { ctx.share(listOf(copy)) }
}
