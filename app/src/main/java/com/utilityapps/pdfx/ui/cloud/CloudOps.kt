package com.utilityapps.pdfx.ui.cloud

import android.content.Context
import android.net.Uri
import android.widget.Toast
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.cloud.CloudAccount
import com.utilityapps.pdfx.data.cloud.CloudFile
import com.utilityapps.pdfx.data.cloud.CloudManager
import com.utilityapps.pdfx.ui.Screen
import com.utilityapps.pdfx.ui.Tool
import com.utilityapps.pdfx.ui.pro.ProConfig
import com.utilityapps.pdfx.ui.pro.ProStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Pro hook, wired to ProStore in App.kt (off when ProConfig.CLOUD_SYNC_PRO is false). Gated: connecting a 2nd account, auto-upload of results. */
object CloudPro {
    const val MULTI_ACCOUNT = "cloud_multi_account"
    const val AUTO_UPLOAD = "cloud_auto_upload"
    var requirePro: (feature: String, onAllowed: () -> Unit) -> Unit = { _, onAllowed -> onAllowed() }
}

private val OFFICE = mapOf(
    "doc" to Tool.WordToPdf, "docx" to Tool.WordToPdf, "xls" to Tool.ExcelToPdf, "xlsx" to Tool.ExcelToPdf, "ppt" to Tool.PptToPdf, "pptx" to Tool.PptToPdf,
)
private val IMAGES = setOf("jpg", "jpeg", "png", "webp")

fun isOpenable(name: String) = name.substringAfterLast('.', "").lowercase().let { it == "pdf" || it in OFFICE || it in IMAGES }

/** Where a downloaded cloud file goes: PDFs to the viewer, Office files to their converter tool, images to Images to PDF. */
fun screenFor(uri: Uri, name: String): Screen? = when (val e = name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> Screen.Viewer(uri)
    in OFFICE -> Screen.ToolRun(OFFICE.getValue(e), listOf(uri))
    in IMAGES -> Screen.ToolRun(Tool.ImagesToPdf, listOf(uri))
    else -> null
}

/** User-facing text for a cloud failure. */
fun cloudError(ctx: Context, t: Throwable): String = when {
    t is java.io.IOException -> ctx.getString(R.string.cl_offline)
    t.message.orEmpty().startsWith("HTTP 401") -> ctx.getString(R.string.cl_expired)
    else -> t.message.orEmpty()
}

private fun safe(n: String) = n.replace(Regex("[\\\\/:*?\"<>|]"), "_")

suspend fun downloadToCache(ctx: Context, acc: CloudAccount, f: CloudFile): File = withContext(Dispatchers.IO) {
    File(ctx.cacheDir, "cloud/${System.nanoTime()}/${safe(f.name)}").also { CloudManager.get(ctx).provider(acc.kind).download(acc, f, it) }
}

suspend fun uploadAll(ctx: Context, acc: CloudAccount, folderId: String?, files: List<File>) = withContext(Dispatchers.IO) {
    val p = CloudManager.get(ctx).provider(acc.kind)
    files.forEach { p.upload(acc, folderId, it.name, it) }
}

private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Fire-and-forget: if the user picked an auto-upload account (and is still Pro), push [files] to its root. Failures only toast: the files are still local. */
fun autoUploadResults(ctx: Context, files: List<File>) {
    if (ProConfig.CLOUD_SYNC_PRO && !ProStore.isPro) return // subscription lapsed since auto-upload was switched on
    val m = CloudManager.get(ctx)
    val acc = m.accounts.value.firstOrNull { it.id == m.autoUploadId } ?: return
    val app = ctx.applicationContext
    bg.launch {
        runCatching { uploadAll(app, acc, null, files) }.onFailure { e ->
            withContext(Dispatchers.Main) { Toast.makeText(app, app.getString(R.string.cl_auto_failed, acc.kind.label, cloudError(app, e)), Toast.LENGTH_LONG).show() }
        }
    }
}
