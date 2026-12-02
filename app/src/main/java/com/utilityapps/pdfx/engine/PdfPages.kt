package com.utilityapps.pdfx.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.Closeable
import java.io.File

/** PdfRenderer allows one open page at a time, hence the lock. Throws SecurityException for password-protected files. */
class PdfPages(file: File) : Closeable {
    private val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try { PdfRenderer(pfd) } catch (e: Exception) { pfd.close(); throw e }
    private val cache = LruCache<String, Bitmap>(32)
    private var closed = false
    val count = renderer.pageCount

    /** Blocking; call on Dispatchers.IO. Null once closed. */
    fun render(index: Int, width: Int): Bitmap? {
        cache.get("$index@$width")?.let { return it }
        synchronized(renderer) {
            if (closed) return null
            return renderer.openPage(index).use { p ->
                Bitmap.createBitmap(width, width * p.height / p.width, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.WHITE)
                    p.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }.also { cache.put("$index@$width", it) }
        }
    }

    override fun close() = synchronized(renderer) {
        if (!closed) { closed = true; renderer.close(); pfd.close() }
    }
}
