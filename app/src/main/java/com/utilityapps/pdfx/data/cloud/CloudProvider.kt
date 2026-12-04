package com.utilityapps.pdfx.data.cloud

import java.io.File

enum class CloudKind(val slug: String, val label: String) {
    GOOGLE("google", "Google Drive"), DROPBOX("dropbox", "Dropbox"), ONEDRIVE("onedrive", "OneDrive")
}

data class CloudAccount(val id: String, val kind: CloudKind, val name: String)

/** [id] is the provider's folder/file handle (Drive id, Dropbox path_lower, Graph item id). */
data class CloudFile(val id: String, val name: String, val isFolder: Boolean, val size: Long = 0, val modified: Long = 0)

class CloudException(msg: String) : Exception(msg)

/** Blocking calls (OkHttp-free HttpURLConnection): call from Dispatchers.IO. [folderId] null = the account root. */
interface CloudProvider {
    val kind: CloudKind
    fun list(acc: CloudAccount, folderId: String?): List<CloudFile>
    fun download(acc: CloudAccount, file: CloudFile, dest: File)
    /** Saves [src] as [name] in the folder, replacing a same-named file. */
    fun upload(acc: CloudAccount, folderId: String?, name: String, src: File): CloudFile
    fun delete(acc: CloudAccount, file: CloudFile)
}
