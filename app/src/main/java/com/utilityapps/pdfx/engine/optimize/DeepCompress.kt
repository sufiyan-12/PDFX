package com.utilityapps.pdfx.engine.optimize

import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.engine.organize.openPdf
import java.io.File
import java.security.MessageDigest

/**
 * Same contract as PdfEngine.compress, but also reaches images in form XObjects and annotation appearances, keeps soft masks,
 * stores identical images once, deflates unfiltered streams and drops thumbnails/XMP. The output is never bigger than the input.
 */
fun compressDeep(input: File, output: File, level: PdfEngine.Level, targetBytes: Long?) {
    if (targetBytes == null) compressDeepOnce(input, output, level.dpi, level.quality)
    else for ((dpi, q) in listOf(150 to 0.7f, 120 to 0.5f, 96 to 0.35f, 72 to 0.25f, 60 to 0.15f)) {
        compressDeepOnce(input, output, dpi, q)
        if (output.length() <= targetBytes) break
    }
    if (output.length() >= input.length()) input.copyTo(output, overwrite = true) // already optimal: hand back the original bytes
}

// shortcut: unused resources are not dropped; add a content-stream scan if size still matters.
fun compressDeepOnce(input: File, output: File, dpi: Int, quality: Float) {
    openPdf(input).use { doc ->
        val w = Walker(doc, dpi, quality)
        for (page in doc.pages) {
            w.page(page)
            page.cosObject.removeItem(COSName.THUMB); page.cosObject.removeItem(COSName.PIECE_INFO)
        }
        doc.documentCatalog.metadata = null
        deflateRaw(doc)
        doc.save(output)
    }
}

/** Re-stores every stream that has no filter with Flate (text-only PDFs from some generators are stored raw). */
private fun deflateRaw(doc: PDDocument) {
    for (o in doc.document.objects) {
        val s = o.`object` as? COSStream ?: continue
        if (s.filters != null || s.getCOSName(COSName.TYPE) in setOf(COSName.XREF, COSName.OBJ_STM, COSName.METADATA)) continue
        val raw = s.createRawInputStream().use { it.readBytes() }
        if (raw.size < 64) continue
        s.createOutputStream(COSName.FLATE_DECODE).use { it.write(raw) }
    }
}

private class Walker(val doc: PDDocument, val dpi: Int, val quality: Float) {
    private val seen = HashSet<COSBase>()
    private val byKey = HashMap<String, PDImageXObject>()

    fun page(p: PDPage) {
        val maxPx = p.mediaBox.width / 72f * dpi
        walk(p.resources, maxPx)
        for (a in p.annotations) {
            val n = a.appearance?.normalAppearance ?: continue
            if (n.isStream) walk(n.appearanceStream.resources, maxPx)
            else if (n.isSubDictionary) n.subDictionary.values.forEach { walk(it.resources, maxPx) }
        }
    }

    private fun walk(res: PDResources?, maxPx: Float) {
        if (res == null || !seen.add(res.cosObject)) return
        for (name in res.xObjectNames.toList()) {
            when (val x = res.getXObject(name)) {
                is PDImageXObject -> shrink(x, maxPx).let { if (it !== x) res.put(name, it) }
                is PDFormXObject -> walk(x.resources, maxPx)
            }
        }
    }

    private fun shrink(img: PDImageXObject, maxPx: Float): PDImageXObject =
        byKey.getOrPut(key(img)) { recompress(img, maxPx) }

    private fun key(img: PDImageXObject): String {
        val md = MessageDigest.getInstance("MD5")
        fun feed(i: PDImageXObject) {
            md.update("${i.width}x${i.height}/${i.bitsPerComponent}/${i.colorSpace?.name}".toByteArray())
            i.cosObject.createRawInputStream().use { s -> val buf = ByteArray(8192); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        }
        feed(img)
        img.softMask?.let { feed(it) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun recompress(img: PDImageXObject, maxPx: Float): PDImageXObject {
        if (img.isStencil || img.cosObject.containsKey(COSName.MASK)) return img
        return try {
            var bmp = img.image
            if (bmp.width > maxPx) {
                val s = maxPx / bmp.width
                bmp = Bitmap.createScaledBitmap(bmp, maxPx.toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
            }
            val jpeg = JPEGFactory.createFromImage(doc, bmp, quality)
            bmp.recycle()
            if (jpeg.stream.length >= img.stream.length) return img
            img.softMask?.let { jpeg.cosObject.setItem(COSName.SMASK, it.cosObject) }
            jpeg
        } catch (e: Exception) { img } // an undecodable image is left as it was
    }
}
