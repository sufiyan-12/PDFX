package com.utilityapps.pdfx.data.cloud

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal class Resp(val code: Int, val body: ByteArray, val location: String?) {
    val text get() = String(body, Charsets.UTF_8)
    fun json() = JSONObject(text.ifBlank { "{}" })
}

internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

internal fun form(vararg kv: Pair<String, String>) = kv.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }

/** One request. [into] streams a successful body to a file instead of memory. [follow]=false exposes 3xx Location. Non-2xx (and non-3xx when !follow) throws. */
internal fun http(method: String, url: String, headers: Map<String, String> = emptyMap(), body: ByteArray? = null, into: File? = null, follow: Boolean = true): Resp {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.requestMethod = method; c.instanceFollowRedirects = follow; c.connectTimeout = 20_000; c.readTimeout = 60_000
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        val code = c.responseCode
        if (code in 300..399 && !follow) return Resp(code, ByteArray(0), c.getHeaderField("Location"))
        if (code !in 200..299) throw CloudException("HTTP $code ${(c.errorStream?.readBytes() ?: ByteArray(0)).decodeToString().take(300)}")
        if (into != null) { into.parentFile?.mkdirs(); c.inputStream.use { i -> into.outputStream().use { o -> i.copyTo(o) } }; return Resp(code, ByteArray(0), null) }
        return Resp(code, c.inputStream.use { it.readBytes() }, null)
    } finally { c.disconnect() }
}
