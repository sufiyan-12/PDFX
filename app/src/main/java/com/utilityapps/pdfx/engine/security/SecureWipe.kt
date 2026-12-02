package com.utilityapps.pdfx.engine.security

import java.io.File
import java.io.RandomAccessFile

/**
 * Best-effort wipe: overwrites file contents with zeros, then deletes. On flash storage this cannot guarantee
 * the old blocks are gone, but it stops the content being read back through the file.
 */
object SecureWipe {
    fun file(f: File) {
        try {
            if (f.isFile) RandomAccessFile(f, "rws").use { raf ->
                val zeros = ByteArray(64 * 1024)
                var left = raf.length()
                while (left > 0) { val n = minOf(left, zeros.size.toLong()).toInt(); raf.write(zeros, 0, n); left -= n }
            }
        } catch (_: Exception) { /* still delete below */ }
        f.delete()
    }

    /** Wipes everything under [dir] (kept itself); with [olderThanMs] > 0 only files not modified for that long. */
    fun dir(dir: File, olderThanMs: Long = 0) {
        val cutoff = System.currentTimeMillis() - olderThanMs
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) { dir(f, olderThanMs); if (olderThanMs == 0L) f.delete() }
            else if (olderThanMs == 0L || f.lastModified() < cutoff) file(f)
        }
    }
}
