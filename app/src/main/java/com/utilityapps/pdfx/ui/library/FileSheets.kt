package com.utilityapps.pdfx.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import com.utilityapps.pdfx.data.LibraryRepo
import com.utilityapps.pdfx.files.copyToCache
import com.utilityapps.pdfx.files.newOutDir
import com.utilityapps.pdfx.ui.cloud.CloudSaveSheet
import com.utilityapps.pdfx.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

enum class FileSheet { ROW, RENAME, MOVE, DELETE, INFO, CLOUD }

/** content:// entries are shared as they are; files outside the FileProvider roots (file_paths.xml) are copied to cache/out first. */
private fun LibFile.shareUri(ctx: Context): Uri {
    if (path.startsWith("content:")) return Uri.parse(path)
    val f = File(path.removePrefix("file:"))
    return try { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f) }
    catch (e: IllegalArgumentException) { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f.copyTo(File(ctx.newOutDir(), f.name), overwrite = true)) }
}

private fun shareFile(ctx: Context, f: LibFile) {
    try {
        val uri = f.shareUri(ctx)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(f.name, uri) }
        ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: Exception) {
        android.widget.Toast.makeText(ctx, ctx.getString(R.string.v2_err_share), android.widget.Toast.LENGTH_LONG).show()
    }
}

/** Per-file action sheet (open/share/rename/move/favorite/info/delete) and its follow-up sheets; shared by Files and Home recents. [onChanged] fires after any data change. */
@Composable
fun FileSheets(state: Pair<FileSheet, LibFile>?, onState: (Pair<FileSheet, LibFile>?) -> Unit, repo: LibraryRepo, folders: List<String>, onOpen: (LibFile) -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    fun act(b: suspend () -> Unit) = scope.launch { b(); onChanged() }
    state?.let { (kind, f) ->
        val close = { onState(null) }
        when (kind) {
            // Most-used first; Delete stays last.
            FileSheet.ROW -> ActionSheet(f.name, listOf(
                SheetAction(R.drawable.ic_document, ctx.getString(R.string.fs_open)) { onOpen(f) },
                SheetAction(R.drawable.ic_fs_share, ctx.getString(R.string.fs_share)) { shareFile(ctx, f) },
                SheetAction(if (f.favorite) R.drawable.ic_fs_star else R.drawable.ic_fs_star_outline, ctx.getString(if (f.favorite) R.string.fs_unfavorite else R.string.fs_favorite)) { act { repo.setFavorite(f.path, !f.favorite) } },
                SheetAction(R.drawable.ic_fs_edit, ctx.getString(R.string.cd_rename)) { onState(FileSheet.RENAME to f) },
                SheetAction(R.drawable.ic_folder, ctx.getString(R.string.move_to_folder)) { onState(FileSheet.MOVE to f) },
                SheetAction(R.drawable.ic_cloud, ctx.getString(R.string.cl_save_to)) { onState(FileSheet.CLOUD to f) },
                SheetAction(R.drawable.ic_info, ctx.getString(R.string.fs_info)) { onState(FileSheet.INFO to f) },
                SheetAction(R.drawable.ic_delete, ctx.getString(R.string.delete), danger = true) { onState(FileSheet.DELETE to f) },
            )) { close() }
            FileSheet.CLOUD -> {
                // Library files are plain paths; content:// entries are copied to cache first.
                val local by produceState<File?>(null, f.path) { value = withContext(Dispatchers.IO) { runCatching { if (f.path.startsWith("content:")) ctx.copyToCache(Uri.parse(f.path)) else File(f.path.removePrefix("file:")) }.getOrNull() } }
                local?.let { CloudSaveSheet(listOf(it), close) }
            }
            FileSheet.DELETE -> ConfirmSheet(stringResource(R.string.delete_title, f.name),
                stringResource(if (f.inLibrary) R.string.delete_body_library else R.string.delete_body_index), stringResource(R.string.delete),
                { act { repo.delete(f) } }, close, danger = true)
            FileSheet.INFO -> PdfxSheet(close, stringResource(R.string.fs_info)) {
                listOf(R.string.fs_name to f.name, R.string.fs_size to Formatter.formatFileSize(ctx, f.size),
                    R.string.fs_date to DateFormat.getDateTimeInstance().format(Date(f.modified)), R.string.fs_path to f.path).forEach { (l, v) ->
                    Text(stringResource(l), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(v, Modifier.padding(bottom = 8.dp))
                }
            }
            FileSheet.RENAME, FileSheet.MOVE -> {
                val rename = kind == FileSheet.RENAME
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
