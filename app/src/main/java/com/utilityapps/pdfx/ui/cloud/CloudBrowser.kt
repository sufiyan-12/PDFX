package com.utilityapps.pdfx.ui.cloud

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.cloud.CloudAccount
import com.utilityapps.pdfx.data.cloud.CloudFile
import com.utilityapps.pdfx.data.cloud.CloudKind
import com.utilityapps.pdfx.data.cloud.CloudManager
import com.utilityapps.pdfx.ui.components.ConfirmSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Folder browser for one account. [stack] (hoisted) is the path from the root: empty = root.
 * [foldersOnly] is the "pick a destination" mode; otherwise only PDF/Office/image files are listed and [onFile] fires on tap.
 */
@Composable
fun CloudBrowser(acc: CloudAccount, stack: SnapshotStateList<CloudFile>, modifier: Modifier = Modifier, foldersOnly: Boolean = false, allowDelete: Boolean = false, onFile: (CloudFile) -> Unit = {}) {
    val ctx = LocalContext.current
    val mgr = remember { CloudManager.get(ctx) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<CloudFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf<CloudFile?>(null) }
    val here = stack.lastOrNull()
    LaunchedEffect(acc.id, here?.id, reload) {
        loading = true; error = null
        runCatching { withContext(Dispatchers.IO) { mgr.provider(acc.kind).list(acc, here?.id) } }
            .onSuccess { l -> items = l.filter { if (foldersOnly) it.isFolder else it.isFolder || isOpenable(it.name) } }
            .onFailure { error = cloudError(ctx, it); items = emptyList() }
        loading = false
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (stack.isNotEmpty()) IconButton({ stack.removeLastOrNull() }) { Icon(painterResource(R.drawable.ic_tf_arrow_back), stringResource(R.string.cl_back)) }
            Text(here?.name ?: stringResource(R.string.cl_root), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // drive.file only sees files PDFX saved; say so, or the list looks broken.
        if (acc.kind == CloudKind.GOOGLE && stack.isEmpty() && !foldersOnly)
            Text(stringResource(R.string.cl_drive_hint), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
            error != null -> Column(Modifier.padding(8.dp)) {
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                TextButton({ reload++ }) { Text(stringResource(R.string.cl_retry)) }
            }
            items.isEmpty() -> Text(stringResource(R.string.cl_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(Modifier.weight(1f, fill = false)) {
                items(items, key = { it.id }) { f ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { if (f.isFolder) stack.add(f) else onFile(f) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(if (f.isFolder) R.drawable.ic_folder else R.drawable.ic_document), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!f.isFolder) Text(Formatter.formatShortFileSize(ctx, f.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (allowDelete && !f.isFolder) IconButton({ deleting = f }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    deleting?.let { f ->
        ConfirmSheet(stringResource(R.string.cl_delete_title, f.name), stringResource(R.string.cl_delete_body), stringResource(R.string.delete),
            { scope.launch { runCatching { withContext(Dispatchers.IO) { mgr.provider(acc.kind).delete(acc, f) } }.onFailure { error = cloudError(ctx, it) }; reload++ } },
            { deleting = null }, danger = true)
    }
}
