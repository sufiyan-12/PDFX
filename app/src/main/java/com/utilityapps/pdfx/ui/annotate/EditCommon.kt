package com.utilityapps.pdfx.ui.annotate

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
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
        androidx.compose.material3.Surface(shadowElevation = 4.dp) {
            TopAppBar(title = { Text(title) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = PdfxTheme.colors.surface),
                navigationIcon = { IconButton(onBack) { Icon(painterResource(R.drawable.ic_sv_back), stringResource(R.string.edit_back)) } })
        }
    }) { pad -> Column(Modifier.padding(pad).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }
}

val Palette = listOf(0xFFFFEB3B, 0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFF000000).map { it.toInt() }

@Composable
fun ColorRow(selected: Int, modifier: Modifier = Modifier, dot: androidx.compose.ui.unit.Dp = 36.dp, onPick: (Int) -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Palette.forEach { c ->
            val colourDesc = stringResource(R.string.ui_colour_n, Palette.indexOf(c) + 1)
            Box(
                Modifier.size(dot + 8.dp).padding(4.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) PdfxTheme.colors.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onPick(c) }
                    .semantics { contentDescription = colourDesc },
            )
        }
    }
}

/**
 * The page being edited, filling the space left in the editor column. One finger taps/drags (callbacks get 0..1 page
 * coordinates); two fingers pinch-zoom and pan; +/- buttons zoom too. With [onPage] set, < n / N > arrows sit over the page.
 * [overlay] draws in pixels of the page (size = page size on screen).
 */
@Composable
fun androidx.compose.foundation.layout.ColumnScope.PageCanvas(
    pdf: PdfPages,
    index: Int,
    modifier: Modifier = Modifier,
    onPage: ((Int) -> Unit)? = null,
    onTap: ((Offset) -> Unit)? = null,
    onDragStart: ((Offset) -> Unit)? = null,
    onDrag: ((Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    overlay: DrawScope.() -> Unit = {},
) {
    val bmp by produceState<Bitmap?>(null, pdf, index) { value = withContext(Dispatchers.IO) { pdf.render(index, 1440) } }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var pageSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    fun clampPan(p: Offset) = Offset(
        p.x.coerceIn(-(scale - 1) * pageSize.width / 2, (scale - 1) * pageSize.width / 2),
        p.y.coerceIn(-(scale - 1) * pageSize.height / 2, (scale - 1) * pageSize.height / 2),
    )
    fun zoomTo(s: Float) { scale = s.coerceIn(1f, 5f); pan = clampPan(pan) }
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    Box(
        modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            // Two-finger pinch / pan; single-finger events are left to the page below.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        if (e.changes.count { it.pressed } >= 2) {
                            scale = (scale * e.calculateZoom()).coerceIn(1f, 5f)
                            pan = clampPan(pan + e.calculatePan())
                            e.changes.forEach { it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        val b = bmp
        if (b != null) Box(
            Modifier.padding(6.dp).aspectRatio(b.width.toFloat() / b.height)
                .onSizeChanged { pageSize = it }
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }
                .pointerInput(index) {
                    fun norm(o: Offset) = Offset(o.x / size.width, o.y / size.height)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragging = false
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.changes.count { it.pressed } > 1) { if (dragging) end?.invoke(); break } // a second finger: it is a zoom
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) { if (dragging) end?.invoke() else tap?.invoke(norm(c.position)); break }
                            if (!dragging && move != null && (c.position - down.position).getDistance() > viewConfiguration.touchSlop) { dragging = true; start?.invoke(norm(down.position)) }
                            if (dragging) { c.consume(); move?.invoke(norm(c.position)) }
                        }
                    }
                },
        ) {
            Image(b.asImageBitmap(), stringResource(R.string.edit_page_preview), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) { overlay() }
        }
        Column(Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OverlayButton(R.drawable.ic_v2_zoom_in, R.string.v2_zoom_in, scale < 5f) { zoomTo(scale * 1.5f) }
            OverlayButton(R.drawable.ic_v2_zoom_out, R.string.v2_zoom_out, scale > 1f) { zoomTo(scale / 1.5f) }
        }
        if (onPage != null && pdf.count > 1) Row(
            Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(10.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            val prev = index > 0; val next = index < pdf.count - 1
            IconButton({ scale = 1f; pan = Offset.Zero; onPage(index - 1) }, enabled = prev) { Icon(painterResource(R.drawable.ic_v2_chev_left), stringResource(R.string.edit_prev), tint = Color.White.copy(alpha = if (prev) 1f else 0.35f)) }
            Text(stringResource(R.string.v2_page_x_of_y, index + 1, pdf.count), color = Color.White, style = MaterialTheme.typography.labelLarge)
            IconButton({ scale = 1f; pan = Offset.Zero; onPage(index + 1) }, enabled = next) { Icon(painterResource(R.drawable.ic_v2_chev_right), stringResource(R.string.edit_next), tint = Color.White.copy(alpha = if (next) 1f else 0.35f)) }
        }
    }
}

@Composable
private fun OverlayButton(icon: Int, desc: Int, enabled: Boolean, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = if (enabled) 0.6f else 0.3f)).clickable(enabled = enabled, onClick = onClick), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Icon(painterResource(icon), stringResource(desc), Modifier.size(20.dp), tint = Color.White)
    }
