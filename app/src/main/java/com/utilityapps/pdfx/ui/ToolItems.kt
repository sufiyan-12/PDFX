package com.utilityapps.pdfx.ui

import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.home.DEFAULT_TOOL_CATEGORIES
import com.utilityapps.pdfx.ui.home.ToolCategory
import com.utilityapps.pdfx.ui.home.ToolItem

private val NEW_CATEGORIES = mapOf(
    "SplitModes" to ToolCategory.ORGANIZE, "InsertPages" to ToolCategory.ORGANIZE, "DuplicatePage" to ToolCategory.ORGANIZE, "NUp" to ToolCategory.ORGANIZE,
    "Sanitize" to ToolCategory.SECURITY, "Permissions" to ToolCategory.SECURITY, "Redact" to ToolCategory.SECURITY,
    "WordToPdf" to ToolCategory.CONVERT_TO, "ExcelToPdf" to ToolCategory.CONVERT_TO, "PptToPdf" to ToolCategory.CONVERT_TO,
    "PdfToWord" to ToolCategory.CONVERT_FROM, "PdfToExcel" to ToolCategory.CONVERT_FROM, "PdfToPpt" to ToolCategory.CONVERT_FROM,
    "TextToPdf" to ToolCategory.CONVERT_TO, "PdfToLongImage" to ToolCategory.CONVERT_FROM,
    "CompressImage" to ToolCategory.IMAGE, "ResizeImage" to ToolCategory.IMAGE, "RotateCropImage" to ToolCategory.IMAGE,
    "Annotate" to ToolCategory.EDIT, "AddImage" to ToolCategory.EDIT, "Shapes" to ToolCategory.EDIT, "Stamp" to ToolCategory.EDIT,
    "ReplaceText" to ToolCategory.EDIT, "FlattenAnnots" to ToolCategory.EDIT, "FillForm" to ToolCategory.SIGN_FORMS,
)

private val TOOL_ICONS: Map<String, Int> = mapOf(
    "Merge" to R.drawable.ic_merge,
    "Split" to R.drawable.ic_split,
    "Organize" to R.drawable.ic_organize,
    "Compress" to R.drawable.ic_compress,
    "ImagesToPdf" to R.drawable.ic_images_to_pdf,
    "PdfToImages" to R.drawable.ic_image,
    "Scan" to R.drawable.ic_ocr,
    "Camera" to R.drawable.ic_camera,
    "ExtractText" to R.drawable.ic_text_box,
    "QrScan" to R.drawable.ic_qr,
    "Watermark" to R.drawable.ic_watermark,
    "PageNumbers" to R.drawable.ic_page_numbers,
    "RotateAll" to R.drawable.ic_rotate,
    "RemovePages" to R.drawable.ic_delete,
    "ExtractPages" to R.drawable.ic_files,
    "Reverse" to R.drawable.ic_reverse,
    "ResizePages" to R.drawable.ic_resize,
    "Repair" to R.drawable.ic_repair,
    "Grayscale" to R.drawable.ic_grayscale,
    "Flatten" to R.drawable.ic_layers,
    "Metadata" to R.drawable.ic_info,
    "PdfToText" to R.drawable.ic_text_file,
    "ExtractImages" to R.drawable.ic_images,
    "AddText" to R.drawable.ic_add_text,
    "ConvertImage" to R.drawable.ic_convert,
    "Crop" to R.drawable.ic_crop,
    "Sign" to R.drawable.ic_sign,
    "Lock" to R.drawable.ic_lock,
    "Unlock" to R.drawable.ic_unlock,
    "SplitModes" to R.drawable.ic_cut,
    "InsertPages" to R.drawable.ic_insert_page,
    "DuplicatePage" to R.drawable.ic_duplicate,
    "NUp" to R.drawable.ic_nup,
    "Sanitize" to R.drawable.ic_sanitize,
    "Permissions" to R.drawable.ic_permissions,
    "TextToPdf" to R.drawable.ic_document,
    "CompressImage" to R.drawable.ic_image_size,
    "ResizeImage" to R.drawable.ic_image_size,
    "RotateCropImage" to R.drawable.ic_flip,
    "PdfToLongImage" to R.drawable.ic_long_image,
    "Annotate" to R.drawable.ic_annotate,
    "AddImage" to R.drawable.ic_add_image,
    "Shapes" to R.drawable.ic_shapes,
    "Stamp" to R.drawable.ic_stamp,
    "ReplaceText" to R.drawable.ic_replace_text,
    "FillForm" to R.drawable.ic_form,
    "FlattenAnnots" to R.drawable.ic_layers,
    "Redact" to R.drawable.ic_redact,
    "WordToPdf" to R.drawable.ic_file_word, "PdfToWord" to R.drawable.ic_file_word,
    "ExcelToPdf" to R.drawable.ic_file_sheet, "PdfToExcel" to R.drawable.ic_file_sheet,
    "PptToPdf" to R.drawable.ic_file_slides, "PdfToPpt" to R.drawable.ic_file_slides,
)

fun defaultToolItem(name: String, label: String): ToolItem {
    val cat = DEFAULT_TOOL_CATEGORIES[name] ?: NEW_CATEGORIES[name] ?: ToolCategory.EDIT
    return ToolItem(name, label, cat, TOOL_ICONS[name] ?: R.drawable.ic_document)
}

/** PRO GATE HOOK: the on-device Office converters. The Pro agent gates exactly these tool names (check at tool open / in ToolScreen.run). */
val OFFICE_CONVERT_TOOLS = setOf("WordToPdf", "ExcelToPdf", "PptToPdf", "PdfToWord", "PdfToExcel", "PdfToPpt")
