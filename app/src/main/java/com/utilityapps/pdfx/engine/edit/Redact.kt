package com.utilityapps.pdfx.engine.edit

import android.graphics.RectF
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File

/**
 * Contract with the redaction engine (A1). [areas]: 0-based page index -> rectangles in PDF points on the DISPLAYED page
 * (rotation applied), origin TOP-LEFT. The engine must remove the content under them (rasterise those pages), not just cover it.
 */
interface Redactor {
    suspend fun redact(input: File, output: File, areas: Map<Int, List<RectF>>)
}

/** Placeholder until the manager swaps in A1's engine. Fails loudly rather than pretending to redact. */
object UnavailableRedactor : Redactor {
    override suspend fun redact(input: File, output: File, areas: Map<Int, List<RectF>>) {
        throw IllegalArgumentException("Redaction is not available in this build yet.")
    }
}

/** Swap point: the manager sets this to A1's engine. */
object RedactorProvider { @Volatile var redactor: Redactor = UnavailableRedactor }

enum class Pattern(val regex: Regex) {
    Aadhaar(Regex("(?<!\\d)[2-9]\\d{3}[ -]?\\d{4}[ -]?\\d{4}(?!\\d)")),
    Pan(Regex("(?<![A-Za-z0-9])[A-Z]{5}\\d{4}[A-Z](?![A-Za-z0-9])")),
    Phone(Regex("(?<!\\d)(?:\\+91[ -]?|0)?[6-9]\\d{4}[ -]?\\d{5}(?!\\d)")),
    Email(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")),
}

object RedactFinder {
    /** Pure: character ranges in [text] that match any of [patterns]. */
    fun match(text: String, patterns: Set<Pattern>): List<IntRange> =
        patterns.flatMap { p -> p.regex.findAll(text).map { it.range }.toList() }.sortedBy { it.first }

    /** Displayed page size (width, height) in points for every page, to convert between normalised and [Redactor] coordinates. */
    fun pageSizes(input: File): List<Pair<Float, Float>> =
        loadDoc(input).use { d -> d.pages.map { p -> PageGeo.of(p).let { it.dw to it.dh } } }

    /** Finds sensitive text on every page; rectangles follow the [Redactor] contract. Blocking: call on Dispatchers.IO. */
    fun find(input: File, patterns: Set<Pattern>): Map<Int, List<RectF>> {
        val out = mutableMapOf<Int, MutableList<RectF>>()
        loadDoc(input).use { doc ->
            object : PDFTextStripper() {
                override fun writeString(text: String, positions: MutableList<TextPosition>) {
                    // Ligatures make the position list and string differ in length, so ranges can't be mapped: cover the whole chunk rather than leak a match.
                    val exact = positions.size == text.length
                    for (r in match(text, patterns).let { if (exact || it.isEmpty()) it else listOf(text.indices) }) {
                        val ps = if (exact) positions.subList(r.first, r.last + 1) else positions
                        // heightDir is about the x-height: ascenders, "@" and descenders poked out of the bar. Cover a full em above and 0.3 em below the baseline.
                        val em = ps.maxOf { maxOf(it.fontSizeInPt, it.heightDir) }
                        val rect = RectF(ps.minOf { it.xDirAdj } - em * 0.05f, ps.minOf { it.yDirAdj } - em, ps.maxOf { it.xDirAdj + it.widthDirAdj } + em * 0.05f, ps.maxOf { it.yDirAdj } + em * 0.3f)
                        out.getOrPut(currentPageNo - 1) { mutableListOf() }.add(rect)
                    }
                }
            }.getText(doc)
        }
        return out
    }
}
