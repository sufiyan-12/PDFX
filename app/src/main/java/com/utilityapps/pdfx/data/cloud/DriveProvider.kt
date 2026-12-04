package com.utilityapps.pdfx.data.cloud

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/** Google Drive REST v3 with drive.file only: lists/opens/overwrites files PDFX created. Other Drive files open via the system picker (no restricted-scope verification). Tokens come from Play services (CloudManager.googleAuth). */
class DriveProvider(mgr: CloudManager) : OAuthProvider(mgr) {
    override val kind = CloudKind.GOOGLE
    // Unused: Google rejects custom-scheme redirects for new Android clients, so auth goes through AuthorizationClient instead.
    override val authEndpoint = ""
    override val tokenEndpoint = ""
    override val scope = "https://www.googleapis.com/auth/drive.file"
    private val api = "https://www.googleapis.com/drive/v3"
    private val fields = "id,name,mimeType,size,modifiedTime"
    private val folderMime = "application/vnd.google-apps.folder"

    override fun profile(access: String) = http("GET", "$api/about?fields=user", mapOf("Authorization" to "Bearer $access")).json().getJSONObject("user")
        .let { it.optString("permissionId") to it.optString("emailAddress", it.optString("displayName")) }

    private fun file(o: JSONObject) = CloudFile(o.getString("id"), o.getString("name"), o.getString("mimeType") == folderMime, o.optString("size").toLongOrNull() ?: 0,
        runCatching { Instant.parse(o.getString("modifiedTime")).toEpochMilli() }.getOrDefault(0))

    override fun list(acc: CloudAccount, folderId: String?): List<CloudFile> {
        val q = "'${folderId ?: "root"}' in parents and trashed=false and (mimeType='$folderMime' or not mimeType contains 'application/vnd.google-apps')"
        val out = ArrayList<CloudFile>(); var page: String? = null
        do {
            val r = http("GET", "$api/files?q=${enc(q)}&fields=nextPageToken,files($fields)&orderBy=folder,name&pageSize=200" + (page?.let { "&pageToken=${enc(it)}" } ?: ""), auth(acc)).json()
            r.optJSONArray("files")?.let { a -> for (i in 0 until a.length()) out += file(a.getJSONObject(i)) }
            page = r.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
        return out
    }

    override fun download(acc: CloudAccount, file: CloudFile, dest: File) { http("GET", "$api/files/${enc(file.id)}?alt=media", auth(acc), into = dest) }

    override fun upload(acc: CloudAccount, folderId: String?, name: String, src: File): CloudFile {
        val parent = folderId ?: "root"
        val q = "name='${name.replace("\\", "\\\\").replace("'", "\\'")}' and '$parent' in parents and trashed=false and appProperties has { key='pdfx' and value='1' }"
        // Only overwrite files PDFX created (tagged via appProperties), so a same-named file from elsewhere is never replaced.
        val existing = http("GET", "$api/files?q=${enc(q)}&fields=files(id)", auth(acc)).json().optJSONArray("files")?.optJSONObject(0)?.getString("id")
        val meta = JSONObject().put("name", name).also { if (existing == null) it.put("parents", JSONArray().put(parent)).put("appProperties", JSONObject().put("pdfx", "1")) }
        val b = "pdfx" + System.nanoTime()
        // shortcut: multipart body is built in memory; fine for typical PDFs, switch to resumable upload for files over ~50 MB.
        val body = "--$b\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$b\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray() + src.readBytes() + "\r\n--$b--".toByteArray()
        val url = "https://www.googleapis.com/upload/drive/v3/files" + (existing?.let { "/$it" } ?: "") + "?uploadType=multipart&fields=$fields"
        return file(http(if (existing == null) "POST" else "PATCH", url, auth(acc) + ("Content-Type" to "multipart/related; boundary=$b"), body).json())
    }

    override fun delete(acc: CloudAccount, file: CloudFile) { http("DELETE", "$api/files/${enc(file.id)}", auth(acc)) }
}
