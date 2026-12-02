package com.utilityapps.pdfx

import com.utilityapps.pdfx.data.formatFileName
import com.utilityapps.pdfx.data.ftsQuery
import com.utilityapps.pdfx.ui.home.*
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeLogicTest {
    private val t = LocalDateTime.of(2026, 12, 2, 9, 5)

    @Test fun fileNamePattern() {
        assertEquals("Scan_2026-12-02_0905", formatFileName("Scan_{yyyy-MM-dd}_{HHmm}", t))
        assertEquals("Doc 02-12", formatFileName("Doc {dd-MM}", t))
        assertEquals("Scan_2026-12-02_0905", formatFileName("  ", t)) // blank -> default
        assertEquals("a_b", formatFileName("a/b", t)) // illegal char
    }

    @Test fun ftsQueryBuildsPrefixTerms() {
        assertEquals("invo* 2026*", ftsQuery("invo  2026"))
        assertEquals("a*", ftsQuery("\"a\" -"))
        assertNull(ftsQuery(" ** "))
    }

    private fun item(id: String, label: String, kw: List<String> = emptyList()) =
        ToolItem(id, label, ToolCategory.EDIT, unsafeIcon, kw)

    @Test fun toolSearchRanksAndHindi() {
        val tools = listOf(item("Split", "Split PDF"), item("Merge", "Merge PDFs", listOf("combine")), item("Compress", "Compress PDF"))
        assertEquals(listOf("Merge"), searchTools(tools, "mer").map { it.id })
        assertEquals(listOf("Merge"), searchTools(tools, "combine").map { it.id })
        assertEquals(listOf("Merge"), searchTools(tools, "जोड़ें").map { it.id })
        assertEquals(listOf("Split", "Merge", "Compress"), searchTools(tools, "").map { it.id })
        assertEquals(listOf("Split"), searchTools(tools, "split").map { it.id })
    }

    // Icon is never touched by the search logic.
    private val unsafeIcon: ImageVector get() = ImageVector.Builder(defaultWidth = androidx.compose.ui.unit.Dp(1f), defaultHeight = androidx.compose.ui.unit.Dp(1f), viewportWidth = 1f, viewportHeight = 1f).build()
}
