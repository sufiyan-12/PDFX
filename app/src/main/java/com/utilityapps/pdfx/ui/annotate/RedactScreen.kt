package com.utilityapps.pdfx.ui.annotate

import com.utilityapps.pdfx.ui.components.GradientButton
import android.graphics.RectF
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.edit.NRect
import com.utilityapps.pdfx.engine.edit.Pattern
import com.utilityapps.pdfx.engine.edit.RedactFinder
import com.utilityapps.pdfx.engine.edit.Redactor
import com.utilityapps.pdfx.engine.edit.RedactorProvider
import com.utilityapps.pdfx.files.newOutDir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** J4: mark areas by dragging, or tick patterns and "Find"; the [redactor] (A1's engine) does the real removal. */
@Composable
fun RedactScreen(input: File, onDone: (File) -> Unit, onBack: () -> Unit, redactor: Redactor = RedactorProvider.redactor) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdf = rememberPdfPages(input)
    var sizes by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var page by remember { mutableStateOf(0) }
    var areas by remember { mutableStateOf<Map<Int, List<NRect>>>(emptyMap()) } // 0-based page -> normalised rects
    var start by remember { mutableStateOf<Offset?>(null) }
    var live by remember { mutableStateOf<NRect?>(null) }
    var patterns by remember { mutableStateOf(setOf(Pattern.Aadhaar, Pattern.Pan)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val labels = mapOf(Pattern.Aadhaar to R.string.red_aadhaar, Pattern.Pan to R.string.red_pan, Pattern.Phone to R.string.red_phone, Pattern.Email to R.string.red_email)

    LaunchedEffect(input) { sizes = withContext(Dispatchers.IO) { runCatching { RedactFinder.pageSizes(input) }.getOrDefault(emptyList()) } }
    fun add(p: Int, r: NRect) { areas = areas + (p to (areas[p].orEmpty() + r)) }

    EditScaffold(stringResource(R.string.red_title), onBack) {
        Text(stringResource(R.string.red_hint))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pattern.entries.forEach { p -> FilterChip(p in patterns, { patterns = if (p in patterns) patterns - p else patterns + p }, { Text(stringResource(labels.getValue(p))) }, modifier = Modifier.heightIn(min = 48.dp)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                scope.runEdit({ busy = it }, { error = it }) {
                    val found = RedactFinder.find(input, patterns)
                    var n = 0
                    var next = areas
                    found.forEach { (pg, rs) ->
                        val (w, h) = sizes.getOrNull(pg) ?: return@forEach
                        rs.forEach { r -> next = next + (pg to (next[pg].orEmpty() + NRect(r.left / w, r.top / h, r.right / w, r.bottom / h))); n++ }
                    }
                    areas = next
                    info = ctx.getString(R.string.red_found, n)
                }
            }, enabled = !busy && patterns.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.red_find)) }
            OutlinedButton(onClick = { areas = areas + (page to areas[page].orEmpty().dropLast(1)) }, enabled = areas[page].orEmpty().isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_undo)) }
        }
        info?.let { Text(it) }
        val p = pdf
        if (p == null) Text(stringResource(R.string.edit_loading)) else {
            PageNav(page, p.count) { page = it.coerceIn(0, p.count - 1); live = null }
            PageCanvas(
                p, page,
                onDragStart = { start = it; live = NRect(it.x, it.y, it.x, it.y) },
                onDrag = { o -> start?.let { s -> live = NRect(s.x, s.y, o.x.coerceIn(0f, 1f), o.y.coerceIn(0f, 1f)) } },
                onDragEnd = { live?.let { if (it.right - it.left > 0.01f && it.bottom - it.top > 0.005f) add(page, it) }; live = null },
                overlay = {
                    (areas[page].orEmpty() + listOfNotNull(live)).forEach { r ->
                        drawRect(Color.Black.copy(alpha = 0.75f), Offset(r.left * size.width, r.top * size.height), Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height))
                    }
                },
            )
        }
        Text(stringResource(R.string.red_warning), style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        GradientButton(
            onClick = {
                scope.runEdit({ busy = it }, { error = it }) {
                    val out = File(ctx.newOutDir(), input.nameWithoutExtension + "_redacted.pdf")
                    val pts = areas.mapValues { (pg, rs) ->
                        val (w, h) = sizes[pg]
                        rs.map { RectF(it.left * w, it.top * h, it.right * w, it.bottom * h) }
                    }.filterValues { it.isNotEmpty() }
                    redactor.redact(input, out, pts)
                    withContext(Dispatchers.Main) { onDone(out) }
                }
            },
            enabled = areas.values.any { it.isNotEmpty() } && sizes.isNotEmpty() && !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(if (busy) R.string.edit_working else R.string.red_apply)) }
    }
}
