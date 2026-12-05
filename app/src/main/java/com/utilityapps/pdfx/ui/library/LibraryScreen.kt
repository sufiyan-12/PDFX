package com.utilityapps.pdfx.ui.library

import com.utilityapps.pdfx.ui.components.cardEntrance
import androidx.compose.foundation.lazy.itemsIndexed
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import com.utilityapps.pdfx.ui.home.RecentCard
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
import androidx.compose.ui.text.style.TextOverflow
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

/** Files tab: Recent/All/Favorites, search (name + OCR content), sort, add FAB; every file action is a bottom sheet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    repo: LibraryRepo, onOpenFile: (Uri) -> Unit, modifier: Modifier = Modifier,
    onScan: (() -> Unit)? = null, onImagesToPdf: (() -> Unit)? = null, onCloud: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(Tab.RECENT) }
    var folder by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf(emptyList<LibFile>()) }
    var folders by remember { mutableStateOf(emptyList<String>()) }
    var sheet by remember { mutableStateOf<Pair<FileSheet, LibFile>?>(null) }
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("library", Context.MODE_PRIVATE) }
    var grid by remember { mutableStateOf(prefs.getBoolean("grid", false)) }
    var sort by remember { mutableStateOf(runCatching { LibSort.valueOf(prefs.getString("sort", null)!!) }.getOrDefault(LibSort.DATE)) }
    var sortSheet by remember { mutableStateOf(false) }
    var addSheet by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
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
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fs_files), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                onCloud?.let { IconButton(it) { Icon(painterResource(R.drawable.ic_cloud), stringResource(R.string.cl_title)) } }
                IconButton({ grid = !grid; prefs.edit().putBoolean("grid", grid).apply() }) {
                    Icon(painterResource(if (grid) R.drawable.ic_view_list else R.drawable.ic_view_grid), stringResource(if (grid) R.string.fs_view_list else R.string.fs_view_grid))
                }
                IconButton({ sortSheet = true }) { Icon(painterResource(R.drawable.ic_fs_tune), stringResource(R.string.fs_sort_by)) }
            }
            com.utilityapps.pdfx.ui.home.ToolSearchField(query, { query = it }, Modifier.padding(top = 4.dp), placeholder = R.string.library_search,
                trailing = if (query.isNotEmpty()) ({ IconButton({ query = "" }) { Icon(painterResource(R.drawable.ic_sv_close), stringResource(R.string.cd_close)) } }) else null)
            Row(Modifier.padding(top = 6.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tab.entries.forEach {
                    FilterChip(tab == it, { tab = it }, { Text(stringResource(when (it) { Tab.RECENT -> R.string.fs_tab_recent; Tab.ALL -> R.string.fs_tab_all; Tab.FAV -> R.string.fs_tab_fav })) }, shape = CircleShape)
                }
            }
            if (tab == Tab.ALL && folders.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(folders) { f -> FilterChip(folder == f, { folder = if (folder == f) null else f }, { Text(f) }) }
            }
            if (files.isEmpty()) Text(stringResource(R.string.library_empty), Modifier.padding(24.dp))
            if (grid) LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                gridItems(files, key = { it.path }) { f -> RecentCard(f, { sheet = FileSheet.ROW to f }, Modifier.fillMaxWidth()) { open(f) } }
            } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(files, key = { _, f -> f.path }) { i, f -> FileRow(f, ctx, Modifier.cardEntrance(i), { sheet = FileSheet.ROW to f }) { open(f) } }
            }
        }
        FloatingActionButton({ addSheet = true }, Modifier.align(Alignment.BottomEnd).padding(20.dp), shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
            Icon(painterResource(R.drawable.ic_fs_add), stringResource(R.string.fs_add))
        }
    }

    if (addSheet) ActionSheet(stringResource(R.string.fs_add), buildList {
        add(SheetAction(R.drawable.ic_document, ctx.getString(R.string.fs_open_pdf)) { picker.launch(arrayOf("application/pdf")) })
        onCloud?.let { add(SheetAction(R.drawable.ic_cloud, ctx.getString(R.string.cl_open_from), onClick = it)) }
        onScan?.let { add(SheetAction(R.drawable.ic_camera, ctx.getString(R.string.fs_scan), onClick = it)) }
        onImagesToPdf?.let { add(SheetAction(R.drawable.ic_images_to_pdf, ctx.getString(R.string.fs_images_to_pdf), onClick = it)) }
    }) { addSheet = false }

    if (sortSheet) ChoiceSheet(stringResource(R.string.fs_sort_by), LibSort.entries, sort,
        { ctx.getString(when (it) {
            LibSort.DATE -> R.string.v2_sort_recent; LibSort.OLDEST -> R.string.v2_sort_oldest; LibSort.MODIFIED -> R.string.v2_sort_modified
            LibSort.NAME -> R.string.v2_sort_name_az; LibSort.NAME_DESC -> R.string.v2_sort_name_za; LibSort.SIZE -> R.string.v2_sort_largest; LibSort.SIZE_ASC -> R.string.v2_sort_smallest
        }) },
        { sort = it; prefs.edit().putString("sort", it.name).apply() }, { sortSheet = false })

    FileSheets(sheet, { sheet = it }, repo, folders, ::open) { version++ }
}

/** One file: themed icon tile, name (2 lines max) with a small star when favourited, "size · age" below; the whole card opens, long-press or ⋮ opens the actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(f: LibFile, ctx: Context, modifier: Modifier, onMore: () -> Unit, onOpen: () -> Unit) {
    Card(modifier.fillMaxWidth(), RoundedCornerShape(20.dp), CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Row(Modifier.combinedClickable(onLongClick = onMore, onClick = onOpen).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(R.drawable.ic_document, MaterialTheme.colorScheme.primary, 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(f.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (f.favorite) Icon(painterResource(R.drawable.ic_fs_star), stringResource(R.string.cd_favorite), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(stringResource(R.string.fs_row_sub, Formatter.formatShortFileSize(ctx, f.size),
                    maxOf(f.opened, f.modified).let { t -> if (System.currentTimeMillis() - t < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.lib_just_now) // not "0 min ago"
                        else DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE) }),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onMore) { Icon(painterResource(R.drawable.ic_fs_more), stringResource(R.string.fs_more)) }
        }
    }
}
