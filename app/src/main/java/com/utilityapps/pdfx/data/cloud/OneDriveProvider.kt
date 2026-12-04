package com.utilityapps.pdfx.data.cloud

import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant

/** OneDrive through Microsoft Graph (v1.0) with PKCE against the multi-tenant v2 endpoint (personal + work accounts). */
class OneDriveProvider(mgr: CloudManager) : OAuthProvider(mgr) {
    override val kind = CloudKind.ONEDRIVE
    override val authEndpoint = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
    override val tokenEndpoint = "https://login.microsoftonline.com/common/oauth2/v2.0/token"
    override val scope = "Files.ReadWrite offline_access User.Read"
    private val g = "https://graph.microsoft.com/v1.0"

    override fun profile(access: String) = http("GET", "$g/me", mapOf("Authorization" to "Bearer $access")).json()
        .let { it.getString("id") to it.optString("mail").ifEmpty { it.optString("userPrincipalName", it.optString("displayName")) } }

    private fun item(folderId: String?) = if (folderId == null) "$g/me/drive/root" else "$g/me/drive/items/${enc(folderId)}"

    private fun file(o: JSONObject) = CloudFile(o.getString("id"), o.getString("name"), o.has("folder"), o.optLong("size"),
        runCatching { Instant.parse(o.getString("lastModifiedDateTime")).toEpochMilli() }.getOrDefault(0))

    override fun list(acc: CloudAccount, folderId: String?): List<CloudFile> {
        val out = ArrayList<CloudFile>()
        var url: String? = item(folderId) + "/children?\$top=200&\$select=id,name,size,folder,lastModifiedDateTime"
        while (url != null) {
            val r = http("GET", url, auth(acc)).json()
            r.getJSONArray("value").let { a -> for (i in 0 until a.length()) out += file(a.getJSONObject(i)) }
            url = r.optString("@odata.nextLink").ifEmpty { null }
        }
        return out.sortedWith(compareBy({ !it.isFolder }, { it.name.lowercase() }))
    }

    override fun download(acc: CloudAccount, file: CloudFile, dest: File) {
        // /content answers 302 to a pre-signed URL that must be fetched WITHOUT the bearer token.
        val r = http("GET", "$g/me/drive/items/${enc(file.id)}/content", auth(acc), follow = false)
        http("GET", r.location ?: throw CloudException("No download link"), into = dest)
    }

    override fun upload(acc: CloudAccount, folderId: String?, name: String, src: File): CloudFile {
        val s = http("POST", "${item(folderId)}:/${enc(name)}:/createUploadSession", json(acc),
            JSONObject().put("item", JSONObject().put("@microsoft.graph.conflictBehavior", "replace")).toString().toByteArray()).json().getString("uploadUrl")
        val total = src.length(); val chunk = 320 * 1024 * 12 // Graph wants multiples of 320 KiB
        var last: Resp? = null
        RandomAccessFile(src, "r").use { f ->
            var pos = 0L
            do {
                val n = minOf(chunk.toLong(), total - pos).toInt(); val buf = ByteArray(n); f.seek(pos); f.readFully(buf)
                last = http("PUT", s, mapOf("Content-Range" to "bytes $pos-${pos + n - 1}/$total", "Content-Type" to "application/octet-stream"), buf)
                pos += n
            } while (pos < total)
        }
        return file(last!!.json())
    }

    override fun delete(acc: CloudAccount, file: CloudFile) { http("DELETE", "$g/me/drive/items/${enc(file.id)}", auth(acc)) }
}
