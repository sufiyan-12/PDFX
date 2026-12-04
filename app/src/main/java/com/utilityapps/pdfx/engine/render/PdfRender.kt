package com.utilityapps.pdfx.engine.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.Closeable
import java.io.File

/** Renders pages with a byte-bounded bitmap cache. Throws SecurityException for password-protected files. */
/**
 * Draws [p] into [bmp] for the screen. Android 15+ can also draw highlight and note annotations when asked; older PdfRenderer never draws
 * annotations, which is why Annotate flattens by default.
 */
fun renderPage(p: PdfRenderer.Page, bmp: Bitmap) {
    if (android.os.Build.VERSION.SDK_INT >= 35) p.render(bmp, null, null, android.graphics.pdf.RenderParams.Builder(android.graphics.pdf.RenderParams.RENDER_MODE_FOR_DISPLAY)
        .setRenderFlags(android.graphics.pdf.RenderParams.FLAG_RENDER_HIGHLIGHT_ANNOTATIONS or android.graphics.pdf.RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS).build())
    else p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
}

class PageRenderer(file: File) : Closeable {
    private val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try { PdfRenderer(pfd) } catch (e: Exception) { pfd.close(); throw e }
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val aspects = HashMap<Int, Float>()
    private var closed = false
    val count = renderer.pageCount

    /** Page height / width. Blocking. */
    fun aspect(i: Int): Float = synchronized(renderer) {
        aspects[i] ?: if (closed) 1.414f else renderer.openPage(i).use { it.height.toFloat() / it.width }.also { aspects[i] = it }
    }

    /** Blocking; call on Dispatchers.IO. Null once closed. */
    fun render(i: Int, width: Int): Bitmap? = draw("$i@$width", i, width, Bitmap.Config.ARGB_8888)

    /** Small RGB_565 preview for the page grid. */
    fun thumb(i: Int, width: Int = 200): Bitmap? = draw("t$i@$width", i, width, Bitmap.Config.RGB_565)

    private fun draw(key: String, i: Int, width: Int, cfg: Bitmap.Config): Bitmap? {
        cache.get(key)?.let { return it }
        synchronized(renderer) {
            if (closed) return null
            val bmp = renderer.openPage(i).use { p ->
                Bitmap.createBitmap(width, maxOf(1, (width * p.height.toLong() / p.width).toInt()), Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.WHITE)
                    com.utilityapps.pdfx.engine.render.renderPage(p, this)
                }
            }
            // PdfRenderer wants ARGB_8888 targets, so 565 is a copy.
            val out = if (cfg == Bitmap.Config.RGB_565) bmp.copy(cfg, false).also { bmp.recycle() } else bmp
            cache.put(key, out)
            return out
        }
    }

    override fun close() = synchronized(renderer) {
        if (!closed) { closed = true; renderer.close(); pfd.close(); cache.evictAll() }
    }
}

private class Collector : PDFTextStripper() {
    val sb = StringBuilder()
    val boxes = ArrayList<Float>()
    override fun writeString(text: String, textPositions: List<TextPosition>) {
        for (tp in textPositions) {
            val turned = tp.rotation == 90 || tp.rotation == 270
            val w = if (turned) tp.pageHeight else tp.pageWidth
            val h = if (turned) tp.pageWidth else tp.pageHeight
            for (c in tp.unicode) {
                sb.append(c)
                boxes += listOf(tp.xDirAdj / w, (tp.yDirAdj - tp.heightDir) / h, (tp.xDirAdj + tp.widthDirAdj) / w, tp.yDirAdj / h)
            }
        }
        sb.append(' '); boxes += listOf(0f, 0f, 0f, 0f)
    }
}

data class TocItem(val title: String, val page: Int, val depth: Int)

/** PdfBox text positions per page, extracted on demand and cached. */
class PageTextIndex(file: File) : Closeable {
    private val doc = PDDocument.load(file, "", MemoryUsageSetting.setupTempFileOnly())
    private val pages = HashMap<Int, PageText>()

    @Synchronized
    fun page(i: Int): PageText = pages.getOrPut(i) {
        val c = Collector().apply { startPage = i + 1; endPage = i + 1 }
        c.getText(doc)
        PageText(c.sb.toString(), c.boxes.toFloatArray())
    }

    @Synchronized
    fun toc(): List<TocItem> {
        val out = ArrayList<TocItem>()
        fun walk(first: PDOutlineItem?, depth: Int) {
            var c = first
            while (c != null) {
                val item: PDOutlineItem = c
                val p = runCatching { item.findDestinationPage(doc)?.let { doc.pages.indexOf(it) } }.getOrNull()
                if (p != null && p >= 0) out += TocItem(item.title ?: "", p, depth)
                walk(item.firstChild, depth + 1)
                c = item.nextSibling
            }
        }
        walk(doc.documentCatalog.documentOutline?.firstChild, 0)
        return out
    }

    @Synchronized
    override fun close() = doc.close()
}

/** Everything the viewer needs for one openable file. */
class ViewerDoc(val file: File) : Closeable {
    val renderer = PageRenderer(file)
    private val textIndex by lazy { PageTextIndex(file) }
    private var textOpened = false
    fun text(i: Int): PageText = textIndex.also { textOpened = true }.page(i)
    fun toc(): List<TocItem> = textIndex.also { textOpened = true }.toc()
    override fun close() { renderer.close(); if (textOpened) textIndex.close() }
}

/** Writes an unencrypted copy to [dest] (a cache temp file; the original is never touched). Throws InvalidPasswordException when wrong. */
fun decryptTo(src: File, password: String, dest: File) {
    PDDocument.load(src, password, MemoryUsageSetting.setupTempFileOnly()).use {
        it.isAllSecurityToBeRemoved = true
        it.save(dest)
    }
}
