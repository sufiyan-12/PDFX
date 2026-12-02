package com.utilityapps.pdfx.data

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

const val DEFAULT_NAME_PATTERN = "Scan_{yyyy-MM-dd}_{HHmm}"

/** Replaces each {pattern} with the date formatted by it. Bad pattern or blank result falls back to the default. Add ".pdf" yourself. */
fun formatFileName(pattern: String, now: LocalDateTime = LocalDateTime.now()): String {
    fun render(p: String) = Regex("\\{([^}]*)\\}").replace(p) {
        try { now.format(DateTimeFormatter.ofPattern(it.groupValues[1])) } catch (e: IllegalArgumentException) { "" }
    }.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    return render(pattern).ifBlank { render(DEFAULT_NAME_PATTERN) }
}
