package com.utilityapps.pdfx.ui.library

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import com.utilityapps.pdfx.data.LibSort
import com.utilityapps.pdfx.data.LibraryRepo
import kotlinx.coroutines.launch
import java.io.File

fun LibFile.uri(): Uri = if (path.startsWith("content:") || path.startsWith("file:")) Uri.parse(path) else Uri.fromFile(File(path))

/** Files tab: search (name + OCR content), sort, favorites, folders, rename/move/delete. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(repo: LibraryRepo, onOpenFile: (Uri) -> Unit, modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(LibSort.DATE) }
    var favOnly by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf(emptyList<LibFile>()) }
    var folders by remember { mutableStateOf(emptyList<String>()) }
    var dialog by remember { mutableStateOf<Pair<String, LibFile>?>(null) } // "rename" | "move" | "delete"
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    LaunchedEffect(query, sort, favOnly, folder, version) {
        files = repo.list(query, sort, favOnly, folder); folders = repo.folders()
    }
    fun act(b: suspend () -> Unit) = scope.launch { b(); version++ }

    Column(modifier.padding(horizontal = 16.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
            placeholder = { Text(stringResource(R.string.library_search)) }, leadingIcon = { Icon(Icons.Default.Search, null) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibSort.entries.forEach {
                FilterChip(sort == it, { sort = it }, { Text(stringResource(when (it) { LibSort.DATE -> R.string.sort_date; LibSort.NAME -> R.string.sort_name; LibSort.SIZE -> R.string.sort_size })) }, Modifier.heightIn(min = 48.dp))
            }
            FilterChip(favOnly, { favOnly = !favOnly }, { Text(stringResource(R.string.filter_favorites)) }, Modifier.heightIn(min = 48.dp))
            folders.forEach { f -> FilterChip(folder == f, { folder = if (folder == f) null else f }, { Text(f) }, Modifier.heightIn(min = 48.dp)) }
        }
        if (files.isEmpty()) Text(stringResource(R.string.library_empty), Modifier.padding(24.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(files, key = { it.path }) { f ->
                ListItem(
                    headlineContent = { Text(f.name, maxLines = 1) },
                    supportingContent = { Text(Formatter.formatShortFileSize(ctx, f.size) + if (f.folder.isNotEmpty()) "  ·  ${f.folder}" else "") },
                    trailingContent = {
                        Row {
                            IconButton({ act { repo.setFavorite(f.path, !f.favorite) } }, Modifier.size(48.dp)) {
                                Icon(if (f.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, stringResource(R.string.cd_favorite))
                            }
                            IconButton({ dialog = "rename" to f }, Modifier.size(48.dp)) { Icon(Icons.Default.Edit, stringResource(R.string.cd_rename)) }
                            IconButton({ dialog = "delete" to f }, Modifier.size(48.dp)) { Icon(Icons.Default.Delete, stringResource(R.string.cd_delete)) }
                        }
                    },
                    modifier = Modifier.clickable { act { repo.record(f.path, f.name, f.size, f.inLibrary) }; onOpenFile(f.uri()) },
                )
            }
        }
    }

    dialog?.let { (kind, f) ->
        var text by remember(f.path, kind) { mutableStateOf(if (kind == "move") f.folder else f.name) }
        if (kind == "delete") AlertDialog({ dialog = null },
            confirmButton = { TextButton({ act { repo.delete(f) }; dialog = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ dialog = null }) { Text(stringResource(R.string.cancel)) } },
            title = { Text(stringResource(R.string.delete_title, f.name)) },
            text = { Text(stringResource(if (f.inLibrary) R.string.delete_body_library else R.string.delete_body_index)) })
        else AlertDialog({ dialog = null },
            confirmButton = { TextButton({ act { if (kind == "rename") repo.rename(f, text) else repo.moveToFolder(f.path, text) }; dialog = null }) { Text(stringResource(R.string.ok)) } },
            dismissButton = {
                Row {
                    if (kind == "rename") TextButton({ dialog = "move" to f }) { Text(stringResource(R.string.move_to_folder)) }
                    TextButton({ dialog = null }) { Text(stringResource(R.string.cancel)) }
                }
            },
            title = { Text(stringResource(if (kind == "rename") R.string.cd_rename else R.string.move_to_folder)) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) })
    }
}
