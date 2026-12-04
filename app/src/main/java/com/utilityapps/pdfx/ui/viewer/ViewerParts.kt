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
import androidx.compose.material3.Icon
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.theme.PdfxTheme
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

/** 48dp vector icon button. */
@Composable
fun Glyph(@androidx.annotation.DrawableRes icon: Int, desc: String, onClick: () -> Unit) {
    IconButton(onClick) { Icon(painterResource(icon), desc) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchBar(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit, status: String, onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit) {
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = PdfxTheme.colors.surface),
        navigationIcon = { Glyph(R.drawable.ic_sv_back, stringResource(R.string.viewer_close), onClose) },
        title = {
            OutlinedTextField(
                query, onQuery, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(24.dp),
                placeholder = { Text(stringResource(R.string.viewer_search_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch() }),
            )
        },
        actions = {
            Text(status, style = MaterialTheme.typography.labelMedium)
            Glyph(R.drawable.ic_sv_up, stringResource(R.string.viewer_prev), onPrev)
            Glyph(R.drawable.ic_sv_down, stringResource(R.string.viewer_next), onNext)
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThumbSheet(doc: ViewerDoc, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    PdfxSheet(onDismiss, stringResource(R.string.viewer_pages), tall = true) {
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
    PdfxSheet(onDismiss, stringResource(R.string.viewer_contents), tall = true) {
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
    PdfxSheet(onDismiss, stringResource(R.string.viewer_go_to_page)) {
        OutlinedTextField(text, { text = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.viewer_page_hint, pageCount)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { n?.let { onGo(it - 1) } }))
        PrimaryButton(stringResource(R.string.viewer_go), { n?.let { onGo(it - 1) } }, Modifier.padding(top = 12.dp), enabled = n != null)
    }
}

@Composable
fun PasswordDialog(wrong: Boolean, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    PdfxSheet(onCancel, stringResource(R.string.viewer_password_title)) {
        OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.viewer_password_label)) },
            visualTransformation = PasswordVisualTransformation(), isError = wrong,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onSubmit(pw) }))
        Text(stringResource(if (wrong) R.string.viewer_password_wrong else R.string.viewer_password_note), Modifier.padding(vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton(stringResource(R.string.viewer_unlock), { onSubmit(pw) }, enabled = pw.isNotEmpty())
    }
}
