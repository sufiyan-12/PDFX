package com.utilityapps.pdfx.ui.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.render.TocItem
import com.utilityapps.pdfx.engine.render.ViewerDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Text-glyph icon button (48dp) so we need no icon library. */
@Composable
fun Glyph(glyph: String, desc: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.semantics { contentDescription = desc }) { Text(glyph, style = MaterialTheme.typography.titleLarge) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchBar(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit, status: String, onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit) {
    TopAppBar(
        navigationIcon = { Glyph("←", stringResource(R.string.viewer_close), onClose) },
        title = {
            OutlinedTextField(
                query, onQuery, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text(stringResource(R.string.viewer_search_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            )
        },
        actions = {
            Text(status, style = MaterialTheme.typography.labelMedium)
            Glyph("▲", stringResource(R.string.viewer_prev), onPrev)
            Glyph("▼", stringResource(R.string.viewer_next), onNext)
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThumbSheet(doc: ViewerDoc, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.viewer_pages), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
        LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.heightIn(max = 480.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items((0 until doc.renderer.count).toList()) { i ->
                val bmp by produceState<Bitmap?>(null, doc, i) { value = withContext(Dispatchers.IO) { doc.renderer.thumb(i) } }
                Column(Modifier.clickable { onPick(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 96.dp)) {
                        bmp?.let { Image(it.asImageBitmap(), stringResource(R.string.viewer_page_desc, i + 1), Modifier.fillMaxWidth()) }
                    }
                    Text("${i + 1}", Modifier.padding(4.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TocSheet(toc: List<TocItem>?, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.viewer_contents), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
        when {
            toc == null -> Text(stringResource(R.string.viewer_loading), Modifier.padding(16.dp))
            toc.isEmpty() -> Text(stringResource(R.string.viewer_no_toc), Modifier.padding(16.dp))
            else -> LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items(toc) { t ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(t.page) }.padding(start = (16 + 16 * t.depth).dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.title, Modifier.weight(1f), maxLines = 2)
                        Text("${t.page + 1}", Modifier.width(40.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun GoToDialog(pageCount: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val n = text.toIntOrNull()?.takeIf { it in 1..pageCount }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viewer_go_to_page)) },
        text = {
            OutlinedTextField(text, { text = it.filter(Char::isDigit).take(6) }, singleLine = true,
                label = { Text(stringResource(R.string.viewer_page_hint, pageCount)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { n?.let { onGo(it - 1) } }))
        },
        confirmButton = { TextButton(onClick = { n?.let { onGo(it - 1) } }, enabled = n != null) { Text(stringResource(R.string.viewer_go)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.viewer_cancel)) } },
    )
}

@Composable
fun PasswordDialog(wrong: Boolean, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.viewer_password_title)) },
        text = {
            Column {
                OutlinedTextField(pw, { pw = it }, singleLine = true, label = { Text(stringResource(R.string.viewer_password_label)) },
                    visualTransformation = PasswordVisualTransformation(), isError = wrong,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onSubmit(pw) }))
                Text(stringResource(if (wrong) R.string.viewer_password_wrong else R.string.viewer_password_note), Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onSubmit(pw) }, enabled = pw.isNotEmpty()) { Text(stringResource(R.string.viewer_unlock)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.viewer_cancel)) } },
    )
}
