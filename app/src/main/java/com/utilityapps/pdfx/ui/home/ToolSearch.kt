package com.utilityapps.pdfx.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

enum class ToolCategory { SCAN, ORGANIZE, OPTIMIZE, CONVERT_TO, CONVERT_FROM, EDIT, SIGN_FORMS, SECURITY, OCR, IMAGE }

data class ToolItem(val id: String, val label: String, val category: ToolCategory, val icon: ImageVector, val keywords: List<String> = emptyList())

/** Keyed by Tool enum name so no enum import is needed. Unknown names should default to EDIT. */
val DEFAULT_TOOL_CATEGORIES: Map<String, ToolCategory> = mapOf(
    "Scan" to ToolCategory.SCAN, "Camera" to ToolCategory.SCAN, "QrScan" to ToolCategory.SCAN,
    "Merge" to ToolCategory.ORGANIZE, "Split" to ToolCategory.ORGANIZE, "Organize" to ToolCategory.ORGANIZE, "RotateAll" to ToolCategory.ORGANIZE,
    "RemovePages" to ToolCategory.ORGANIZE, "ExtractPages" to ToolCategory.ORGANIZE, "Reverse" to ToolCategory.ORGANIZE, "ResizePages" to ToolCategory.ORGANIZE,
    "Compress" to ToolCategory.OPTIMIZE, "Repair" to ToolCategory.OPTIMIZE, "Grayscale" to ToolCategory.OPTIMIZE, "Flatten" to ToolCategory.OPTIMIZE,
    "ImagesToPdf" to ToolCategory.CONVERT_TO,
    "PdfToImages" to ToolCategory.CONVERT_FROM, "PdfToText" to ToolCategory.CONVERT_FROM, "ExtractImages" to ToolCategory.CONVERT_FROM,
    "Watermark" to ToolCategory.EDIT, "PageNumbers" to ToolCategory.EDIT, "AddText" to ToolCategory.EDIT, "Crop" to ToolCategory.EDIT, "Metadata" to ToolCategory.EDIT,
    "Sign" to ToolCategory.SIGN_FORMS,
    "Lock" to ToolCategory.SECURITY, "Unlock" to ToolCategory.SECURITY,
    "ExtractText" to ToolCategory.OCR,
    "ConvertImage" to ToolCategory.IMAGE,
)

/** Hindi words -> tool enum name, for Home search. Matched when the query contains the word. */
val HINDI_KEYWORDS: Map<String, String> = mapOf(
    "जोड़ें" to "Merge", "जोड़" to "Merge", "मिलाएं" to "Merge", "मर्ज" to "Merge",
    "बांटें" to "Split", "अलग" to "Split", "विभाजित" to "Split",
    "छोटा" to "Compress", "कंप्रेस" to "Compress", "संपीड़ित" to "Compress",
    "स्कैन" to "Scan", "कैमरा" to "Camera",
    "ताला" to "Lock", "लॉक" to "Lock", "पासवर्ड" to "Lock", "खोलें" to "Unlock", "अनलॉक" to "Unlock",
    "हस्ताक्षर" to "Sign", "साइन" to "Sign",
    "घुमाएं" to "RotateAll", "पलटें" to "Reverse", "व्यवस्थित" to "Organize",
    "वॉटरमार्क" to "Watermark", "पेज नंबर" to "PageNumbers", "पृष्ठ संख्या" to "PageNumbers",
    "टेक्स्ट" to "ExtractText", "पाठ" to "PdfToText", "तस्वीर" to "PdfToImages", "फोटो" to "ImagesToPdf", "चित्र" to "ImagesToPdf",
    "मरम्मत" to "Repair", "काटें" to "Crop", "क्यूआर" to "QrScan", "हटाएं" to "RemovePages",
)

/** Ranked: label prefix > label contains > keyword contains > Hindi map. Blank query = everything. */
fun searchTools(tools: List<ToolItem>, query: String, hindi: Map<String, String> = HINDI_KEYWORDS): List<ToolItem> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return tools
    val hindiIds = hindi.filterKeys { it.lowercase() in q }.values.toSet()
    fun score(t: ToolItem): Int {
        val l = t.label.lowercase()
        return when {
            l.startsWith(q) -> 0
            q in l -> 1
            t.keywords.any { q in it.lowercase() } -> 2
            t.id in hindiIds -> 3
            else -> 9
        }
    }
    return tools.map { it to score(it) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first }
}
