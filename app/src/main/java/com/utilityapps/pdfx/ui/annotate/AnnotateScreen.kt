package com.utilityapps.pdfx.ui.annotate

import com.utilityapps.pdfx.ui.components.GradientButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.components.PrimaryButton
import androidx.compose.foundation.layout.padding
import com.utilityapps.pdfx.engine.edit.AnnotEngine
import com.utilityapps.pdfx.engine.edit.Mark
import com.utilityapps.pdfx.engine.edit.NRect
import com.utilityapps.pdfx.files.newOutDir
import kotlinx.coroutines.withContext
import java.io.File

private enum class AnnotTool(val label: Int) {
    Highlight(R.string.annot_highlight), Underline(R.string.annot_underline), Strike(R.string.annot_strike),
    Pen(R.string.annot_pen), Marker(R.string.annot_marker), Eraser(R.string.annot_eraser), Note(R.string.annot_note),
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
    var noteAt by remember { mutableStateOf<Offset?>(null) }
    var noteText by remember { mutableStateOf("") }
    var flatten by remember { mutableStateOf(true) } // most viewers (and ours below Android 15) do not draw ink annotations
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun commit(next: List<Mark>) { undo = undo + listOf(marks); redo = emptyList(); marks = next }
    val isText = tool == AnnotTool.Highlight || tool == AnnotTool.Underline || tool == AnnotTool.Strike

    fun erase(p: Offset) {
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
            AnnotTool.entries.forEach { t -> FilterChip(tool == t, { tool = t }, { Text(stringResource(t.label)) }, modifier = Modifier.heightIn(min = 48.dp)) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            ColorRow(color) { color = it }
            Row {
                androidx.compose.material3.IconButton({ redo = redo + listOf(marks); marks = undo.last(); undo = undo.dropLast(1) }, enabled = undo.isNotEmpty()) {
                    androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_undo), stringResource(R.string.edit_undo))
                }
                androidx.compose.material3.IconButton({ undo = undo + listOf(marks); marks = redo.last(); redo = redo.dropLast(1) }, enabled = redo.isNotEmpty()) {
                    androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_undo), stringResource(R.string.edit_redo), Modifier.graphicsLayer { scaleX = -1f }) // mirrored undo
                }
            }
        }
        val p = pdf
        if (p == null) Text(stringResource(R.string.edit_loading)) else {
            PageNav(page, p.count) { page = it.coerceIn(0, p.count - 1); drag = emptyList() }
            PageCanvas(
                p, page,
                onTap = if (tool == AnnotTool.Note) ({ noteAt = it; noteText = "" }) else null,
                onDragStart = { if (tool == AnnotTool.Eraser) { undo = undo + listOf(marks); redo = emptyList(); erase(it) } else drag = listOf(it) },
                onDrag = { o -> if (tool == AnnotTool.Eraser) erase(o) else if (tool != AnnotTool.Note) drag = if (isText) listOf(drag.first(), o) else drag + o },
                onDragEnd = {
                    if (drag.isNotEmpty()) when {
                        isText && drag.size == 2 -> commit(marks + Mark.Text(page + 1, when (tool) { AnnotTool.Highlight -> Mark.Kind.Highlight; AnnotTool.Underline -> Mark.Kind.Underline; else -> Mark.Kind.Strikeout }, NRect(drag[0].x, drag[0].y, drag[1].x, drag[1].y), color))
                        tool == AnnotTool.Pen || tool == AnnotTool.Marker -> commit(marks + Mark.Ink(page + 1, drag.map { it.x to it.y }, color, if (tool == AnnotTool.Pen) 2f else 14f, tool == AnnotTool.Marker))
                    }
                    drag = emptyList()
                },
                overlay = {
                    marks.filter { it.page == page + 1 }.forEach { drawMark(it) }
                    if (drag.isNotEmpty()) {
                        if (isText && drag.size == 2) drawMark(Mark.Text(0, Mark.Kind.Highlight, NRect(drag[0].x, drag[0].y, drag[1].x, drag[1].y), color))
                        else if (tool == AnnotTool.Pen || tool == AnnotTool.Marker) drawMark(Mark.Ink(0, drag.map { it.x to it.y }, color, if (tool == AnnotTool.Pen) 2f else 14f, tool == AnnotTool.Marker))
                    }
                },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(flatten, { flatten = it }); Text(stringResource(R.string.annot_flatten))
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        GradientButton(
            onClick = {
                scope.runEdit({ busy = it }, { error = it }) {
                    val out = File(ctx.newOutDir(), input.nameWithoutExtension + "_annotated.pdf")
                    AnnotEngine.apply(input, out, marks, flatten)
                    withContext(kotlinx.coroutines.Dispatchers.Main) { onDone(out) }
                }
            },
            enabled = marks.isNotEmpty() && !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(if (busy) R.string.edit_working else R.string.edit_save)) }
    }
    noteAt?.let { at ->
        PdfxSheet({ noteAt = null }, stringResource(R.string.annot_note)) {
            OutlinedTextField(noteText, { noteText = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.annot_note_hint)) })
            PrimaryButton(stringResource(R.string.edit_add), { if (noteText.isNotBlank()) commit(marks + Mark.Note(page + 1, at.x, at.y, noteText)); noteAt = null }, Modifier.padding(top = 12.dp))
        }
    }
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
        is Mark.Note -> drawRect(Color(0xFFFFE066), Offset(m.x * size.width, m.y * size.height), Size(size.width * 0.04f, size.width * 0.04f))
    }
}
