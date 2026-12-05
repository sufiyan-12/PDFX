package com.utilityapps.pdfx.ui.annotate

import com.utilityapps.pdfx.ui.components.GradientButton
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.engine.edit.AnnotEngine
import com.utilityapps.pdfx.engine.edit.Mark
import com.utilityapps.pdfx.engine.edit.NRect
import com.utilityapps.pdfx.files.newOutDir
import kotlinx.coroutines.withContext
import java.io.File

private enum class AnnotTool(val label: Int, val icon: Int, val hint: Int) {
    Highlight(R.string.annot_highlight, R.drawable.ic_v2_highlighter, R.string.v2_hint_highlight),
    Underline(R.string.annot_underline, R.drawable.ic_v2_underline, R.string.v2_hint_underline),
    Strike(R.string.annot_strike, R.drawable.ic_v2_strike, R.string.v2_hint_strike),
    Pen(R.string.annot_pen, R.drawable.ic_v2_pen, R.string.v2_hint_pen),
    Marker(R.string.annot_marker, R.drawable.ic_v2_marker, R.string.v2_hint_marker),
    Eraser(R.string.annot_eraser, R.drawable.ic_v2_eraser, R.string.v2_hint_eraser),
    Note(R.string.annot_note, R.drawable.ic_v2_note, R.string.v2_hint_note),
}

