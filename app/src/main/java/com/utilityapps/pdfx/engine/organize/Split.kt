package com.utilityapps.pdfx.engine.organize

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.OutputStream

enum class SplitKind { EVERY_N, ODD_EVEN, BY_SIZE, BY_BOOKMARKS }

data class SplitOptions(val kind: SplitKind = SplitKind.EVERY_N, val n: Int = 2, val maxMb: Int = 5)

// Pure grouping logic: each group is a list of 0-based pages that becomes one output file.
fun everyN(total: Int, n: Int): List<List<Int>> {
    require(n >= 1) { "Enter at least 1 page per file." }
    return (0 until total).chunked(n)
}

fun oddEven(total: Int): List<List<Int>> =
    listOf((0 until total step 2).toList(), (1 until total step 2).toList()).filter { it.isNotEmpty() }

/** Greedy: starts a new file when the next page would exceed [maxBytes]; a single oversize page gets its own file. */
fun bySize(pageBytes: List<Long>, maxBytes: Long): List<List<Int>> {
    val out = mutableListOf<MutableList<Int>>()
    var sum = 0L
    pageBytes.forEachIndexed { i, b ->
        if (out.isEmpty() || sum + b > maxBytes) { out.add(mutableListOf()); sum = 0 }
        out.last() += i
        sum += b
    }
    return out
}

/** Groups run from each start to the next; pages before the first start form their own group. */
fun fromStarts(starts: List<Int>, total: Int): List<List<Int>> {
    val s = (starts.filter { it in 0 until total } + 0).distinct().sorted()
    return s.mapIndexed { k, a -> (a until (s.getOrNull(k + 1) ?: total)).toList() }
}

/** Splits into several PDFs in [outDir]; returns them in order. */
fun splitPages(input: File, o: SplitOptions, outDir: File): List<File> = openPdf(input).use { src ->
    val total = src.numberOfPages
    val groups = when (o.kind) {
        SplitKind.EVERY_N -> everyN(total, o.n)
        SplitKind.ODD_EVEN -> oddEven(total)
        // shortcut: per-page size is measured as a standalone file, so shared fonts are counted per page and parts come out smaller than the limit.
        SplitKind.BY_SIZE -> bySize(List(total) { pageBytes(src, it) }, o.maxMb.coerceAtLeast(1) * 1_048_576L)
        SplitKind.BY_BOOKMARKS -> {
            val starts = topLevelStarts(src)
            require(starts.isNotEmpty()) { "This PDF has no bookmarks to split by." }
            fromStarts(starts, total)
        }
    }
    groups.mapIndexed { k, g ->
        File(outDir, "${input.nameWithoutExtension}_part${k + 1}.pdf").also { f ->
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { d -> g.forEach { d.importPage(src.getPage(it)) }; d.save(f) }
        }
    }
}

private fun pageBytes(src: PDDocument, i: Int): Long {
    val counter = object : OutputStream() {
        var n = 0L
        override fun write(b: Int) { n++ }
        override fun write(b: ByteArray, off: Int, len: Int) { n += len }
    }
    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { d -> d.importPage(src.getPage(i)); d.save(counter) }
    return counter.n
}

private fun topLevelStarts(src: PDDocument): List<Int> {
    val outline = src.documentCatalog.documentOutline ?: return emptyList()
    return generateSequence(outline.firstChild) { it.nextSibling }
        .mapNotNull { item -> item.findDestinationPage(src)?.let { src.pages.indexOf(it) }?.takeIf { it >= 0 } }
        .toList()
}
