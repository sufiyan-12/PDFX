package com.utilityapps.pdfx.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.google.mlkit.vision.text.Text
import java.io.File
import kotlin.math.hypot
import kotlin.math.min

/** Only file in the app that talks to PdfBox. Everything is File-in / File-out and blocking: call on Dispatchers.IO. */
object PdfEngine {
    enum class Level(val dpi: Int, val quality: Float) { Low(200, 0.8f), Medium(150, 0.6f), High(100, 0.4f) }

    data class PageEdit(val src: Int, val rotation: Int)

    private lateinit var app: Context

    /** Resource string for messages that surface to the user via friendly()/editError(). */
    fun str(@androidx.annotation.StringRes id: Int, vararg args: Any): String = app.getString(id, *args)

    fun init(context: Context) {
        app = context.applicationContext
        PDFBoxResourceLoader.init(app)
    }

    private fun load(file: File, password: String = ""): PDDocument =
        PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly())

    fun pageCount(input: File): Int = load(input).use { it.numberOfPages }

    fun merge(inputs: List<File>, output: File) {
        PDFMergerUtility().apply {
            inputs.forEach { addSource(it) }
            destinationFileName = output.path
        }.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
    }

    /** [ranges] are 1-based, inclusive; one output file per range. */
    fun split(input: File, ranges: List<IntRange>, outDir: File): List<File> =
        load(input).use { src ->
            ranges.map { r ->
                val out = File(outDir, "${input.nameWithoutExtension}_${if (r.first == r.last) "${r.first}" else "${r.first}-${r.last}"}.pdf")
                PDDocument().use { dest ->
                    r.forEach { dest.importPage(src.getPage(it - 1)) }
                    dest.save(out)
                }
                out
            }
        }

    /** Keeps [pages] in the given order (dropped pages are deleted) and adds each page's rotation. */
    fun organize(input: File, pages: List<PageEdit>, output: File) {
        load(input).use { src ->
            PDDocument().use { dest ->
                pages.forEach {
                    val page = dest.importPage(src.getPage(it.src))
                    page.rotation = (page.rotation + it.rotation) % 360
                }
                dest.save(output)
            }
        }
    }

    /** With [targetBytes] set, tries progressively harsher settings until the output fits (or the ladder ends). */
    fun compress(input: File, output: File, level: Level, targetBytes: Long?) {
        if (targetBytes == null) return compressOnce(input, output, level.dpi, level.quality)
        for ((dpi, q) in listOf(150 to 0.7f, 120 to 0.5f, 96 to 0.35f, 72 to 0.25f, 60 to 0.15f)) {
            compressOnce(input, output, dpi, q)
            if (output.length() <= targetBytes) return
        }
    }

    // shortcut: only top-level page images are recompressed, and soft-masked ones are skipped; extend to form XObjects if needed.
    private fun compressOnce(input: File, output: File, dpi: Int, quality: Float) {
        load(input).use { doc ->
            for (page in doc.pages) {
                val res = page.resources ?: continue
                val maxPx = page.mediaBox.width / 72f * dpi
                for (name in res.xObjectNames.toList()) {
                    val img = res.getXObject(name) as? PDImageXObject ?: continue
                    if (img.softMask != null || img.isStencil) continue
                    var bmp = img.image
                    if (bmp.width > maxPx) {
                        val s = maxPx / bmp.width
                        bmp = Bitmap.createScaledBitmap(bmp, maxPx.toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
                    }
                    val jpeg = JPEGFactory.createFromImage(doc, bmp, quality)
                    if (jpeg.stream.length < img.stream.length) res.put(name, jpeg)
                }
            }
            doc.save(output)
        }
    }

    /**
     * [searchable] runs OCR and adds an invisible text layer; returns the recognized text ("" otherwise).
     * [perPage] = 2 stacks images on one A4 page (ID card front/back).
     */
    fun imagesToPdf(images: List<File>, output: File, searchable: Boolean = false, perPage: Int = 1): String {
        val text = StringBuilder()
        PDDocument().use { doc ->
            val fonts = Fonts(doc)
            for (group in images.chunked(perPage)) {
                val a4 = PDRectangle.A4
                val first = loadImage(group[0])
                val rect = if (perPage == 1 && first.width > first.height) PDRectangle(a4.height, a4.width) else a4
                // shortcut: ID cards are fitted to half a page, not printed at true card size.
                val margin = if (perPage == 1) 0f else 36f
                val slotH = rect.height / perPage
                val page = PDPage(rect).also { doc.addPage(it) }
                PDPageContentStream(doc, page).use { cs ->
                    group.forEachIndexed { i, f ->
                        val bmp = if (i == 0) first else loadImage(f)
                        val scale = min((rect.width - 2 * margin) / bmp.width, (slotH - 2 * margin) / bmp.height)
                        val w = bmp.width * scale
                        val h = bmp.height * scale
                        val x0 = (rect.width - w) / 2
                        val y0 = rect.height - slotH * (i + 1) + (slotH - h) / 2
                        cs.drawImage(JPEGFactory.createFromImage(doc, bmp, 0.9f), x0, y0, w, h)
                        if (searchable) {
                            val ocr = Ocr.recognize(bmp)
                            text.appendLine(ocr.text)
                            drawInvisibleText(cs, ocr, bmp.height, x0, y0, scale, fonts)
                        }
                        bmp.recycle()
                    }
                }
            }
            doc.save(output)
        }
        return text.toString()
    }

    // shortcut: words are placed axis-aligned; rotated/skewed text gets an approximate box.
    private fun drawInvisibleText(cs: PDPageContentStream, ocr: Text, bmpHeight: Int, x0: Float, y0: Float, scale: Float, fonts: Fonts) {
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        for (word in ocr.textBlocks.flatMap { it.lines }.flatMap { it.elements }) {
            val box = word.boundingBox ?: continue
            val (font, s) = fonts.pick(word.text) ?: continue
            val (x, y, w, size) = pixelBoxToPdf(box.left, box.top, box.right, box.bottom, bmpHeight, x0, y0, scale).toList()
            val natural = font.getStringWidth(s) / 1000 * size
            if (natural <= 0f || size <= 0f) continue
            cs.setFont(font, size)
            cs.setHorizontalScaling(100 * w / natural)
            cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(x, y))
            cs.showText(s)
        }
        cs.endText()
    }

    /** Helvetica for Latin words, embedded Noto Devanagari (subset) for the rest; unencodable chars are dropped. */
    private class Fonts(private val doc: PDDocument) {
        private val latin = PDType1Font.HELVETICA
        private val deva by lazy { app.assets.open("fonts/NotoSansDevanagari-Regular.ttf").use { PDType0Font.load(doc, it) } }

        fun pick(s: String): Pair<PDFont, String>? {
            if (encodes(latin, s)) return latin to s
            val kept = s.filter { encodes(deva, it.toString()) }
            return if (kept.isBlank()) null else deva to kept
        }

        private fun encodes(f: PDFont, s: String) = try { f.encode(s); true } catch (e: Exception) { false }
    }

    /** Decodes with downsampling to about [maxSide] px and applies EXIF orientation. */
    fun loadImage(file: File, maxSide: Int = 2480): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = requireNotNull(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })) { str(com.utilityapps.pdfx.R.string.ui_err_unreadable, file.name) }
        val degrees = exifDegrees(file)
        if (degrees == 0) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
            .also { if (it !== bmp) bmp.recycle() }
    }

    // shortcut: mirrored EXIF orientations (front camera selfies) are treated as unmirrored.
    private fun exifDegrees(file: File): Int = try {
        when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
            ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
            ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
            else -> 0
        }
    } catch (e: java.io.IOException) { 0 }

    /** [pages] is 0-based; null = all pages. */
    fun pdfToImages(input: File, dpi: Int, png: Boolean, outDir: File, pages: List<Int>? = null): List<File> {
        ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                return (pages ?: (0 until r.pageCount).toList()).map { i ->
                    r.openPage(i).use { p ->
                        val bmp = Bitmap.createBitmap(p.width * dpi / 72, p.height * dpi / 72, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        File(outDir, "${input.nameWithoutExtension}_${i + 1}.${if (png) "png" else "jpg"}").also { f ->
                            f.outputStream().use { bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it) }
                        }
                    }
                }
            }
        }
    }

    // shortcut: Helvetica only, so non-Latin watermark text is rejected; embed the Noto font via Fonts if Hindi watermarks are needed.
    fun watermark(input: File, output: File, text: String) {
        load(input).use { doc ->
            val font = PDType1Font.HELVETICA_BOLD
            require(try { font.encode(text); true } catch (e: Exception) { false }) { str(com.utilityapps.pdfx.R.string.ui_err_latin_wm) }
            val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.25f }
            for (page in doc.pages) {
                val box = page.mediaBox
                // Fit the text across ~70% of the page diagonal at 45 degrees.
                val size = (0.7f * hypot(box.width, box.height) / (font.getStringWidth(text) / 1000)).coerceIn(12f, 120f)
                val w = font.getStringWidth(text) / 1000 * size
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setGraphicsStateParameters(gs)
                    cs.setNonStrokingColor(0.5f, 0.5f, 0.5f)
                    cs.beginText()
                    cs.setFont(font, size)
                    val m = com.tom_roush.pdfbox.util.Matrix.getRotateInstance(Math.toRadians(45.0), box.lowerLeftX + box.width / 2, box.lowerLeftY + box.height / 2)
                    m.translate(-w / 2, -size / 3)
                    cs.setTextMatrix(m)
                    cs.showText(text)
                    cs.endText()
                }
            }
            doc.save(output)
        }
    }

    // shortcut: numbers sit bottom-centre on unrotated pages; rotated pages may put them on a side edge.
    fun pageNumbers(input: File, output: File) {
        load(input).use { doc ->
            val font = PDType1Font.HELVETICA
            val n = doc.numberOfPages
            doc.pages.forEachIndexed { i, page ->
                val label = "${i + 1} / $n"
                val box = page.mediaBox
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText()
                    cs.setFont(font, 10f)
                    cs.newLineAtOffset(box.lowerLeftX + (box.width - font.getStringWidth(label) / 100) / 2, box.lowerLeftY + 20f)
                    cs.showText(label)
                    cs.endText()
                }
            }
            doc.save(output)
        }
    }

    /** Margins are fractions (0..1) of the page trimmed from each side. Both CropBox and MediaBox are set so every viewer agrees. */
    // shortcut: margins are applied to the unrotated page; on rotated pages they land on different sides.
    fun crop(input: File, output: File, left: Float, top: Float, right: Float, bottom: Float) {
        require(listOf(left, top, right, bottom).all { it in 0f..0.45f }) { str(com.utilityapps.pdfx.R.string.ui_err_margin_range) }
        load(input).use { doc ->
            for (page in doc.pages) {
                val b = page.mediaBox
                val r = PDRectangle(b.lowerLeftX + b.width * left, b.lowerLeftY + b.height * bottom, b.width * (1 - left - right), b.height * (1 - top - bottom))
                page.cropBox = r
                page.mediaBox = r
            }
            doc.save(output)
        }
    }

    /** Stamps [sig] (transparent bitmap) on 1-based [pageNo]; [pos] 0 = bottom-right, 1 = bottom-left, 2 = centre. */
    fun sign(input: File, output: File, sig: Bitmap, pageNo: Int, pos: Int) {
        load(input).use { doc ->
            require(pageNo in 1..doc.numberOfPages) { str(com.utilityapps.pdfx.R.string.ui_err_page_range, doc.numberOfPages) }
            val page = doc.getPage(pageNo - 1)
            val box = page.mediaBox
            val w = min(180f, box.width / 2)
            val h = w * sig.height / sig.width
            val x = when (pos) { 1 -> box.lowerLeftX + 36f; 2 -> box.lowerLeftX + (box.width - w) / 2; else -> box.upperRightX - w - 36f }
            val y = if (pos == 2) box.lowerLeftY + (box.height - h) / 2 else box.lowerLeftY + 36f
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use {
                it.drawImage(LosslessFactory.createFromImage(doc, sig), x, y, w, h)
            }
            doc.save(output)
        }
    }

    /** Parse + rewrite: PdfBox rebuilds a broken xref table on load, so this fixes many "damaged" files. */
    fun repair(input: File, output: File) { load(input).use { it.save(output) } }

    /** Current (title, author), blank when unset. */
    fun metadata(input: File): Pair<String, String> = load(input).use { it.documentInformation.let { i -> i.title.orEmpty() to i.author.orEmpty() } }

    /** Blank [title]/[author] keep the existing value; at least one must be given. XMP metadata is always dropped. */
    fun setMetadata(input: File, output: File, title: String, author: String) {
        require(title.isNotBlank() || author.isNotBlank()) { str(com.utilityapps.pdfx.R.string.ui_err_meta_empty) }
        load(input).use { doc ->
            val old = doc.documentInformation
            doc.documentInformation = PDDocumentInformation().apply {
                this.title = title.trim().ifBlank { old.title }; this.author = author.trim().ifBlank { old.author }
                subject = old.subject; keywords = old.keywords; creator = old.creator; producer = old.producer; creationDate = old.creationDate
                modificationDate = java.util.Calendar.getInstance()
            }
            doc.documentCatalog.metadata = null
            doc.save(output)
        }
    }

    fun text(input: File): String = load(input).use { PDFTextStripper().getText(it) }

    /** Saves every top-level page image as PNG. */
    // shortcut: images inside form XObjects are not found (same limit as compress).
    fun extractImages(input: File, outDir: File): List<File> = load(input).use { doc ->
        val out = mutableListOf<File>()
        doc.pages.forEachIndexed { pi, page ->
            val res = page.resources ?: return@forEachIndexed
            for (name in res.xObjectNames.toList()) {
                val img = res.getXObject(name) as? PDImageXObject ?: continue
                val f = File(outDir, "page${pi + 1}_${name.name}.png")
                img.image.also { b -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.recycle()
                out += f
            }
        }
        out
    }

    /** Re-renders every page as a JPEG (flattens forms, annotations and layers; with [gray] also drops colour). Text stops being selectable. */
    fun rasterize(input: File, output: File, gray: Boolean, dpi: Int = 150) {
        ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    for (i in 0 until r.pageCount) r.openPage(i).use { p ->
                        val bmp = Bitmap.createBitmap(p.width * dpi / 72, p.height * dpi / 72, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val shown = if (gray) toGray(bmp) else bmp
                        val page = PDPage(PDRectangle(p.width.toFloat(), p.height.toFloat())).also { doc.addPage(it) }
                        PDPageContentStream(doc, page).use { it.drawImage(JPEGFactory.createFromImage(doc, shown, 0.8f), 0f, 0f, p.width.toFloat(), p.height.toFloat()) }
                        if (shown !== bmp) shown.recycle()
                        bmp.recycle()
                    }
                    doc.save(output)
                }
            }
        }
    }

    private fun toGray(src: Bitmap): Bitmap = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888).also {
        android.graphics.Canvas(it).drawBitmap(src, 0f, 0f, android.graphics.Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
        })
    }

    /** [pos]: 0-2 = top left/centre/right, 3-5 = bottom left/centre/right. Covers header, footer and free text stamps. */
    // shortcut: Helvetica only (Latin), single line, every page.
    fun stampText(input: File, output: File, text: String, pos: Int) {
        load(input).use { doc ->
            val font = PDType1Font.HELVETICA
            require(try { font.encode(text); true } catch (e: Exception) { false }) { str(com.utilityapps.pdfx.R.string.ui_err_latin_text) }
            val size = 12f
            val w = font.getStringWidth(text) / 1000 * size
            for (page in doc.pages) {
                val b = page.mediaBox
                val x = when (pos % 3) { 0 -> b.lowerLeftX + 28f; 1 -> b.lowerLeftX + (b.width - w) / 2; else -> b.upperRightX - 28f - w }
                val y = if (pos < 3) b.upperRightY - 28f - size else b.lowerLeftY + 28f
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText(); cs.setFont(font, size); cs.newLineAtOffset(x, y); cs.showText(text); cs.endText()
                }
            }
            doc.save(output)
        }
    }

    /** Fits every page onto [size] sheets (landscape pages get the landscape sheet), centred, aspect kept. */
    // shortcut: the source page's /Rotate is ignored.
    fun resizePages(input: File, output: File, size: PDRectangle) {
        load(input).use { src ->
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { dest ->
                val layer = LayerUtility(dest)
                for (i in 0 until src.numberOfPages) {
                    val b = src.getPage(i).mediaBox
                    val target = if (b.width > b.height) PDRectangle(size.height, size.width) else size
                    val form = layer.importPageAsForm(src, i)
                    val s = min(target.width / b.width, target.height / b.height)
                    val page = PDPage(target).also { dest.addPage(it) }
                    PDPageContentStream(dest, page).use { cs ->
                        cs.transform(com.tom_roush.pdfbox.util.Matrix(s, 0f, 0f, s, (target.width - b.width * s) / 2, (target.height - b.height * s) / 2))
                        cs.drawForm(form)
                    }
                }
                dest.save(output)
            }
        }
    }

    /** Re-encodes an image; [maxSide] null keeps the size. JPEG gets a white background (no alpha). */
    fun convertImage(input: File, output: File, maxSide: Int?, format: Bitmap.CompressFormat, quality: Int) {
        var bmp = loadImage(input, maxSide ?: 6000)
        if (maxSide != null && maxOf(bmp.width, bmp.height) > maxSide) {
            val s = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
            bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        }
        if (format == Bitmap.CompressFormat.JPEG) {
            val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            android.graphics.Canvas(flat).drawBitmap(bmp, 0f, 0f, null)
            bmp = flat
        }
        output.outputStream().use { bmp.compress(format, quality, it) }
        bmp.recycle()
    }

    fun lock(input: File, output: File, password: String) {
        load(input).use { doc ->
            doc.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 256 })
            doc.save(output)
        }
    }

    fun unlock(input: File, output: File, password: String) {
        load(input, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(output)
        }
    }
}
