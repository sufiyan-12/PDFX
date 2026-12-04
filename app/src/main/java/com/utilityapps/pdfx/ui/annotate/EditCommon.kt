package com.utilityapps.pdfx.ui.annotate

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.res.painterResource
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.PdfPages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Opens [file] for rendering on IO; closes it when the composable leaves. Null while loading or if it cannot be opened. */
@Composable
fun rememberPdfPages(file: File): PdfPages? {
    val pdf by produceState<PdfPages?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { PdfPages(file) }.getOrNull() } }
    val p = pdf // capture: onDispose must close this instance, not whatever the delegate holds by then (that closed the freshly loaded doc)
    DisposableEffect(p) { onDispose { p?.close() } }
    return p
}

/** Plain-language message for a failed edit. */
fun editError(e: Throwable): String = when (e) {
    is IllegalArgumentException -> e.message ?: PdfEngine.str(R.string.ui_err_invalid)
    is OutOfMemoryError -> PdfEngine.str(R.string.ui_err_memory)
    else -> PdfEngine.str(R.string.ui_err_edit_generic)
}

/** Runs [work] on IO with busy/error state; hands the error text to [onError]. */
fun CoroutineScope.runEdit(setBusy: (Boolean) -> Unit, onError: (String?) -> Unit, work: suspend () -> Unit) = launch {
    setBusy(true); onError(null)
    try { withContext(Dispatchers.IO) { work() } } catch (e: Exception) { onError(editError(e)) } catch (e: OutOfMemoryError) { onError(editError(e)) }
    setBusy(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScaffold(title: String, onBack: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(title) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = PdfxTheme.colors.surface),
            navigationIcon = { IconButton(onBack) { Icon(painterResource(R.drawable.ic_sv_back), stringResource(R.string.edit_back)) } })
    }) { pad -> Column(Modifier.padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }
}

@Composable
fun PageNav(index: Int, count: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        TextButton(onClick = { onChange(index - 1) }, enabled = index > 0, modifier = Modifier.size(width = 96.dp, height = 48.dp)) { Text(stringResource(R.string.edit_prev)) }
        Text(stringResource(R.string.edit_page_of, index + 1, count))
        TextButton(onClick = { onChange(index + 1) }, enabled = index < count - 1, modifier = Modifier.size(width = 96.dp, height = 48.dp)) { Text(stringResource(R.string.edit_next)) }
    }
}

val Palette = listOf(0xFFFFEB3B, 0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFF000000).map { it.toInt() }

@Composable
fun ColorRow(selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Palette.forEach { c ->
            val colourDesc = stringResource(R.string.ui_colour_n, Palette.indexOf(c) + 1)
            Box(
                Modifier.size(48.dp).padding(6.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) PdfxTheme.colors.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onPick(c) }
                    .semantics { contentDescription = colourDesc },
            )
        }
    }
}

/**
 * One page image with a gesture layer. Offsets are normalised 0..1 (top-left origin).
 * [onTap] / drag callbacks are optional; [overlay] draws in pixels of the page (size = canvas size).
 */
@Composable
fun androidx.compose.foundation.layout.ColumnScope.PageCanvas(
    pdf: PdfPages,
    index: Int,
    modifier: Modifier = Modifier,
    onTap: ((Offset) -> Unit)? = null,
    onDragStart: ((Offset) -> Unit)? = null,
    onDrag: ((Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    overlay: DrawScope.() -> Unit = {},
) {
    val bmp by produceState<Bitmap?>(null, pdf, index) { value = withContext(Dispatchers.IO) { pdf.render(index, 1080) } }
    val b = bmp ?: return
    // Takes the height left in the editor column and fits the page in it, so the controls below always stay on screen.
    Box(
        modifier.weight(1f, fill = false).align(androidx.compose.ui.Alignment.CenterHorizontally).aspectRatio(b.width.toFloat() / b.height)
            .pointerInput(index, onTap != null) { if (onTap != null) detectTapGestures { onTap(Offset(it.x / size.width, it.y / size.height)) } }
            .pointerInput(index, onDrag != null) {
                if (onDrag != null) detectDragGestures(
                    onDragStart = { onDragStart?.invoke(Offset(it.x / size.width, it.y / size.height)) },
                    onDragEnd = { onDragEnd?.invoke() },
                    onDragCancel = { onDragEnd?.invoke() },
                ) { change, _ -> change.consume(); onDrag(Offset(change.position.x / size.width, change.position.y / size.height)) }
            },
    ) {
        Image(b.asImageBitmap(), stringResource(R.string.edit_page_preview), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) { overlay() }
    }
}
