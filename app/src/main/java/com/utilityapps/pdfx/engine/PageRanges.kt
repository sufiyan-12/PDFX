package com.utilityapps.pdfx.engine

/** "1-3, 5" -> [1..3, 5..5]; 1-based, validated against [pageCount]. */
fun parseRanges(text: String, pageCount: Int): List<IntRange> {
    val ranges = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { part ->
        val bounds = part.split('-').map { it.trim().toIntOrNull() }
        val a = bounds.first()
        val b = bounds.last()
        require(bounds.size <= 2 && a != null && b != null && a in 1..b && b <= pageCount) { "Invalid range \"$part\" (document has $pageCount pages)" }
        a..b
    }
    require(ranges.isNotEmpty()) { "Enter page ranges, e.g. 1-3,5" }
    return ranges
}
