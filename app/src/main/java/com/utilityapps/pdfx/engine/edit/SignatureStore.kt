package com.utilityapps.pdfx.engine.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** I3: saved signatures as PNG files under filesDir/signatures (private, never uploaded). */
class SignatureStore(context: Context) {
    private val dir = File(context.filesDir, "signatures").apply { mkdirs() }

    fun list(): List<File> = dir.listFiles { f -> f.extension == "png" }.orEmpty().sortedByDescending { it.lastModified() }

    fun save(bmp: Bitmap): File = File(dir, "sig_${System.currentTimeMillis()}.png").also { f ->
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun load(f: File): Bitmap? = BitmapFactory.decodeFile(f.path)

    fun delete(f: File) { if (f.parentFile == dir) f.delete() }
}
