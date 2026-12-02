package com.utilityapps.pdfx.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import com.utilityapps.pdfx.data.LibSort
import com.utilityapps.pdfx.data.LibraryRepo
import com.utilityapps.pdfx.ui.components.*
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

fun LibFile.uri(): Uri = if (path.startsWith("content:") || path.startsWith("file:")) Uri.parse(path) else Uri.fromFile(File(path))

private enum class Tab { RECENT, ALL, FAV }
private enum class Sheet { ROW, RENAME, MOVE, DELETE, INFO }

// shortcut: only app-library files are shareable via FileProvider (see file_paths.xml); other entries share their content:// uri.
private fun LibFile.shareUri(ctx: Context): Uri =
    if (path.startsWith("content:")) Uri.parse(path) else FileProvider.getUriForFile(ctx, ctx.packageName + ".files", File(path.removePrefix("file:")))

/** Files tab: Recent/All/Favorites, search (name + OCR content), sort, add FAB; every file action is a bottom sheet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    repo: LibraryRepo, onOpenFile: (Uri) -> Unit, modifier: Modifier = Modifier,
    onScan: (() -> Unit)? = null, onImagesToPdf: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(Tab.RECENT) }
    var sort by remember { mutableStateOf(LibSort.DATE) }
    var folder by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf(emptyList<LibFile>()) }
    var folders by remember { mutableStateOf(emptyList<String>()) }
    var sheet by remember { mutableStateOf<Pair<Sheet, LibFile>?>(null) }
    var sortSheet by remember { mutableStateOf(false) }
    var addSheet by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    LaunchedEffect(query, tab, sort, folder, version) {
        files = repo.list(query, sort, tab == Tab.FAV, if (tab == Tab.ALL) folder else null, recentsOnly = tab == Tab.RECENT)
        folders = repo.folders()
    }
    fun act(b: suspend () -> Unit) = scope.launch { b(); version++ }
    fun open(f: LibFile) { act { repo.record(f.path, f.name, f.size, f.inLibrary) }; onOpenFile(f.uri()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            act { repo.record(u.toString(), u.lastPathSegment?.substringAfterLast('/') ?: "document.pdf") }
            onOpenFile(u)
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fs_files), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                IconButton({ searching = !searching; if (!searching) query = "" }) { Icon(painterResource(R.drawable.ic_search), stringResource(R.string.fs_search)) }
                IconButton({ sortSheet = true }) { Icon(painterResource(R.drawable.ic_fs_tune), stringResource(R.string.fs_sort_by)) }
            }
            if (searching) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text(stringResource(R.string.library_search)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) })
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tab.entries.forEach {
                    FilterChip(tab == it, { tab = it }, { Text(stringResource(when (it) { Tab.RECENT -> R.string.fs_tab_recent; Tab.ALL -> R.string.fs_tab_all; Tab.FAV -> R.string.fs_tab_fav })) },
                        Modifier.heightIn(min = 48.dp), shape = CircleShape)
                }
            }
            if (tab == Tab.ALL && folders.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(folders) { f -> FilterChip(folder == f, { folder = if (folder == f) null else f }, { Text(f) }, Modifier.heightIn(min = 48.dp)) }
            }
            if (files.isEmpty()) Text(stringResource(R.string.library_empty), Modifier.padding(24.dp))
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(files, key = { it.path }) { f ->
                    ListItem(
                        leadingContent = { IconTile(R.drawable.ic_document, PdfxTheme.colors.danger, 44.dp) },
                        headlineContent = { Text(f.name, maxLines = 1) },
                        supportingContent = {
                            Text(stringResource(R.string.fs_row_sub, Formatter.formatShortFileSize(ctx, f.size),
                                DateUtils.getRelativeTimeSpanString(maxOf(f.opened, f.modified), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)))
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ act { repo.setFavorite(f.path, !f.favorite) } }) {
                                    Icon(painterResource(if (f.favorite) R.drawable.ic_fs_star else R.drawable.ic_fs_star_outline), stringResource(R.string.cd_favorite),
                                        tint = if (f.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton({ sheet = Sheet.ROW to f }) { Icon(painterResource(R.drawable.ic_fs_more), stringResource(R.string.fs_more)) }
                            }
                        },
                        modifier = Modifier.combinedClickable(onLongClick = { sheet = Sheet.ROW to f }) { open(f) },
                    )
                }
            }
        }
        FloatingActionButton({ addSheet = true }, Modifier.align(Alignment.BottomEnd).padding(20.dp), shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
            Icon(painterResource(R.drawable.ic_fs_add), stringResource(R.string.fs_add))
        }
    }

    if (addSheet) ActionSheet(stringResource(R.string.fs_add), buildList {
        add(SheetAction(R.drawable.ic_document, ctx.getString(R.string.fs_open_pdf)) { picker.launch(arrayOf("application/pdf")) })
        onScan?.let { add(SheetAction(R.drawable.ic_camera, ctx.getString(R.string.fs_scan), onClick = it)) }
        onImagesToPdf?.let { add(SheetAction(R.drawable.ic_images_to_pdf, ctx.getString(R.string.fs_images_to_pdf), onClick = it)) }
    }) { addSheet = false }

    if (sortSheet) ChoiceSheet(stringResource(R.string.fs_sort_by), LibSort.entries, sort,
        { ctx.getString(when (it) { LibSort.DATE -> R.string.sort_date; LibSort.NAME -> R.string.sort_name; LibSort.SIZE -> R.string.sort_size }) },
        { sort = it }, { sortSheet = false })

    sheet?.let { (kind, f) ->
        val close = { sheet = null }
        when (kind) {
            Sheet.ROW -> ActionSheet(f.name, listOf(
                SheetAction(R.drawable.ic_document, ctx.getString(R.string.fs_open)) { open(f) },
                SheetAction(R.drawable.ic_fs_share, ctx.getString(R.string.fs_share)) {
                    runCatching {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
                            .putExtra(Intent.EXTRA_STREAM, f.shareUri(ctx)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                    }
                },
                SheetAction(R.drawable.ic_fs_edit, ctx.getString(R.string.cd_rename)) { sheet = Sheet.RENAME to f },
                SheetAction(R.drawable.ic_folder, ctx.getString(R.string.move_to_folder)) { sheet = Sheet.MOVE to f },
                SheetAction(if (f.favorite) R.drawable.ic_fs_star else R.drawable.ic_fs_star_outline, ctx.getString(if (f.favorite) R.string.fs_unfavorite else R.string.fs_favorite)) { act { repo.setFavorite(f.path, !f.favorite) } },
                SheetAction(R.drawable.ic_info, ctx.getString(R.string.fs_info)) { sheet = Sheet.INFO to f },
                SheetAction(R.drawable.ic_delete, ctx.getString(R.string.delete), danger = true) { sheet = Sheet.DELETE to f },
            )) { close() }
            Sheet.DELETE -> ConfirmSheet(stringResource(R.string.delete_title, f.name),
                stringResource(if (f.inLibrary) R.string.delete_body_library else R.string.delete_body_index), stringResource(R.string.delete),
                { act { repo.delete(f) } }, close, danger = true)
            Sheet.INFO -> PdfxSheet(close, stringResource(R.string.fs_info)) {
                listOf(R.string.fs_name to f.name, R.string.fs_size to Formatter.formatFileSize(ctx, f.size),
                    R.string.fs_date to DateFormat.getDateTimeInstance().format(Date(f.modified)), R.string.fs_path to f.path).forEach { (l, v) ->
                    Text(stringResource(l), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(v, Modifier.padding(bottom = 8.dp))
                }
            }
            Sheet.RENAME, Sheet.MOVE -> {
                val rename = kind == Sheet.RENAME
                var text by remember(f.path, kind) { mutableStateOf(if (rename) f.name else f.folder) }
                PdfxSheet(close, stringResource(if (rename) R.string.cd_rename else R.string.move_to_folder)) {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { if (!rename) Text(stringResource(R.string.fs_folder_hint)) })
                    if (!rename) (listOf("") + folders).forEach { n ->
                        TextButton({ text = n }, Modifier.heightIn(min = 48.dp)) { Text(n.ifEmpty { stringResource(R.string.fs_no_folder) }) }
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(stringResource(R.string.fs_save), { act { if (rename) repo.rename(f, text) else repo.moveToFolder(f.path, text) }; close() }, enabled = !rename || text.isNotBlank())
                }
            }
        }
    }
}
