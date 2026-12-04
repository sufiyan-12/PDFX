package com.utilityapps.pdfx.data.cloud

import org.json.JSONObject
import java.io.File
import java.time.Instant

/** Dropbox API v2 over HTTP with PKCE (no SDK, no app secret). Ids are path_lower. */
class DropboxProvider(mgr: CloudManager) : OAuthProvider(mgr) {
    override val kind = CloudKind.DROPBOX
    override val authEndpoint = "https://www.dropbox.com/oauth2/authorize"
    override val tokenEndpoint = "https://api.dropboxapi.com/oauth2/token"
    override val scope = "files.metadata.read files.content.read files.content.write account_info.read"
    override val extraAuth = arrayOf("token_access_type" to "offline")
    private val api = "https://api.dropboxapi.com/2"
    private val content = "https://content.dropboxapi.com/2"

    override fun profile(access: String) = http("POST", "$api/users/get_current_account", mapOf("Authorization" to "Bearer $access", "Content-Type" to "application/json"), "null".toByteArray()).json()
        .let { it.getString("account_id") to it.optString("email", it.optJSONObject("name")?.optString("display_name").orEmpty()) }

    // Dropbox-API-Arg is an HTTP header: it must be ASCII, so escape everything above 0x7f.
    private fun arg(o: JSONObject) = o.toString().map { if (it.code > 127) "\\u%04x".format(it.code) else it.toString() }.joinToString("")

    private fun file(o: JSONObject) = CloudFile(o.getString("path_lower"), o.getString("name"), o.getString(".tag") == "folder", o.optLong("size"),
        runCatching { Instant.parse(o.getString("server_modified")).toEpochMilli() }.getOrDefault(0))

    override fun list(acc: CloudAccount, folderId: String?): List<CloudFile> {
        val out = ArrayList<CloudFile>()
        var r = http("POST", "$api/files/list_folder", json(acc), JSONObject().put("path", folderId ?: "").put("limit", 500).toString().toByteArray()).json()
        while (true) {
            r.getJSONArray("entries").let { a -> for (i in 0 until a.length()) out += file(a.getJSONObject(i)) }
            if (!r.getBoolean("has_more")) break
            r = http("POST", "$api/files/list_folder/continue", json(acc), JSONObject().put("cursor", r.getString("cursor")).toString().toByteArray()).json()
        }
        return out.sortedWith(compareBy({ !it.isFolder }, { it.name.lowercase() }))
    }

    override fun download(acc: CloudAccount, file: CloudFile, dest: File) {
        http("POST", "$content/files/download", auth(acc) + ("Dropbox-API-Arg" to arg(JSONObject().put("path", file.id))), into = dest)
    }

    override fun upload(acc: CloudAccount, folderId: String?, name: String, src: File): CloudFile {
        // shortcut: single-request upload (Dropbox limit 150 MB, read into memory); use upload sessions beyond that.
        val a = JSONObject().put("path", "${folderId.orEmpty()}/$name").put("mode", "overwrite").put("autorename", false)
        return file(http("POST", "$content/files/upload", auth(acc) + mapOf("Dropbox-API-Arg" to arg(a), "Content-Type" to "application/octet-stream"), src.readBytes()).json().put(".tag", "file"))
    }

    override fun delete(acc: CloudAccount, file: CloudFile) { http("POST", "$api/files/delete_v2", json(acc), JSONObject().put("path", file.id).toString().toByteArray()) }
}
