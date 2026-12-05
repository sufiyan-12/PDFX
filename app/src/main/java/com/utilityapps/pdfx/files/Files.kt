package com.utilityapps.pdfx.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun Context.fresh(parent: String) = File(cacheDir, "$parent/${System.nanoTime()}").apply { mkdirs() }

fun Context.clearCache() {
    File(cacheDir, "in").deleteRecursively()
    File(cacheDir, "out").deleteRecursively()
}

/** Output dir for one job; under cache/out so FileProvider can share it. */
fun Context.newOutDir(): File = fresh("out")

fun Context.displayName(uri: Uri): String =
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"

/** The photo picker hides real names behind a media id ("130290.jpg"); give those a dated name so outputs read well. */
internal fun readableName(name: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): String {
    val stem = name.substringBeforeLast('.'); val ext = name.substringAfterLast('.', "")
    if (stem.isEmpty() || !stem.all { it.isDigit() }) return name
    return "IMG_" + now.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_$stem" + if (ext.isEmpty()) "" else ".$ext"
}

/** Inputs are always processed from a private copy, never from the original URI. */
fun Context.copyToCache(uri: Uri): File {
    val dest = File(fresh("in"), readableName(displayName(uri).replace('/', '_')))
    val input = checkNotNull(contentResolver.openInputStream(uri)) { "Can't open file" }
    input.use { i -> dest.outputStream().use { i.copyTo(it) } }
    return dest
}

fun Context.copyTo(file: File, dest: Uri) {
    val out = checkNotNull(contentResolver.openOutputStream(dest)) { "Can't write file" }
    out.use { o -> file.inputStream().use { it.copyTo(o) } }
}

fun mimeOf(f: File): String = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"

/** Copies each file into Download/PDFX (MediaStore, API 29+). Returns the folder shown to the user. */
fun Context.saveToDownloads(files: List<File>): String {
    for (f in files) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, f.name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeOf(f))
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/PDFX")
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) { "Can't write file" }
        try {
            copyTo(f, uri)
            contentResolver.update(uri, android.content.ContentValues().apply { put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { contentResolver.delete(uri, null, null); throw e }
    }
    return "Download/PDFX"
}

fun zip(files: List<File>, dest: File): File = dest.also {
    ZipOutputStream(it.outputStream()).use { z ->
        files.forEach { f ->
            z.putNextEntry(ZipEntry(f.name))
            f.inputStream().use { i -> i.copyTo(z) }
            z.closeEntry()
        }
    }
}

fun Context.share(files: List<File>) {
    val uris = ArrayList(files.map { FileProvider.getUriForFile(this, "$packageName.files", it) })
    val single = uris.size == 1
    val send = Intent(if (single) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type = if (files.all { it.extension == "pdf" }) "application/pdf" else "*/*"
        if (single) putExtra(Intent.EXTRA_STREAM, uris[0]) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1 shl 20 -> "%.1f MB".format(bytes / 1048576.0)
    bytes >= 1 shl 10 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/** Keeps a private copy of an opened PDF so Recents still opens after SAF grants lapse. Newest 20 are kept. */
fun Context.persistRecent(uri: Uri): File {
    val root = File(filesDir, "recents").apply { mkdirs() }
    uri.path?.takeIf { uri.scheme == "file" }?.let { File(it) }?.takeIf { it.parentFile?.parentFile == root }?.let { return it.also { f -> f.setLastModified(System.currentTimeMillis()) } }
    val dest = File(File(root, uri.toString().hashCode().toUInt().toString()).apply { mkdirs() }, displayName(uri).replace('/', '_'))
    if (!dest.exists()) {
        val input = checkNotNull(contentResolver.openInputStream(uri)) { "Can't open file" }
        input.use { i -> dest.outputStream().use { i.copyTo(it) } }
    }
    dest.setLastModified(System.currentTimeMillis())
    root.listFiles()?.sortedByDescending { d -> d.listFiles()?.maxOfOrNull { it.lastModified() } ?: 0L }?.drop(20)?.forEach { it.deleteRecursively() }
    return dest
}
