package com.utilityapps.pdfx.ui.cloud

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.utilityapps.pdfx.ui.Screen
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.components.PdfxSheet
import kotlinx.coroutines.launch
import java.io.File

/** Cloud hub: connected accounts (connect / disconnect), a folder browser, auto-upload switch. Tapping a file downloads it and hands the right [Screen] to [onOpen]. */
@Composable
fun CloudScreen(onBack: () -> Unit, onOpen: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val mgr = remember { CloudManager.get(ctx) }
    val accounts by mgr.accounts.collectAsState()
    val connectMsg by mgr.message.collectAsState()
    val scope = rememberCoroutineScope()
    var browsing by remember { mutableStateOf<CloudAccount?>(null) }
    val stack = remember { mutableStateListOf<CloudFile>() }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(mgr.autoUploadId) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { mgr.googleResult(it.data) }
    DisposableEffect(Unit) { onDispose { mgr.message.value = null } } // don't greet with a stale "Connected ..." next time

    BackHandler(browsing != null) { if (stack.isNotEmpty()) stack.removeLastOrNull() else browsing = null }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (browsing != null) { browsing = null; stack.clear() } else onBack() }) { Icon(painterResource(R.drawable.ic_tf_arrow_back), stringResource(R.string.cl_back)) }
            Text(browsing?.let { it.kind.label } ?: stringResource(R.string.cl_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val acc = browsing
        if (acc != null) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            note?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            CloudBrowser(acc, stack, Modifier.weight(1f), allowDelete = true, onFile = { f ->
                if (busy) return@CloudBrowser
                busy = true; note = null
                scope.launch {
                    runCatching { downloadToCache(ctx, acc, f) }
                        .onSuccess { file: File -> screenFor(Uri.fromFile(file), f.name)?.let(onOpen) ?: run { note = ctx.getString(R.string.cl_unsupported) } }
                        .onFailure { note = ctx.getString(R.string.cl_failed, cloudError(ctx, it)) }
                    busy = false
                }
            })
        } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            connectMsg?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            note?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(stringResource(R.string.cl_accounts), style = MaterialTheme.typography.titleSmall)
            if (accounts.isEmpty()) Text(stringResource(R.string.cl_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            accounts.forEach { a ->
                Card(Modifier.fillMaxWidth().clickable { stack.clear(); browsing = a }, RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_cloud), null)
                        Column(Modifier.weight(1f)) {
                            Text(a.kind.label, style = MaterialTheme.typography.titleSmall)
                            Text(a.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton({ mgr.disconnect(a); if (auto == a.id) auto = null }) { Text(stringResource(R.string.cl_disconnect)) }
                    }
                }
            }
            CloudKind.entries.forEach { k ->
                OutlinedButton({
                    val go = { note = mgr.connect(ctx, k) { pi -> consent.launch(IntentSenderRequest.Builder(pi).build()) } }
                    if (accounts.isEmpty()) go() else CloudPro.requirePro(CloudPro.MULTI_ACCOUNT, go)
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.cl_connect, k.label)) }
            }
            if (accounts.isNotEmpty()) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cl_auto_upload), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.cl_auto_upload_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(auto != null, { on ->
                    val set = { auto = if (on) accounts.first().id else null; mgr.autoUploadId = auto }
                    if (on) CloudPro.requirePro(CloudPro.AUTO_UPLOAD, set) else set()
                })
            }
        }
    }
}

/** "Save to cloud": pick account + folder, upload [files]. Shared by the file sheet and tool results. */
@Composable
fun CloudSaveSheet(files: List<File>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val mgr = remember { CloudManager.get(ctx) }
    val accounts by mgr.accounts.collectAsState()
    val scope = rememberCoroutineScope()
    var acc by remember { mutableStateOf(accounts.firstOrNull()) }
    val stack = remember { mutableStateListOf<CloudFile>() }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    PdfxSheet(onDismiss, stringResource(R.string.cl_save_to), tall = true) {
        val sel = acc
        if (sel == null) Text(stringResource(R.string.cl_need_account)) else {
            if (accounts.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { a -> FilterChip(a.id == sel.id, { acc = a; stack.clear() }, { Text(a.kind.label, maxLines = 1) }) }
            }
            key(sel.id) { CloudBrowser(sel, stack, Modifier.fillMaxWidth().height(300.dp), foldersOnly = true) }
            status?.let { Text(it, color = if (it.startsWith(ctx.getString(R.string.cl_saving))) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary) }
            PrimaryButton(stringResource(R.string.cl_save_here), {
                busy = true; status = ctx.getString(R.string.cl_saving)
                scope.launch {
                    status = runCatching { uploadAll(ctx, sel, stack.lastOrNull()?.id, files) }
                        .fold({ ctx.getString(R.string.cl_saved, sel.kind.label) }, { ctx.getString(R.string.cl_failed, cloudError(ctx, it)) })
                    busy = false
                }
            }, enabled = !busy)
        }
    }
}