/** H1-H3 + H7: draw/mark up a PDF in our own overlay; saves real PDF annotations (optionally flattened). Calls [onDone] with the new file. */
@Composable
fun AnnotateScreen(input: File, onDone: (File) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdf = rememberPdfPages(input)
    var page by remember { mutableStateOf(0) }
    var tool by remember { mutableStateOf(AnnotTool.Highlight) }
    var color by remember { mutableStateOf(Palette[0]) }
    var marks by remember { mutableStateOf(listOf<Mark>()) }
    var undo by remember { mutableStateOf(listOf<List<Mark>>()) }
    var redo by remember { mutableStateOf(listOf<List<Mark>>()) }
    var drag by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var eraserAt by remember { mutableStateOf<Offset?>(null) }
    var noteAt by remember { mutableStateOf<Offset?>(null) }
    var noteText by remember { mutableStateOf("") }
    var flatten by remember { mutableStateOf(true) } // most viewers (and ours below Android 15) do not draw ink annotations
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun commit(next: List<Mark>) { undo = undo + listOf(marks); redo = emptyList(); marks = next }
    val isText = tool == AnnotTool.Highlight || tool == AnnotTool.Underline || tool == AnnotTool.Strike

    fun erase(p: Offset) {
        eraserAt = p
        val keep = marks.filterNot { m ->
            m.page == page + 1 && when (m) {
                is Mark.Text -> p.x in m.rect.left..m.rect.right && p.y in m.rect.top..m.rect.bottom
                is Mark.Ink -> m.points.any { (x, y) -> kotlin.math.abs(x - p.x) < 0.03f && kotlin.math.abs(y - p.y) < 0.03f }
                is Mark.Note -> kotlin.math.abs(m.x - p.x) < 0.05f && kotlin.math.abs(m.y - p.y) < 0.05f
            }
        }
        if (keep.size != marks.size) marks = keep
    }

    EditScaffold(stringResource(R.string.annot_title), onBack) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnnotTool.entries.forEach { t ->
                FilterChip(tool == t, { tool = t }, { Text(stringResource(t.label)) }, leadingIcon = { Icon(painterResource(t.icon), null, Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (tool != AnnotTool.Eraser && tool != AnnotTool.Note) ColorRow(color, Modifier.weight(1f).horizontalScroll(rememberScrollState()), dot = 28.dp) { color = it }
            else Text(stringResource(tool.hint), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            IconButton({ redo = redo + listOf(marks); marks = undo.last(); undo = undo.dropLast(1) }, Modifier.size(44.dp), enabled = undo.isNotEmpty()) {
                Icon(painterResource(R.drawable.ic_undo), stringResource(R.string.edit_undo), Modifier.size(24.dp))
            }
            IconButton({ undo = undo + listOf(marks); marks = redo.last(); redo = redo.dropLast(1) }, Modifier.size(44.dp), enabled = redo.isNotEmpty()) {
                Icon(painterResource(R.drawable.ic_v2_redo), stringResource(R.string.edit_redo), Modifier.size(24.dp))
            }
        }
        if (tool != AnnotTool.Eraser && tool != AnnotTool.Note) Text(stringResource(tool.hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val p = pdf
        if (p == null) Text(stringResource(R.string.edit_loading)) else {
            PageCanvas(
                p, page, onPage = { page = it.coerceIn(0, p.count - 1); drag = emptyList() },
                onTap = if (tool == AnnotTool.Note) ({ noteAt = it; noteText = "" }) else if (tool == AnnotTool.Eraser) ({ undo = undo + listOf(marks); redo = emptyList(); erase(it); eraserAt = null }) else null,
                onDragStart = { if (tool == AnnotTool.Eraser) { undo = undo + listOf(marks); redo = emptyList(); erase(it) } else drag = listOf(it) },
                onDrag = { o -> if (tool == AnnotTool.Eraser) erase(o) else if (tool != AnnotTool.Note) drag = if (isText) listOf(drag.first(), o) else drag + o },
                onDragEnd = {
                    eraserAt = null
                    if (drag.isNotEmpty()) when {
                        isText && drag.size == 2 -> commit(marks + Mark.Text(page + 1, when (tool) { AnnotTool.Highlight -> Mark.Kind.Highlight; AnnotTool.Underline -> Mark.Kind.Underline; else -> Mark.Kind.Strikeout }, lineRect(drag[0], drag[1]), color))
                        tool == AnnotTool.Pen || tool == AnnotTool.Marker -> commit(marks + Mark.Ink(page + 1, drag.map { it.x to it.y }, color, if (tool == AnnotTool.Pen) 2f else 14f, tool == AnnotTool.Marker))
                    }
                    drag = emptyList()
                },
                overlay = {
                    marks.filter { it.page == page + 1 }.forEach { drawMark(it) }
                    if (drag.isNotEmpty()) {
                        val kind = when (tool) { AnnotTool.Underline -> Mark.Kind.Underline; AnnotTool.Strike -> Mark.Kind.Strikeout; else -> Mark.Kind.Highlight }
                        if (isText && drag.size == 2) drawMark(Mark.Text(0, kind, lineRect(drag[0], drag[1]), color))
                        else if (tool == AnnotTool.Pen || tool == AnnotTool.Marker) drawMark(Mark.Ink(0, drag.map { it.x to it.y }, color, if (tool == AnnotTool.Pen) 2f else 14f, tool == AnnotTool.Marker))
                    }
                    // Eraser cursor, so it is clear what is being rubbed out.
                    eraserAt?.let { e -> drawCircle(Color.Gray, size.width * 0.03f, Offset(e.x * size.width, e.y * size.height), style = Stroke(2f)) }
                },
            )
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(flatten, { flatten = it })
            Text(stringResource(R.string.v2_flatten_short), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            GradientButton(
                onClick = {
                    scope.runEdit({ busy = it }, { error = it }) {
                        val out = File(ctx.newOutDir(), input.nameWithoutExtension + "_annotated.pdf")
                        AnnotEngine.apply(input, out, marks, flatten)
                        withContext(kotlinx.coroutines.Dispatchers.Main) { onDone(out) }
                    }
                },
                enabled = marks.isNotEmpty() && !busy,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(if (busy) R.string.edit_working else R.string.edit_save)) }
        }
    }
    noteAt?.let { at ->
        PdfxSheet({ noteAt = null }, stringResource(R.string.annot_note)) {
            OutlinedTextField(noteText, { noteText = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.annot_note_hint)) })
            PrimaryButton(stringResource(R.string.edit_add), { if (noteText.isNotBlank()) commit(marks + Mark.Note(page + 1, at.x, at.y, noteText)); noteAt = null }, Modifier.padding(top = 12.dp))
        }
    }
}

/** Drag box for text marks, at least about one text line tall so a sideways swipe still covers the words. */
private fun lineRect(a: Offset, b: Offset): NRect {
    val min = 0.018f
    if (kotlin.math.abs(b.y - a.y) >= min) return NRect(a.x, a.y, b.x, b.y)
    val c = (a.y + b.y) / 2
    return NRect(a.x, c - min / 2, b.x, c + min / 2)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMark(m: Mark) {
    when (m) {
        is Mark.Text -> {
            val c = Color(m.argb)
            val tl = Offset(m.rect.left * size.width, m.rect.top * size.height)
            val sz = Size((m.rect.right - m.rect.left) * size.width, (m.rect.bottom - m.rect.top) * size.height)
            when (m.kind) {
                Mark.Kind.Highlight -> drawRect(c.copy(alpha = 0.4f), tl, sz)
                Mark.Kind.Underline -> drawLine(c, Offset(tl.x, tl.y + sz.height), Offset(tl.x + sz.width, tl.y + sz.height), 3f)
                Mark.Kind.Strikeout -> drawLine(c, Offset(tl.x, tl.y + sz.height / 2), Offset(tl.x + sz.width, tl.y + sz.height / 2), 3f)
            }
        }
        is Mark.Ink -> {
            val path = Path()
            m.points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * size.width, y * size.height) else path.lineTo(x * size.width, y * size.height) }
            // Width is in PDF points; a Letter page is ~612pt wide, so scale to the canvas.
            drawPath(path, Color(m.argb).copy(alpha = if (m.highlighter) 0.35f else 1f), style = Stroke(m.widthPt * size.width / 612f, cap = StrokeCap.Round))
        }
        is Mark.Note -> {
            val s = size.width * 0.045f
            val tl = Offset(m.x * size.width, m.y * size.height)
            drawRoundRect(Color(0xFFFFE066), tl, Size(s, s), CornerRadius(s / 5))
            drawRoundRect(Color(0xFFB8860B), tl, Size(s, s), CornerRadius(s / 5), style = Stroke(2f))
        }
    }
}
