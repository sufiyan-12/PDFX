package com.utilityapps.pdfx.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import com.utilityapps.pdfx.ui.home.DEFAULT_TOOL_CATEGORIES
import com.utilityapps.pdfx.ui.home.ToolCategory
import com.utilityapps.pdfx.ui.home.ToolItem

private val NEW_CATEGORIES = mapOf(
    "SplitModes" to ToolCategory.ORGANIZE, "InsertPages" to ToolCategory.ORGANIZE, "DuplicatePage" to ToolCategory.ORGANIZE, "NUp" to ToolCategory.ORGANIZE,
    "Sanitize" to ToolCategory.SECURITY, "Permissions" to ToolCategory.SECURITY, "Redact" to ToolCategory.SECURITY,
    "TextToPdf" to ToolCategory.CONVERT_TO, "PdfToLongImage" to ToolCategory.CONVERT_FROM,
    "CompressImage" to ToolCategory.IMAGE, "ResizeImage" to ToolCategory.IMAGE, "RotateCropImage" to ToolCategory.IMAGE,
    "Annotate" to ToolCategory.EDIT, "AddImage" to ToolCategory.EDIT, "Shapes" to ToolCategory.EDIT, "Stamp" to ToolCategory.EDIT,
    "ReplaceText" to ToolCategory.EDIT, "FlattenAnnots" to ToolCategory.EDIT, "FillForm" to ToolCategory.SIGN_FORMS,
)

/** Category-level icon: the core icon set has no per-tool glyphs. */
fun defaultToolItem(name: String, label: String): ToolItem {
    val cat = DEFAULT_TOOL_CATEGORIES[name] ?: NEW_CATEGORIES[name] ?: ToolCategory.EDIT
    val icon = when (cat) {
        ToolCategory.SCAN -> Icons.Default.Add
        ToolCategory.ORGANIZE -> Icons.Default.List
        ToolCategory.OPTIMIZE -> Icons.Default.Refresh
        ToolCategory.CONVERT_TO, ToolCategory.CONVERT_FROM -> Icons.Default.Share
        ToolCategory.EDIT -> Icons.Default.Edit
        ToolCategory.SIGN_FORMS -> Icons.Default.Create
        ToolCategory.SECURITY -> Icons.Default.Lock
        ToolCategory.OCR -> Icons.Default.Search
        ToolCategory.IMAGE -> Icons.Default.Star
    }
    return ToolItem(name, label, cat, icon)
}
